@echo off
title Fallen Test Server 1.21.6 - Dialog UI
echo ============================================
echo Starting Fallen Test Server 1.21.6
echo UI Mode: Dialog UI (Native Inventory)
echo ============================================
echo.

REM Check if server exists
if not exist "server.jar" (
    echo ERROR: Server not found! Run setup-server.bat first.
    pause
    exit
)

REM Check if plugin exists
if not exist "plugins\Fallen.jar" (
    echo WARNING: Fallen plugin not found in plugins folder!
    echo Run setup-server.bat to copy the plugin.
    pause
)

echo Starting Minecraft server...
echo Connect to: localhost:25566
echo For public access, run playit.gg in another window
echo.
echo Press Ctrl+C to stop the server
echo ============================================
echo.

java -Xms2G -Xmx2G -jar server.jar nogui

echo.
echo Server stopped.
pause
