@echo off
setlocal EnableExtensions
cd /d "%~dp0"
title Larry SMP - Demarrage du reseau

call :check_java
if errorlevel 1 goto failed

for %%F in ("BedrockProxy\velocity.jar" "BedrockProxy\plugins\geyser-velocity.jar" "BedrockProxy\plugins\floodgate-velocity.jar" "BedrockProxy\velocity.toml" "BedrockProxy\plugins\Geyser-Velocity\config.yml" "Velocity\velocity.jar" "Lobby\paper.jar" "SMP\paper.jar" "Velocity\plugins\EduGeyser-Velocity.jar" "Velocity\plugins\edufloodgate-velocity.jar" "VERIFIER-PORTS-RESEAU.ps1") do (
  if not exist "%%~F" (
    echo Fichier requis manquant : %%~F
    echo Reextrais le ZIP complet LarrySMP-Network.
    goto failed
  )
)

for %%F in ("BedrockProxy\forwarding.secret" "Velocity\plugins\Geyser-Velocity\config.yml" "Velocity\plugins\floodgate\config.yml" "Velocity\plugins\floodgate\key.pem") do (
  if not exist "%%~F" (
    echo Configuration Education manquante : %%~F
    echo Lance configure.bat, option 1, arrete Velocity, puis option 2.
    goto failed
  )
)

for %%S in (Lobby SMP) do (
  if exist "%%S\plugins\edufloodgate-paper.jar" (
    echo Lance configure.bat option 2 pour sauvegarder et retirer EduFloodgate Paper incompatible.
    goto failed
  )
  if not exist "%%S\eula.txt" (
    echo EULA absente pour %%S.
    goto failed
  )
  powershell -NoProfile -NonInteractive -Command "$ErrorActionPreference='Stop'; if (-not (Select-String -LiteralPath '%%S\eula.txt' -Encoding UTF8 -Pattern '^[ \t]*eula[ \t]*=[ \t]*true[ \t]*$' -CaseSensitive -Quiet)) { exit 1 }"
  if errorlevel 1 (
    echo EULA non valide ou illisible : "%~dp0%%S\eula.txt". Verifie la ligne eula=true.
    goto failed
  )
)

powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0VERIFIER-PORTS-RESEAU.ps1"
if errorlevel 1 goto failed

echo Demarrage de Lobby...
start "Larry Lobby" /D "%~dp0Lobby" cmd.exe /k "title Larry Lobby & java -Dlarpers.server=Lobby -Xms512M @larry-heap.args -XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=200 -XX:+UseStringDeduplication -jar paper.jar --nogui"
call :wait_tcp 25566 240
if errorlevel 1 (
  echo Le Lobby ne repond pas sur TCP 25566. Consulte sa console.
  goto failed
)

echo Demarrage de SMP...
start "Larry SMP" /D "%~dp0SMP" cmd.exe /k "title Larry SMP & java -Dlarpers.server=SMP -Xms512M @larry-heap.args -XX:+UseG1GC -XX:+ParallelRefProcEnabled -XX:MaxGCPauseMillis=200 -XX:+UseStringDeduplication -jar paper.jar --nogui"
call :wait_tcp 25567 240
if errorlevel 1 (
  echo Le SMP ne repond pas sur TCP 25567. Consulte sa console.
  goto failed
)

echo Demarrage de Velocity...
start "Larry Velocity" /D "%~dp0Velocity" cmd.exe /k "title Larry Velocity & java -Dlarpers.server=Velocity -Xms512M -Xmx1G -jar velocity.jar"
call :wait_tcp 25565 120
if errorlevel 1 (
  echo Velocity ne repond pas sur TCP 25565. Consulte sa console.
  goto failed
)
call :wait_udp 19133 120
if errorlevel 1 (
  echo Education absente sur 19133. Relance configure.bat option 2 apres arret.
  goto failed
)
start "Larry Bedrock" /D "%~dp0BedrockProxy" cmd.exe /k "title Larry Bedrock & java -Dlarpers.server=BedrockProxy -Xms256M -Xmx1G -jar velocity.jar"
call :wait_tcp 25568 120
if errorlevel 1 goto failed
call :wait_udp 19132 120
if errorlevel 1 (
  echo BedrockProxy n ecoute pas sur UDP 19132. Consulte la console Bedrock.
  goto failed
)

echo.
echo Reseau demarre.
echo Java : TCP 25565
echo Bedrock : TCP + UDP 19132
echo Education : TCP + UDP 19133
echo Lobby/SMP : accessibles uniquement sur 127.0.0.1 (25566/25567).
pause
exit /b 0

:check_java
where java >nul 2>nul
if errorlevel 1 (
  echo Java 25 est requis. Installe Java 25 et ajoute java.exe au PATH.
  exit /b 1
)
set "JAVA_SPEC="
for /f "tokens=3" %%V in ('java -XshowSettings:properties -version 2^>^&1 ^| findstr /c:"java.specification.version"') do set "JAVA_SPEC=%%V"
if not "%JAVA_SPEC%"=="25" (
  echo Java 25 est requis. Version detectee : %JAVA_SPEC%
  exit /b 1
)
exit /b 0

:wait_tcp
powershell -NoProfile -ExecutionPolicy Bypass -Command "$port=%1; $deadline=(Get-Date).AddSeconds(%2); do { $client=New-Object System.Net.Sockets.TcpClient; try { $client.Connect('127.0.0.1',$port); if($client.Connected){exit 0} } catch {} finally { $client.Dispose() }; Start-Sleep -Seconds 1 } while((Get-Date) -lt $deadline); exit 1"
exit /b %errorlevel%

:wait_udp
powershell -NoProfile -ExecutionPolicy Bypass -Command "$port=%1; $deadline=(Get-Date).AddSeconds(%2); do { if(@(Get-NetUDPEndpoint -LocalPort $port -ErrorAction SilentlyContinue).Count -gt 0){exit 0}; Start-Sleep -Seconds 1 } while((Get-Date) -lt $deadline); exit 1"
exit /b %errorlevel%

:failed
echo.
echo Demarrage incomplet. Ne relance pas un deuxieme reseau : corrige la console en erreur puis utilise restart.bat au besoin.
pause
exit /b 1