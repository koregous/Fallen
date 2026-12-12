@echo off
echo ============================================
echo Build Plugin and Update All Servers
echo ============================================
echo.

set "PROJECT_DIR=.."

echo Step 1: Building plugin...
echo ============================================
cd "%PROJECT_DIR%"
call gradlew.bat build -x test

if %ERRORLEVEL% NEQ 0 (
    echo.
    echo ============================================
    echo BUILD FAILED!
    echo ============================================
    pause
    exit /b 1
)

echo.
echo ============================================
echo BUILD SUCCESS!
echo ============================================

cd test-servers

echo.
echo Step 2: Updating all servers...
echo ============================================
call update-all-servers.bat

echo.
echo ============================================
echo All Done!
echo ============================================
echo.
echo The plugin has been built and deployed to:
echo   - test-1.21.4
echo   - test-1.21.6
echo   - Production server
echo.
echo Ready to test!
echo.
pause
