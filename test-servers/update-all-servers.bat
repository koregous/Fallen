@echo off
echo ============================================
echo Update All Servers with Latest Build
echo ============================================
echo.

set "BUILD_DIR=..\build\libs"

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
echo This will update:
echo   1. Test Server 1.21.4 (test-1.21.4\plugins\)
echo   2. Test Server 1.21.6 (test-1.21.6\plugins\)
echo   3. Production Server (D:\Minecraft\Minecraft Servers\Fallen (Paper)\plugins\)
echo.
pause

REM Update test servers
echo.
echo ============================================
echo Updating Test Servers
echo ============================================

if exist "test-1.21.4\plugins" (
    echo.
    echo [1/2] Updating test-1.21.4...
    copy /Y "%BUILD_DIR%\%LATEST_JAR%" "test-1.21.4\plugins\Fallen.jar"
    if %ERRORLEVEL% EQU 0 (
        echo ✓ test-1.21.4 updated
    ) else (
        echo ✗ test-1.21.4 failed
    )
) else (
    echo [1/2] test-1.21.4\plugins not found (run setup-server.bat first)
)

if exist "test-1.21.6\plugins" (
    echo.
    echo [2/2] Updating test-1.21.6...
    copy /Y "%BUILD_DIR%\%LATEST_JAR%" "test-1.21.6\plugins\Fallen.jar"
    if %ERRORLEVEL% EQU 0 (
        echo ✓ test-1.21.6 updated
    ) else (
        echo ✗ test-1.21.6 failed
    )
) else (
    echo [2/2] test-1.21.6\plugins not found (run setup-server.bat first)
)

REM Update production server
set "PROD_SERVER=D:\Minecraft\Minecraft Servers\Fallen (Paper)"

echo.
echo ============================================
echo Updating Production Server
echo ============================================

if exist "%PROD_SERVER%\plugins" (
    echo.
    echo Backing up existing plugin...
    if exist "%PROD_SERVER%\plugins\Fallen.jar" (
        copy /Y "%PROD_SERVER%\plugins\Fallen.jar" "%PROD_SERVER%\plugins\Fallen.jar.backup" >nul
        echo ✓ Backup created
    )
    
    echo Copying %LATEST_JAR%...
    copy /Y "%BUILD_DIR%\%LATEST_JAR%" "%PROD_SERVER%\plugins\Fallen.jar"
    if %ERRORLEVEL% EQU 0 (
        echo ✓ Production server updated
    ) else (
        echo ✗ Production server failed
        if exist "%PROD_SERVER%\plugins\Fallen.jar.backup" (
            echo   Restoring backup...
            copy /Y "%PROD_SERVER%\plugins\Fallen.jar.backup" "%PROD_SERVER%\plugins\Fallen.jar" >nul
        )
    )
) else (
    echo Production server not found at: %PROD_SERVER%
)

echo.
echo ============================================
echo Update Complete
echo ============================================
echo.
echo Updated with: %LATEST_JAR%
echo.
echo Next steps:
echo   - Restart any running servers
echo   - Check server logs for successful load
echo   - Test plugin functionality
echo.
pause
