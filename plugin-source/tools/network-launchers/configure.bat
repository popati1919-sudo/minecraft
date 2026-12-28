@echo off
setlocal EnableExtensions
cd /d "%~dp0"
title Larry SMP - Configuration

choice /c 120 /n /m "1. Initialiser Velocity (premier lancement)    2. Configurer Bedrock/Education    0. Quitter "
if errorlevel 3 exit /b 0
if errorlevel 2 goto configure
goto initialize

:initialize
where java >nul 2>nul
if errorlevel 1 (
  echo Java 25 est requis. Installe Java 25 puis relance.
  pause
  exit /b 1
)
for /f "tokens=3" %%V in ('java -XshowSettings:properties -version 2^>^&1 ^| findstr /c:"java.specification.version"') do set "JAVA_SPEC=%%V"
if not "%JAVA_SPEC%"=="25" (
  echo Java 25 est requis. Version detectee : %JAVA_SPEC%
  pause
  exit /b 1
)
if not exist "%~dp0Velocity\velocity.jar" (
  echo Velocity/velocity.jar est absent. Reextrais le ZIP complet.
  pause
  exit /b 1
)
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0VERIFIER-PORTS-RESEAU.ps1"
if errorlevel 1 (
  pause
  exit /b 1
)
echo.
echo Velocity va generer les fichiers de configuration et la cle EduFloodgate.
echo Attends le message de demarrage complet, puis arrete avec CTRL+C.
pushd "%~dp0Velocity"
java -Dlarpers.server=Velocity -Xms512M -Xmx1G -jar velocity.jar
set "VELOCITY_EXIT=%ERRORLEVEL%"
popd
echo.
echo Premiere initialisation terminee (code %VELOCITY_EXIT%).
echo Relance configure.bat et choisis l option 2 apres l arret complet.
pause
exit /b %VELOCITY_EXIT%

:configure
if not exist "%~dp0CONFIGURER-EDU-BEDROCK.ps1" (
  echo CONFIGURER-EDU-BEDROCK.ps1 est absent du dossier reseau.
  pause
  exit /b 1
)
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0CONFIGURER-EDU-BEDROCK.ps1" -Reseau "%~dp0."
if errorlevel 1 (
  echo.
  echo Configuration impossible. Verifie que Velocity, Lobby et SMP sont arretes.
  pause
  exit /b 1
)
echo.
echo Configuration Bedrock/Education terminee.
echo Redemarre le reseau avec start.bat.
pause
exit /b 0