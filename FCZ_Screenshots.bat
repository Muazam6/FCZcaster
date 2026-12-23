@echo off
setlocal EnableExtensions EnableDelayedExpansion
title FCZcaster - photograph every page and check for crashes
cd /d "%~dp0"
set "OUT=%~dp0screenshots"
set "LOG=%OUT%\shots_log.txt"
set "PKG=com.friendchatzone.fczcaster.debug"
set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
if not exist "%ADB%" set "ADB=adb"
if not exist "%OUT%" mkdir "%OUT%"

echo This builds the app, installs it, then opens every page once and takes a picture.
echo Unlock the phone, keep the screen ON and don't touch it until it says Done.
echo.
rem The build script pauses at the end; feed it a key so this one carries on.
echo.| call "%~dp0FCZ_Quick_Build_Install.bat"
cd /d "%~dp0"
findstr /c:"INSTALL_RESULT=OK" "%~dp0build_log.txt" >nul
if errorlevel 1 (
  echo Build or install failed. Tell Claude "build failed".
  pause
  exit /b 1
)

echo Screenshots started %date% %time%> "%LOG%"
"%ADB%" shell wm size >> "%LOG%" 2>&1
"%ADB%" shell wm density >> "%LOG%" 2>&1
"%ADB%" shell getprop ro.build.version.release >> "%LOG%" 2>&1
"%ADB%" shell getprop ro.product.model >> "%LOG%" 2>&1
"%ADB%" shell settings get system font_scale >> "%LOG%" 2>&1
"%ADB%" logcat -b crash -c >nul 2>&1
"%ADB%" shell input keyevent KEYCODE_WAKEUP >nul 2>&1

for %%s in (live_ready live_connecting live_air live_guests live_weak error_air live_empty player library library_playlists library_select playlist mixer setup theme server quality help about slate_air sand_ready lilac_ready) do (
  echo   %%s
  "%ADB%" shell am start -S -W -n %PKG%/com.fczcaster.DemoActivity --es scene %%s >> "%LOG%" 2>&1
  timeout /t 4 /nobreak >nul
  "%ADB%" exec-out screencap -p > "%OUT%\%%s.png"
)
echo ===== memory and frames =====>> "%LOG%"
"%ADB%" shell am start -S -W -n %PKG%/com.fczcaster.DemoActivity --es scene live_air >nul 2>&1
timeout /t 5 /nobreak >nul
"%ADB%" shell dumpsys gfxinfo %PKG% reset >nul 2>&1
timeout /t 15 /nobreak >nul
"%ADB%" shell top -b -n 1 -m 12 >> "%LOG%" 2>&1
"%ADB%" shell dumpsys gfxinfo %PKG% >> "%LOG%" 2>&1
"%ADB%" shell dumpsys meminfo %PKG% >> "%LOG%" 2>&1
echo ===== crashes =====>> "%LOG%"
"%ADB%" logcat -b crash -d >> "%LOG%" 2>&1
"%ADB%" shell am force-stop %PKG% >nul 2>&1
echo SHOTS_DONE>> "%LOG%"
echo.
echo Done. Tell Claude "screenshots ready".
pause
