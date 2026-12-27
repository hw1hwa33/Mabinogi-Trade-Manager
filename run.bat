@echo off
cd /d "%~dp0"
if not exist dist\Mabinogi-Trade-Manager.jar (
  echo JAR not found. Run build.bat with JDK 17 or later first.
  pause
  exit /b 1
)
java -jar dist\Mabinogi-Trade-Manager.jar
if errorlevel 1 pause
