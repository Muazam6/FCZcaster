@echo off
setlocal EnableExtensions
title FCZCaster - quick build and install (no clean)
cd /d "%~dp0"
set "LOG=%~dp0build_log.txt"
echo FCZCaster build started %date% %time% > "%LOG%"

rem ---- Build from the real folder. C:\Muazam\PROJECTS links to D:\PROJECTS, and the Android
rem      build tool fails ("different roots") when one folder has two drive letters.
rem      Only switch if the D: folder is the SAME folder (this script exists there too).
set "ROOT=%~dp0"
rem      Only for the copy under C:\Muazam\PROJECTS. Any other folder builds itself.
if /i "%CD:~0,18%"=="C:\Muazam\PROJECTS" if exist "D:\PROJECTS\FCZcaster\FCZ_MobileAPP\FCZ_Build_Install.bat" set "ROOT=D:\PROJECTS\FCZcaster\FCZ_MobileAPP\"
cd /d "%ROOT%"
echo Building in %ROOT%>> "%LOG%"

rem ---- Java: use JAVA_HOME if set, otherwise Android Studio's bundled JDK ----
if not defined JAVA_HOME if exist "%ProgramFiles%\Android\Android Studio\jbr\bin\java.exe" set "JAVA_HOME=%ProgramFiles%\Android\Android Studio\jbr"
if not defined ANDROID_HOME if exist "%LOCALAPPDATA%\Android\Sdk" set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"
echo JAVA_HOME=%JAVA_HOME%>> "%LOG%"

rem ---- adb from the Android SDK in local.properties ----
set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
if not exist "%ADB%" set "ADB=adb"

echo.
echo [1/3] Building the app (first build can take 5-10 minutes)...
echo ===== gradlew assembleDebug =====>> "%LOG%"
call gradlew.bat assembleDebug --console=plain >> "%LOG%" 2>&1
if errorlevel 1 (
  echo BUILD_RESULT=FAILED>> "%LOG%"
  echo.
  echo BUILD FAILED. Tell Claude "build failed" - it will read build_log.txt and fix it.
  pause
  exit /b 1
)
echo BUILD_RESULT=OK>> "%LOG%"

set "APK="
for /r "app\build\outputs\apk\debug" %%f in (*.apk) do set "APK=%%f"
echo APK=%APK%>> "%LOG%"
if defined APK copy /y "%APK%" "%ROOT%..\FCZCaster-2.2.0-debug.apk" >nul

echo.
echo [2/3] Installing on your phone...
echo ===== adb devices =====>> "%LOG%"
"%ADB%" devices -l >> "%LOG%" 2>&1
echo ===== adb install =====>> "%LOG%"
"%ADB%" install -r "%APK%" >> "%LOG%" 2>&1
if errorlevel 1 (
  echo INSTALL_RESULT=FAILED>> "%LOG%"
  echo.
  echo Install failed. Check the phone: USB debugging ON, accept the "Allow USB debugging" prompt,
  echo and on Xiaomi/Redmi also turn on "Install via USB". The APK was copied to:
  echo   %ROOT%..\FCZCaster-2.2.0-debug.apk
  pause
  exit /b 2
)
echo INSTALL_RESULT=OK>> "%LOG%"

echo.
echo [3/3] Launching FCZCaster...
"%ADB%" shell monkey -p com.friendchatzone.fczcaster.debug -c android.intent.category.LAUNCHER 1 >> "%LOG%" 2>&1
echo ALL_DONE>> "%LOG%"
echo.
echo Done! FCZCaster is installed and opening on your phone.
pause
