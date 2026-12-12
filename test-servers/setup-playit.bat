@echo off
echo ============================================
echo Playit.gg Setup for Fallen Test Servers
echo ============================================
echo.

REM Check if playit.exe exists
if not exist "playit.exe" (
    echo ERROR: playit.exe not found!
    echo.
    echo Please download playit.gg:
    echo 1. Visit: https://playit.gg/download
    echo 2. Download the Windows version
    echo 3. Place playit.exe in this folder
    echo 4. Run this script again
    echo.
    pause
    exit
)

echo Playit.gg found!
echo.
echo ============================================
echo Configuration Guide
echo ============================================
echo.
echo After running playit.exe, you'll need to:
echo 1. Create an account or log in
echo 2. Add two tunnels:
echo.
echo    Tunnel 1: Test Server 1.21.4
echo    - Type: Minecraft Java
echo    - Local Port: 25565
echo    - Name: Fallen-Test-1.21.4
echo.
echo    Tunnel 2: Test Server 1.21.6
echo    - Type: Minecraft Java
echo    - Local Port: 25566
echo    - Name: Fallen-Test-1.21.6
echo.
echo 3. Keep playit.exe running while testing
echo 4. Share the public address with testers
echo.
echo Starting playit.gg...
echo ============================================
echo.

start playit.exe

echo.
echo Playit.gg launched in a new window.
echo Configure your tunnels in the web interface.
echo.
pause
