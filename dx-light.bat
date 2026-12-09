@echo off
REM Lance DX Light Java dans la zone de notification (sans fenêtre console).
REM En cas de plantage de la JVM, le rapport est écrit dans %APPDATA%\dx-light-java.
start "" javaw -XX:ErrorFile="%APPDATA%\dx-light-java\hs_err_%%p.log" -jar "%~dp0target\dx-light.jar" %*
