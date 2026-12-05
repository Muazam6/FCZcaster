@echo off
setlocal EnableExtensions
title FCZCaster - install only (no build)
cd /d "%~dp0"
set "LOG=%~dp0build_log.txt"
echo FCZCaster install-only started %date% %time% > "%LOG%"

set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
if not exist "%ADB%" set "ADB=adb"

set "APK="
for /r "app\build\outputs\apk\debug" %%f in (*.apk) do set "APK=%%f"
if not defined APK (
  echo INSTALL_RESULT=NO_APK>> "%LOG%"
  echo No built APK found. Run FCZ_Quick_Build_Install.bat first.
  pause
  exit /b 1
)
echo APK=%APK%>> "%LOG%"

echo Waiting for your phone... (unlock it and tap "Allow" on the USB debugging prompt)
echo ===== adb devices =====>> "%LOG%"
"%ADB%" start-server >nul 2>&1
"%ADB%" wait-for-device
"%ADB%" devices -l >> "%LOG%" 2>&1

echo Installing...
echo ===== adb install =====>> "%LOG%"
"%ADB%" install -r "%APK%" >> "%LOG%" 2>&1
if errorlevel 1 (
  echo INSTALL_RESULT=FAILED>> "%LOG%"
  echo.
  echo Install failed. On the phone: USB debugging ON, accept "Allow USB debugging",
  echo and on Xiaomi/Redmi also turn on "Install via USB".
  pause
  exit /b 2
)
echo INSTALL_RESULT=OK>> "%LOG%"
"%ADB%" shell monkey -p com.friendchatzone.fczcaster.debug -c android.intent.category.LAUNCHER 1 >> "%LOG%" 2>&1
echo ALL_DONE>> "%LOG%"
echo.
echo Done! FCZCaster is installed and opening on your phone.
pause
