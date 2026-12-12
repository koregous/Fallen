@echo off
echo ============================================
echo Update Production Server with Latest Build
echo ============================================
echo.

set "PROD_SERVER=D:\Minecraft\Minecraft Servers\Fallen (Paper)"
set "BUILD_DIR=..\build\libs"

echo Production Server: %PROD_SERVER%
echo Build Directory: %BUILD_DIR%
echo.

REM Check if production server exists
if not exist "%PROD_SERVER%" (
    echo ERROR: Production server not found at:
    echo %PROD_SERVER%
    pause
    exit /b 1
)

REM Find latest build
echo Finding latest Fallen build...
for /f "delims=" %%F in ('dir /b /o-d "%BUILD_DIR%\Fallen-*.jar" 2^>nul ^| findstr /r "Fallen-[0-9]"') do (
    set LATEST_JAR=%%F
    goto :found_jar
)

:found_jar
if not defined LATEST_JAR (
    echo ERROR: No Fallen jar found in %BUILD_DIR%
    pause
    exit /b 1
)

echo Found: %LATEST_JAR%
echo.

REM Check if server is running
tasklist /FI "IMAGENAME eq java.exe" 2>NUL | find /I /N "java.exe">NUL
if "%ERRORLEVEL%"=="0" (
    echo ============================================
    echo WARNING: Java processes detected!
    echo ============================================
    echo.
    echo The server might be running. You should:
    echo 1. Stop the server first
    echo 2. Run this script again
    echo 3. Start the server
    echo.
    echo Press Ctrl+C to cancel, or
    pause
)

REM Backup existing plugin
if exist "%PROD_SERVER%\plugins\Fallen.jar" (
    echo Backing up existing plugin...
    copy /Y "%PROD_SERVER%\plugins\Fallen.jar" "%PROD_SERVER%\plugins\Fallen.jar.backup"
    echo Backup created: Fallen.jar.backup
)

REM Copy new build
echo.
echo Copying %LATEST_JAR% to production server...
copy /Y "%BUILD_DIR%\%LATEST_JAR%" "%PROD_SERVER%\plugins\Fallen.jar"

if %ERRORLEVEL% EQU 0 (
    echo.
    echo ============================================
    echo SUCCESS!
    echo ============================================
    echo.
    echo Updated: %PROD_SERVER%\plugins\Fallen.jar
    echo From: %LATEST_JAR%
    echo Backup: Fallen.jar.backup
    echo.
    echo You can now start the server.
) else (
    echo.
    echo ============================================
    echo ERROR: Failed to copy plugin
    echo ============================================
    echo.
    if exist "%PROD_SERVER%\plugins\Fallen.jar.backup" (
        echo Restoring backup...
        copy /Y "%PROD_SERVER%\plugins\Fallen.jar.backup" "%PROD_SERVER%\plugins\Fallen.jar"
        echo Backup restored.
    )
)

echo.
pause
