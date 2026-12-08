@echo off
REM ============================================================================
REM  PULSE // Rhythm - Windows build (run this ON WINDOWS; jpackage cannot cross-build)
REM
REM  Needs:  JDK 17 or newer (jpackage included) and Maven, both on PATH.
REM          WiX Toolset 3.x on PATH ONLY for the installer option.
REM
REM    scripts\build-windows.bat             app image + portable ZIP
REM                                          dist\PULSE Rhythm\PULSE Rhythm.exe
REM                                          dist\PULSE-Rhythm-1.0.0-windows-portable.zip
REM    scripts\build-windows.bat installer   additionally dist\PULSE Rhythm-1.0.0.exe (setup wizard)
REM
REM  The result bundles its own Java runtime and every dependency: the player needs no Java, Maven,
REM  browser or internet connection, and no console window opens.
REM ============================================================================
setlocal
cd /d "%~dp0\.."

set APPNAME=PULSE Rhythm
set VERSION=1.0.0
REM Keep this GUID forever: it lets a new installer upgrade the old one in place.
set UPGRADE_UUID=6b1f0c0e-5d52-4c3f-9a5e-2f7a4a0c91d7

where mvn >nul 2>nul || (echo ERROR: Maven not found on PATH. & exit /b 1)
where jpackage >nul 2>nul || (echo ERROR: jpackage not found. Install a JDK 17+ and put its bin folder on PATH. & exit /b 1)

echo [1/4] Building shaded jar with Maven...
call mvn -q -DskipTests package || (echo ERROR: Maven build failed. & exit /b 1)
if not exist target\pulse-rhythm.jar (echo ERROR: target\pulse-rhythm.jar was not produced. & exit /b 1)

echo [2/4] Staging jpackage input...
if exist dist rmdir /s /q dist
if exist build\jpackage-input rmdir /s /q build\jpackage-input
mkdir build\jpackage-input || exit /b 1
copy /y target\pulse-rhythm.jar build\jpackage-input\ >nul || exit /b 1

echo [3/4] Creating the app image (bundled runtime)...
REM No --win-console: the launcher is a GUI app, so no CMD window appears.
REM User data (songs, scores, settings) lives in the APPDATA folder (PulseRhythm)\PulseRhythm, never in the install folder,
REM so it survives updates and re-installs.
jpackage --type app-image --name "%APPNAME%" --app-version %VERSION% --vendor "PULSE" ^
  --input build\jpackage-input --main-jar pulse-rhythm.jar --main-class app.Main ^
  --add-modules java.desktop,java.logging,java.prefs,java.sql,jdk.unsupported ^
  --java-options "-Dsun.java2d.opengl=false" --java-options "-Xms128m" ^
  --dest dist || (echo ERROR: jpackage app-image failed. & exit /b 1)

echo [4/4] Creating the portable ZIP...
powershell -NoProfile -ExecutionPolicy Bypass -Command "Compress-Archive -Path 'dist\%APPNAME%' -DestinationPath 'dist\PULSE-Rhythm-%VERSION%-windows-portable.zip' -Force" || (echo ERROR: ZIP failed. & exit /b 1)

if /i "%1"=="installer" (
  echo [extra] Creating the installer ^(needs WiX 3^)...
  jpackage --type exe --name "%APPNAME%" --app-version %VERSION% --vendor "PULSE" ^
    --input build\jpackage-input --main-jar pulse-rhythm.jar --main-class app.Main ^
    --add-modules java.desktop,java.logging,java.prefs,java.sql,jdk.unsupported ^
    --java-options "-Dsun.java2d.opengl=false" --java-options "-Xms128m" ^
    --win-menu --win-shortcut --win-dir-chooser --win-upgrade-uuid %UPGRADE_UUID% ^
    --dest dist || (echo ERROR: installer failed - is WiX 3 on PATH? & exit /b 1)
)

echo.
echo Done.
echo   Double-click:  dist\%APPNAME%\%APPNAME%.exe
echo   Portable ZIP:  dist\PULSE-Rhythm-%VERSION%-windows-portable.zip
exit /b 0
