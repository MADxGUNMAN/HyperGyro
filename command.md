# HyperGyro - Command Reference

Native Android (Kotlin) project. Run everything from the project root
(`d:\Developement\Mobile\Flutter\HyperGyro`).

`adb` lives at `%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe`. It is on the
user PATH, so a new terminal can just call `adb`.

---

## Build

```powershell
# Debug APK -> app\build\outputs\apk\debug\app-debug.apk
.\gradlew.bat :app:assembleDebug

# Release APK (minified + resource shrinking) -> app\build\outputs\apk\release\
.\gradlew.bat :app:assembleRelease

# Both
.\gradlew.bat :app:assemble

# Android App Bundle for Play Store
.\gradlew.bat :app:bundleRelease
```

## Install / run

```powershell
# Build and install debug in one step
.\gradlew.bat :app:installDebug

# Install a release APK over an existing install
adb install -r app\build\outputs\apk\release\app-release.apk

# Reinstall from scratch (clears app data and permissions)
adb uninstall com.example.gyroscop
adb install app\build\outputs\apk\release\app-release.apk

# Launch it
adb shell monkey -p com.example.gyroscop -c android.intent.category.LAUNCHER 1

# Force stop
adb shell am force-stop com.example.gyroscop
```

## Clean

```powershell
.\gradlew.bat clean

# Also drop Gradle's caches for this project
Remove-Item -Recurse -Force .gradle, app\build, build -ErrorAction SilentlyContinue

# Stop background Gradle daemons
.\gradlew.bat --stop
```

## Inspect / verify

```powershell
# App's own log tag
adb logcat -s HyperGyro:V

# Crashes only
adb logcat -s AndroidRuntime:E

# Confirm the gyroscope rate actually applied. Look for a line like
#   + 0x25 pid=... package=...GyroService samplingPeriod=2404us batchingPeriod=0us
# samplingPeriod is microseconds per sample: 2404us = 416 Hz, 5000us = 200 Hz,
# 10000us = 100 Hz. batchingPeriod must be 0 for lowest latency.
adb shell "dumpsys sensorservice | grep GyroService"

# The gyroscope's hardware limits (maxRate is the ceiling "Maximum" can reach)
adb shell "dumpsys sensorservice | grep -i 'Gyroscope Non-wakeup'"

# Memory. TOTAL PSS is the headline number, Private Dirty is what this app
# genuinely costs. The :gyro process is the one that stays resident.
adb shell dumpsys meminfo com.example.gyroscop:gyro
adb shell dumpsys meminfo com.example.gyroscop

# Which processes are alive
adb shell "ps -A -o PID,RSS,NAME | grep gyroscop"

# Is the service actually running (a lingering process is not the same thing)
adb shell "dumpsys activity services com.example.gyroscop"

# APK size
Get-ChildItem app\build\outputs\apk\release\*.apk | Select-Object Name, Length
```

## Devices

```powershell
adb devices -l
adb kill-server; adb start-server   # if the phone stops being detected
```

## Launcher icon

Sources live in `assets\icon\` and are build-time only; they are not packaged.
`logo-original.png` is the untouched artwork.

Regenerating requires Flutter tooling, which this project no longer uses. To
change the icon now, replace the PNGs in
`app\src\main\res\mipmap-*\ic_launcher.png` and
`app\src\main\res\drawable-*\ic_launcher_foreground.png`, or use Android
Studio's Image Asset wizard.

---

## Notes

- `applicationId` is still `com.example.gyroscop`, kept so installs upgrade in
  place. It must be changed before publishing, since `com.example.*` is rejected
  by the Play Store.
- Release builds are signed with the debug keystore. Add a real signing config
  in `app\build.gradle.kts` before distributing.
- The service does not start on boot; open the app once after a reboot.
