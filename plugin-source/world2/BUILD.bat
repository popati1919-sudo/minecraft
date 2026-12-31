@echo off
setlocal
cd /d "%~dp0"
where gradle >nul 2>nul
if errorlevel 1 (
  echo Gradle est introuvable. Installe Gradle ou ajoute-le au PATH.
  pause
  exit /b 1
)
call gradle clean build
if errorlevel 1 (
  echo Echec de compilation.
  pause
  exit /b 1
)
echo.
echo JAR genere : %CD%\build\libs\LarryWorld2-1.0.0.jar
pause
