@echo off
setlocal
cd /d "%~dp0"
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0ARRETER-TOUT.ps1"
if errorlevel 1 (
  echo Arret incomplet. Verifie les consoles avant de redemarrer.
  pause
  exit /b 1
)
echo Reseau arrete.
pause
