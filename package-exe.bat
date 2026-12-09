@echo off
REM ---------------------------------------------------------------------------
REM  Construit "DX Light Java.exe" : un dossier autonome qui embarque son propre
REM  Java (aucune installation de Java nécessaire pour le lancer).
REM
REM  Résultat : target\dist\DX Light Java\DX Light Java.exe
REM  Le dossier "DX Light Java" peut être copié où vous voulez (ex. C:\Program Files).
REM ---------------------------------------------------------------------------
setlocal
cd /d "%~dp0"

REM Version lue dans le pom (sans -SNAPSHOT : jpackage n'accepte que des chiffres).
for /f "usebackq delims=" %%v in (`powershell -NoProfile -Command "([xml](Get-Content pom.xml)).project.version"`) do set "VERSION=%%v"
set "APP_VERSION=%VERSION:-SNAPSHOT=%"
echo Version %APP_VERSION%

echo [1/3] Compilation (Java + interface Angular)...
call mvn -B -q clean package
if errorlevel 1 (
    echo Echec de la compilation Maven.
    exit /b 1
)

echo [2/3] Preparation...
if exist target\dist rmdir /s /q target\dist
mkdir target\jpackage-input
copy /y target\dx-light.jar target\jpackage-input\ >nul

echo [3/3] Creation de l'exe avec jpackage...
REM Modules Java embarques : interface (desktop), journaux (logging), serveur web (httpserver),
REM JNA / hid4java (unsupported). Le runtime fait ainsi ~60 Mo au lieu de ~200 Mo.
jpackage --type app-image ^
    --name "DX Light Java" ^
    --app-version %APP_VERSION% ^
    --vendor "Levente Nagy" ^
    --description "Pilote du retroeclairage d ecran DX Light" ^
    --icon src\packaging\dx-light.ico ^
    --input target\jpackage-input ^
    --main-jar dx-light.jar ^
    --main-class fr.levente.dxlight.DxLightApp ^
    --add-modules java.base,java.desktop,java.logging,jdk.httpserver,jdk.unsupported ^
    --jlink-options "--strip-debug --no-header-files --no-man-pages" ^
    --dest target\dist
if errorlevel 1 (
    echo Echec de jpackage.
    exit /b 1
)

REM Lanceur de secours : certains postes (AppLocker, Defender, Controle intelligent des applications)
REM bloquent un exe non signe. Ce .bat passe par le javaw.exe embarque, signe par l'editeur du JDK.
(
    echo @echo off
    echo start "" "%%~dp0runtime\bin\javaw.exe" -jar "%%~dp0app\dx-light.jar" %%*
) > "target\dist\DX Light Java\DX Light Java.bat"

echo.
echo Termine : target\dist\DX Light Java\DX Light Java.exe
echo Si Windows bloque l'exe : target\dist\DX Light Java\DX Light Java.bat
endlocal
