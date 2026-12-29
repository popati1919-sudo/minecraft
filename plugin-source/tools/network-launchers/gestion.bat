@echo off
setlocal EnableExtensions
cd /d "%~dp0"
title Larry SMP - Gestion

:menu
echo.
echo ===== GESTION LARRY SMP =====
choice /c 1230 /n /m "1. Afficher les commandes de rangs    2. Configurer le pare-feu Windows    3. Afficher les ports    0. Quitter "
if errorlevel 4 exit /b 0
if errorlevel 3 goto ports
if errorlevel 2 goto firewall
if errorlevel 1 goto groups

:groups
echo.
echo A executer dans la console SMP, sans slash :
echo.
echo lp creategroup admin
echo lp group admin permission set larpers.admin true
echo lp group admin permission set larpers.staff true
echo lp group admin permission set larpers.anticheat.use true
echo lp group admin permission set larpers.anticheat.alerts true
echo lp group admin permission set grim.alerts true
echo.
echo lp creategroup moderator
echo lp group moderator permission set larpers.staff true
echo lp group moderator permission set larpers.anticheat.mod true
echo lp group moderator permission set larpers.anticheat.use true
echo lp group moderator permission set larpers.anticheat.alerts true
echo lp group moderator permission set grim.alerts true
echo.
pause
goto menu

:firewall
net session >nul 2>&1
if errorlevel 1 (
  echo Clique droit sur gestion.bat puis Executer en tant qu administrateur.
  pause
  goto menu
)
netsh advfirewall firewall add rule name="Larry SMP Java TCP 25565" dir=in action=allow protocol=TCP localport=25565
if errorlevel 1 goto firewall_failed
netsh advfirewall firewall add rule name="Larry SMP Bedrock TCP 19132" dir=in action=allow protocol=TCP localport=19132
if errorlevel 1 goto firewall_failed
netsh advfirewall firewall add rule name="Larry SMP Bedrock UDP 19132" dir=in action=allow protocol=UDP localport=19132
if errorlevel 1 goto firewall_failed
echo.
netsh advfirewall firewall add rule name="Larry SMP Education TCP 19133" dir=in action=allow protocol=TCP localport=19133
if errorlevel 1 goto firewall_failed
netsh advfirewall firewall add rule name="Larry SMP Education UDP 19133" dir=in action=allow protocol=UDP localport=19133
if errorlevel 1 goto firewall_failed
echo Regles du pare-feu Windows configurees.
echo Il faut aussi rediriger TCP 25565 et TCP+UDP 19132 et 19133 sur le routeur.
echo Les ports backend 25566 et 25567 ne doivent jamais etre ouverts.
pause
goto menu

:firewall_failed
echo Echec de creation d au moins une regle du pare-feu.
pause
goto menu

:ports
echo.
echo Java public : TCP 25565
echo Bedrock : TCP et UDP 19132
echo Education : TCP et UDP 19133
echo Lobby : TCP 25566, local seulement
echo SMP : TCP 25567, local seulement
echo Dashboard : http://127.0.0.1:8765, local seulement
echo Ne redirige jamais 25566, 25567 ou 8765 sur le routeur.
pause
goto menu