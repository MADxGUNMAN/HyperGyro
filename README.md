# HyperGyro

A small Android app that pins the gyroscope at a high sample rate so other apps
reading the sensor get fresher data with less latency. Built for gyro aiming in
games where the default sensor rate feels sluggish.

Native Kotlin, no third-party dependencies. The release APK is about 340 KB and
contains no native libraries, so a single APK runs on every device.

## How it works

Android drives each physical sensor at the fastest rate requested by *any*
client, and every reader then sees that faster stream. HyperGyro registers a
listener on the gyroscope purely to raise that shared rate; its sensor callback
is intentionally empty and does no work with the samples.

Two details do the actual work:

- **Sampling period.** Requesting `0us` gets the hardware ceiling, 416 Hz on an
  LSM6DSO. Reaching anything below 5000us (200 Hz) requires the
  `HIGH_SAMPLING_RATE_SENSORS` permission; without it the framework throws and
  the app is silently capped at 200 Hz.
- **Batching off.** `maxReportLatencyUs = 0` stops the HAL buffering samples in
  its FIFO before delivery. `SENSOR_DELAY_FASTEST` alone does not disable this,
  which is why the explicit `registerListener` overload is used.

### Honest scope

This raises the sensor's output rate and removes buffering delay. It does not
change how another app processes the data it receives. The gain is real but
measured in milliseconds, and it depends on your hardware's maximum rate.

## Speed options

| Option   | Period   | Rate            | Notes                                  |
|----------|----------|-----------------|----------------------------------------|
| Balanced | 10000us  | 100 Hz          | Lightest on battery                    |
| High     | 5000us   | 200 Hz          | Fastest rate needing no permission     |
| Maximum  | 0us      | hardware max    | 416 Hz on LSM6DSO; needs the permission |

Rates shown in the UI are read from `Sensor.minDelay` at runtime, not hardcoded.
Changing the option re-registers the sensor on the running service without
restarting it. If a ROM refuses the sub-5ms request, it falls back to 200 Hz
rather than failing.

## Memory design

The sensor work needs no UI, so `GyroService` runs in its own process via
`android:process=":gyro"`. The system can reclaim the UI process while the
service keeps the sensor pinned.

| Process     | PSS    | Private dirty |
|-------------|--------|---------------|
| UI          | ~72 MB | -             |
| `:gyro`     | ~10 MB | ~3.9 MB       |

Roughly 10 MB is the unavoidable baseline for any Android process (ART runtime
plus proportionally-counted framework pages); ~3.9 MB is what the service
genuinely costs.

## Verifying it works

Don't take the UI's word for it — ask the sensor service directly:

```powershell
adb shell "dumpsys sensorservice | grep GyroService"
```

A line like this is what you want, and `batchingPeriod` must be `0`:

```
+ 0x25 pid=... package=...GyroService samplingPeriod=2404us batchingPeriod=0us
```

See [command.md](command.md) for the full set of build, install and inspection
commands.

## Keeping it alive

Aggressive OEM power management (MIUI especially) will kill the service while
you game. If it stops on its own, grant the app unrestricted battery use and
lock it in the recents list.

The service does not start on boot; open the app once after a reboot.

## Before publishing

- `applicationId` is `com.example.gyroscop`. The Play Store rejects
  `com.example.*`, so change it.
- Release builds are currently signed with the debug keystore. Add a real
  signing config in `app/build.gradle.kts`.

## Build

```powershell
.\gradlew.bat :app:assembleRelease
```

Output: `app/build/outputs/apk/release/app-release.apk`

Requires the Android SDK; set `sdk.dir` in `local.properties`.
