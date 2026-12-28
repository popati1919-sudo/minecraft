@echo off
title Larry SMP - Accepter les EULA
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0ACCEPTER-EULA.ps1"
echo.
pause
