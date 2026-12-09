@echo off
REM Lance DX Light Java dans la zone de notification (sans fenêtre console).
start "" javaw -jar "%~dp0target\dx-light.jar" %*
