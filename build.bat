@echo off
setlocal
cd /d "%~dp0"
if exist build\classes rmdir /s /q build\classes
if exist build\test-classes rmdir /s /q build\test-classes
mkdir build\classes
mkdir build\test-classes
if not exist dist mkdir dist
(for /r src\main\java %%f in (*.java) do @echo "%%f") > build\main-sources.txt
(for /r src\test\java %%f in (*.java) do @echo "%%f") > build\test-sources.txt
javac --release 17 -encoding UTF-8 -d build\classes @build\main-sources.txt
if errorlevel 1 goto fail
javac --release 17 -encoding UTF-8 -cp build\classes -d build\test-classes @build\test-sources.txt
if errorlevel 1 goto fail
xcopy "src\main\resources\*" "build\classes\" /E /I /Y >nul
if errorlevel 1 goto fail
java -ea -Djava.awt.headless=true -cp "build\classes;build\test-classes" mabitrade.AppTest
if errorlevel 1 goto fail
jar --create --file dist\Mabinogi-Trade-Manager.jar --main-class mabitrade.MainFrame -C build\classes .
if errorlevel 1 goto fail
echo Built dist\Mabinogi-Trade-Manager.jar
exit /b 0
:fail
echo Build failed. Check that Java JDK 17 or later is on PATH.
exit /b 1
