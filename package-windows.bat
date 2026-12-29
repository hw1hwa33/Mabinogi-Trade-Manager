@echo off
setlocal
cd /d "%~dp0"
if not exist "dist\Mabinogi-Trade-Manager.jar" (
  echo JAR not found. Run build.bat first.
  goto fail
)
if exist "package\MabiTradeCalc" (
  echo package\MabiTradeCalc already exists. Move it to a backup folder before rebuilding.
  goto fail
)
set "JPACKAGE=jpackage.exe"
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\jpackage.exe" set "JPACKAGE=%JAVA_HOME%\bin\jpackage.exe"
if not exist "build\jpackage-input" mkdir "build\jpackage-input"
copy /Y "dist\Mabinogi-Trade-Manager.jar" "build\jpackage-input\Mabinogi-Trade-Manager.jar" >nul
if errorlevel 1 goto fail
"%JPACKAGE%" --type app-image --name MabiTradeCalc --app-version 2.10 --jlink-options "--strip-debug --no-man-pages --no-header-files" --add-modules java.desktop,java.net.http,jdk.crypto.ec,jdk.charsets,jdk.localedata --icon "portable\payload\MabiTradeCalc.ico" --input "build\jpackage-input" --main-jar Mabinogi-Trade-Manager.jar --main-class mabitrade.MainFrame --dest package
if errorlevel 1 (
  echo Packaging failed. A Windows JDK 17 or later with jpackage is required.
  goto fail
)
echo Built package\MabiTradeCalc\MabiTradeCalc.exe
echo Keep the entire MabiTradeCalc folder together. It contains the Java runtime.
pause
exit /b 0
:fail
pause
exit /b 1
