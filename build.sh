#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")"
rm -rf build/classes build/test-classes
mkdir -p build/classes build/test-classes dist
find src/main/java -name '*.java' > build/main-sources.txt
find src/test/java -name '*.java' > build/test-sources.txt
# A full JDK is recommended. These module entrypoints also work when tool binaries are absent.
if command -v javac >/dev/null 2>&1; then
  javac --release 17 -encoding UTF-8 -d build/classes @build/main-sources.txt
  javac --release 17 -encoding UTF-8 -cp build/classes -d build/test-classes @build/test-sources.txt
else
  java -m jdk.compiler/com.sun.tools.javac.Main -source 17 -target 17 -encoding UTF-8 -d build/classes @build/main-sources.txt
  java -m jdk.compiler/com.sun.tools.javac.Main -source 17 -target 17 -encoding UTF-8 -cp build/classes -d build/test-classes @build/test-sources.txt
fi
cp -R src/main/resources/. build/classes/
java -ea -Djava.awt.headless=true -cp build/classes:build/test-classes mabitrade.AppTest
if command -v jar >/dev/null 2>&1; then
  jar --create --file dist/Mabinogi-Trade-Manager.jar --main-class mabitrade.MainFrame -C build/classes .
else
  java -m jdk.jartool/sun.tools.jar.Main --create --file dist/Mabinogi-Trade-Manager.jar --main-class mabitrade.MainFrame -C build/classes .
fi
printf '\nBuilt dist/Mabinogi-Trade-Manager.jar\n'
