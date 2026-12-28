@echo off
setlocal EnableExtensions
cd /d "%~dp0"
title Larry SMP - Redemarrage

if not exist "%~dp0REDEMARRER-SERVEUR.ps1" (
  echo REDEMARRER-SERVEUR.ps1 est absent.
  pause
  exit /b 1
)
choice /c 1230 /n /m "1. Redemarrer Lobby    2. Redemarrer SMP    3. Redemarrer Velocity    0. Quitter "
if errorlevel 4 exit /b 0
if errorlevel 3 (
  set "SERVER=Velocity"
  goto run
)
if errorlevel 2 (
  set "SERVER=SMP"
  goto run
)
if errorlevel 1 (
  set "SERVER=Lobby"
  goto run
)

:run
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0REDEMARRER-SERVEUR.ps1" -Server %SERVER%
if errorlevel 1 (
  echo Redemarrage echoue. Consulte le message PowerShell et la console du serveur.
  pause
  exit /b 1
)
pause
exit /b 0