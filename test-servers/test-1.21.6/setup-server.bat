@echo off
echo ============================================
echo Fallen Plugin Test Server Setup
echo Target: Paper 1.21.6 (Dialog UI)
echo ============================================
echo.

REM Check if server already exists
if exist "server.jar" (
    echo Server already downloaded!
    goto :configure
)

echo Downloading Paper for Minecraft 1.21.6 (Build 26.3)...
echo Using Paper API v3...
echo.

REM Paper 1.21.6 corresponds to build version 26.3
REM Use Paper API v3 to get the latest stable build
set USER_AGENT=FallenPlugin/TestSetup ([email protected])
set PAPER_VERSION=26.3

echo Fetching latest stable build for Paper %PAPER_VERSION% (MC 1.21.6)...
curl -s -H "User-Agent: %USER_AGENT%" "https://fill.papermc.io/v3/projects/paper/versions/%PAPER_VERSION%/builds" > builds.json

REM Get the latest stable build URL
for /f "tokens=*" %%i in ('powershell -Command "$builds = Get-Content builds.json | ConvertFrom-Json; $stable = $builds | Where-Object { $_.channel -eq 'STABLE' } | Select-Object -First 1; if ($stable) { $stable.downloads.'server:default'.url } else { 'null' }"') do set DOWNLOAD_URL=%%i

if "%DOWNLOAD_URL%"=="null" (
    echo ERROR: No stable build found for version %PAPER_VERSION%
    echo Trying latest build instead...
    for /f "tokens=*" %%i in ('powershell -Command "$builds = Get-Content builds.json | ConvertFrom-Json; $latest = $builds | Select-Object -First 1; $latest.downloads.'server:default'.url"') do set DOWNLOAD_URL=%%i
)

echo Downloading from: %DOWNLOAD_URL%
curl -o server.jar "%DOWNLOAD_URL%"

del builds.json

echo.
echo Download complete!
echo.

:configure
echo Setting up server configuration...

REM Create eula.txt
echo eula=true > eula.txt

REM Create basic server.properties
(
echo server-port=25566
echo motd=Fallen Test Server 1.21.6 - Dialog UI
echo gamemode=survival
echo difficulty=normal
echo max-players=10
echo online-mode=false
echo pvp=true
echo spawn-protection=0
) > server.properties

REM Create plugins directory
if not exist "plugins" mkdir plugins

REM Copy latest plugin build
echo.
echo Copying latest Fallen plugin build...
for /f "delims=" %%F in ('dir /b /o-d "..\..\build\libs\Fallen-*.jar" 2^>nul ^| findstr /r "Fallen-[0-9]"') do (
    set LATEST_JAR=%%F
    goto :found_jar
)
:found_jar
if defined LATEST_JAR (
    echo Found: %LATEST_JAR%
    copy /Y "..\..\build\libs\%LATEST_JAR%" "plugins\Fallen.jar"
) else (
    echo ERROR: No Fallen jar found in ..\..\build\libs\
    pause
    exit /b 1
)

echo.
echo ============================================
echo Setup Complete!
echo ============================================
echo.
echo Next steps:
echo 1. Run 'start.bat' to start the server
echo 2. Connect to localhost:25566
echo 3. For public access, use playit.gg
echo.
pause
