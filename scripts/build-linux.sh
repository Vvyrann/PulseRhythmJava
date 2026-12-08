#!/usr/bin/env bash
# Builds a self-contained Linux app image with jpackage (the Windows script is build-windows.bat).
set -euo pipefail
cd "$(dirname "$0")/.."
mvn -q -DskipTests package
rm -rf dist build/jpackage-input && mkdir -p build/jpackage-input
cp target/pulse-rhythm.jar build/jpackage-input/
jpackage --type app-image --name "PULSE Rhythm" --app-version 1.0.0 \
  --input build/jpackage-input --main-jar pulse-rhythm.jar --main-class app.Main \
  --add-modules java.desktop,java.logging,java.prefs,java.sql,jdk.unsupported \
  --java-options "-Dsun.java2d.opengl=false" --java-options "-Xms128m" --dest dist
echo "Done: dist/PULSE Rhythm/bin/PULSE Rhythm"
