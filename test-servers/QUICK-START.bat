@echo off
echo ============================================
echo Fallen Plugin Multi-Version Test Setup
echo ============================================
echo.
echo This will set up two test servers:
echo   1. Paper 1.21.4 (port 25565) - Chat UI
echo   2. Paper 1.21.6 (port 25566) - Dialog UI
echo.
echo Requirements:
echo   - Java 21+ installed
echo   - Internet connection for downloads
echo   - ~500MB disk space
echo.
pause

echo.
echo ============================================
echo Step 1: Setting up Server A (1.21.4)
echo ============================================
cd test-1.21.4
call setup-server.bat
cd ..

echo.
echo ============================================
echo Step 2: Setting up Server B (1.21.6)
echo ============================================
cd test-1.21.6
call setup-server.bat
cd ..

echo.
echo ============================================
echo Setup Complete!
echo ============================================
echo.
echo Next Steps:
echo.
echo 1. Test locally:
echo    - Run test-1.21.4\start.bat
echo    - Run test-1.21.6\start.bat
echo    - Connect to localhost:25565 or localhost:25566
echo.
echo 2. For public access (optional):
echo    - Download playit.gg from https://playit.gg/download
echo    - Place playit.exe in this folder
echo    - Run setup-playit.bat
echo.
echo 3. Test checklist in README.md
echo.
pause
