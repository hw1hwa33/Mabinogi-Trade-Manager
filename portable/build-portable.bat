@echo off
setlocal
cd /d "%~dp0"
echo This builds an offline Windows x64 portable application.
echo It downloads the official Eclipse Temurin 21 JDK, verifies SHA-256,
echo builds a small Java runtime and makes a shareable ZIP.
echo No administrator rights or Java installation are required.
echo.
powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File "%~dp0build-portable.ps1"
set "RC=%ERRORLEVEL%"
echo.
if not "%RC%"=="0" echo Build failed. See the message above.
pause
exit /b %RC%
