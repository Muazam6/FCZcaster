@echo off
setlocal EnableExtensions
title FCZCaster - install release test copy
cd /d "%~dp0"
set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
if not exist "%ADB%" set "ADB=adb"
if not exist "releases\FCZcaster-2.0.2.apk" (
  echo Run FCZ_Build_PlayStore_Release.bat first.
  pause
  exit /b 1
)
echo Waiting for your phone...
"%ADB%" wait-for-device
"%ADB%" install -r "releases\FCZcaster-2.0.2.apk"
if errorlevel 1 (
  echo Install failed. Uninstall any Play Store copy of FCZcaster from the phone, then try again.
  pause
  exit /b 2
)
"%ADB%" shell monkey -p com.friendchatzone.fczcaster -c android.intent.category.LAUNCHER 1
echo Done.
pause
