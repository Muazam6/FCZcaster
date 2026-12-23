@echo off
setlocal EnableExtensions
title FCZCaster - Play Store release build (AAB)
cd /d "%~dp0"
set "LOG=%~dp0release_build_log.txt"
echo FCZCaster release build started %date% %time% > "%LOG%"

set "ROOT=%~dp0"
rem      Only for the copy under C:\Muazam\PROJECTS. Any other folder builds itself.
if /i "%CD:~0,18%"=="C:\Muazam\PROJECTS" if exist "D:\PROJECTS\FCZcaster\FCZ_MobileAPP\FCZ_Build_Install.bat" set "ROOT=D:\PROJECTS\FCZcaster\FCZ_MobileAPP\"
cd /d "%ROOT%"
echo Building in %ROOT%>> "%LOG%"

if not defined JAVA_HOME if exist "%ProgramFiles%\Android\Android Studio\jbr\bin\java.exe" set "JAVA_HOME=%ProgramFiles%\Android\Android Studio\jbr"
if not defined ANDROID_HOME if exist "%LOCALAPPDATA%\Android\Sdk" set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"

if not exist "keystore.properties" (
  echo RELEASE_RESULT=NO_KEYSTORE>> "%LOG%"
  echo keystore.properties is missing - the bundle would be unsigned. Play Store needs it signed.
  pause
  exit /b 1
)

echo.
echo Stopping old Gradle background processes (they lock build files)...
call gradlew.bat --stop >> "%LOG%" 2>&1
rem Old release outputs only - a locked lint cache must not fail the build.
if exist "app\build\outputs\bundle\release" rmdir /s /q "app\build\outputs\bundle\release" >nul 2>&1
if exist "app\build\outputs\apk\release" rmdir /s /q "app\build\outputs\apk\release" >nul 2>&1
if exist "app\build\intermediates\lint-cache" rmdir /s /q "app\build\intermediates\lint-cache" >nul 2>&1

echo.
echo Building signed release bundle for Google Play (5-15 minutes)...
call gradlew.bat bundleRelease assembleRelease --console=plain >> "%LOG%" 2>&1
if errorlevel 1 (
  echo RELEASE_RESULT=FAILED>> "%LOG%"
  echo.
  echo RELEASE BUILD FAILED. Tell Claude "release failed" - it will read release_build_log.txt.
  pause
  exit /b 1
)

set "AAB="
for /r "app\build\outputs\bundle\release" %%f in (*.aab) do set "AAB=%%f"
if not exist "releases" mkdir "releases"
if defined AAB copy /y "%AAB%" "releases\FCZcaster-2.2.0-release.aab" >nul
echo AAB=%AAB%>> "%LOG%"
echo RELEASE_RESULT=OK>> "%LOG%"

rem ---- Signed release APK: share it directly, and it is installed on the phone for a final check ----
set "APK="
for /r "app\build\outputs\apk\release" %%f in (*.apk) do set "APK=%%f"
if defined APK copy /y "%APK%" "releases\FCZcaster-2.2.0.apk" >nul
set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
if not exist "%ADB%" set "ADB=adb"
echo.
echo Installing the release APK on your phone...
echo ===== adb install release =====>> "%LOG%"
"%ADB%" install -r "%APK%" >> "%LOG%" 2>&1
if errorlevel 1 (
  echo RELEASE_INSTALL=FAILED>> "%LOG%"
  echo Could not install the test copy. If the Play Store version is on this phone,
  echo uninstall it first, then run FCZ_Install_Release_Test.bat.
) else (
  echo RELEASE_INSTALL=OK>> "%LOG%"
  "%ADB%" shell monkey -p com.friendchatzone.fczcaster -c android.intent.category.LAUNCHER 1 >> "%LOG%" 2>&1
  echo Release APK installed and opening.
)
echo.
echo Done!
echo   Google Play:  %ROOT%releases\FCZcaster-2.2.0-release.aab
echo   Share / APK:  %ROOT%releases\FCZcaster-2.2.0.apk
explorer "%ROOT%releases"
pause
