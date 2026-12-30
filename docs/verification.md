# Verification

## Before the device

```sh
scripts/host-tests.sh                   # SSC negotiation, codec state, frames, bitrate, packets, dispatch
./gradlew testDebugUnitTest assembleDebug
```

### Result recorded in this checkout (2026-12-27)

- `./gradlew :codec-ssc:testDebugUnitTest --console=plain` — **passed**. The XML reports include
  `BudsManagersTest` (5 tests) and the existing `BudsSpatialProtocolTest` (2 tests): 7 run, 0
  failures, 0 errors, 0 skipped. Re-running the same task after the app-build changes reported
  `BUILD SUCCESSFUL` with all 31 tasks up-to-date. The compiler emitted deprecation and
  Kotlin-metadata warnings.
- Plain `./gradlew testDebugUnitTest --console=plain` initially **could not configure `:app`**:
  AGP stopped with `LicenceNotAcceptedException` for `ndk;30.0.16138531`. After accepting the SDK
  licences and installing that NDK plus CMake 4.1.2, the app build below succeeded. The full unit
  test task was not rerun against the installed toolchain; the seven tests above are from the
  `:codec-ssc:testDebugUnitTest` run.
- `scripts/host-tests.sh` — **blocked before compiling tests**. Git Bash reported
  `clang++: command not found` (exit 127); this machine also has no NDK and no installed WSL
  distribution at the time it was run. It was not rerun after the NDK was extracted. Run it in a
  C/C++ toolchain or on-device/CI job that provides `clang++`, and attach its output before treating
  the native host suite as passed.

### Debug APK

```sh
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The debug APK uses package `io.github.wxxsfxyzm.codecinjector` and label `CodecInjector`. It is
signed with the machine's Android Debug key unless release signing is configured. A debug APK
signed with a different key cannot replace an installed official build; uninstall the existing
app first if Android reports `INSTALL_FAILED_UPDATE_INCOMPATIBLE`.

### GitHub Actions cloud build

[`.github/workflows/android-apk.yml`](../.github/workflows/android-apk.yml) builds the debug APK
on GitHub-hosted `ubuntu-latest` runners. It runs for pushes, pull requests targeting `main`, and
manual dispatches. The workflow installs Android Platform 37.0, Build-Tools 37.0.0, NDK
30.0.16138531, CMake 4.1.2 and JDK 25, runs the SSC unit tests, then builds
`:app:assembleDebug`.

Each successful run publishes the installable `CodecInjector-debug.apk` plus its `.sha256` file
as the `CodecInjector-debug-<run-number>` workflow artifact (retained for 14 days). The APK is
signed with the runner's generated Android Debug key and reports package
`io.github.wxxsfxyzm.codecinjector` and label `CodecInjector`. Download it from the Actions run
summary and extract the ZIP before installing the APK. If the phone already has an official build
signed with a different key, uninstall it before installing the cloud-built debug APK.

## Install

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell cmd bluetooth_manager disable && adb shell cmd bluetooth_manager enable
adb shell am force-stop com.samsung.accessory.budsunitemgr
```

## Logs

```sh
adb logcat -s CodecInjector CodecInjectorBuds CodecInjectorSettings
```

| Tag / stage | What it shows |
|---|---|
| `CodecInjector stage=module event=installed` | native hooks installed in the Bluetooth process |
| `stage=module event=symbol_missing` / `hook_failed` | a symbol was not found in this Bluetooth build |
| `event=ssc_encoder_init a=<mtu> b=<48000\|96000>`, `event=dolby_started` | an SSC session started, and its rate |
| `event=aeld_encoder_init a=<mtu> b=<payload capacity>`, `event=aeld_enqueue`, `event=aeld_fault` | an AAC-ELD session started, its first packets, a stopped stream |
| `event=ssc_bitrate a=<bps>` | the encoder bitrate changed (adaptive level or fixed mode) |
| `event=uhq_preferred`, `event=quality_mode` | the per-connection UHQ preference and the bitrate mode |
| `stage=dolby event=stats` | per 500 frames: `timeouts`, `write_full` and `bad` should be 0; `max_wait_us` stays well below a frame |
| `CodecInjectorBuds stage=buds_settings event=installed / uhq_installed / uhq_unavailable` | DexKit resolved the Buds manager's targets; `uhq_unavailable` is expected on the audited Buds2 Pro manager |
| `stage=buds_tap event=attach_sent / yaw` | the head tracking stream and its yaw |
| `CodecInjectorSettings stage=settings_codec / settings_quality` | the Settings hooks and the inserted quality preference |

## Checklist

1. **SSC 48 kHz.** Connect the Buds and play. The Bluetooth device details page shows "SSC", and the
   developer options codec list shows SSC as selected.
2. **Spatial audio and head tracking.** In the Buds manager, turn 360 audio and head tracking on.
   Turn the head about 90° left: the sound stays in front, so it moves to the right ear.
   Turn Bluetooth off and on, reconnect, and check the direction again; this covers both buds' roles.
3. **UHQ.** Turn on "advanced sound quality" in the Buds manager. The stream renegotiates to 96 kHz
   (`ssc_encoder_init b=96000`), with sound, spatial audio and head tracking working.
   Reconnect: it returns at 96 kHz for this device only. Turn it off: back to 48 kHz.
4. **Playback quality.** In developer options, open "SSC playback quality". The entries follow the
   profile (584/291/152 or 192/128/88 kbps). A fixed mode changes `ssc_bitrate` at once, without a
   reconnect. After reconnecting, the mode is adaptive again.
5. **Stability.** Listen for clicks or dropouts in long playback, and check `stage=dolby event=stats`.

## Galaxy Buds2 Pro (`com.samsung.accessory.zenithmgr`)

This path was implemented from APK evidence and has since been tested on a physical device by the
contributor. The checklist below is retained as the regression matrix for follow-up runs and
reports. The complete evidence, fallback expectations and minimal update procedure are in
[Galaxy Buds2 Pro](buds2pro.md).

1. Confirm the installed package and version:

   ```sh
   adb shell pm list packages | grep samsung.accessory
   adb shell dumpsys package com.samsung.accessory.zenithmgr | grep -E 'versionName|versionCode'
   ```

   Enable `com.samsung.accessory.zenithmgr` by hand under LSPosed's module scope, alongside the
   normal Bluetooth/Settings/system scopes, then restart Bluetooth and the manager. A package
   mismatch is a stop-and-audit point, not a reason to edit a wildcard.
2. Launch the manager and filter `adb logcat -s CodecInjector CodecInjectorBuds`. Expect
   `stage=buds_settings event=installed manager=hearable support=...` and
   `stage=buds_settings event=uhq_unavailable manager=hearable`. Missing support or an unexpected
   `uhq_installed` means the matcher must be re-audited against that version.
3. Connect and play. Expect SSC 48 kHz (`ssc_encoder_init ... b=48000`) and no Bluetooth crash or
   A2DP interruption. Reconnect, then switch SSC → AAC/SBC → SSC in developer options; each change
   must leave playable audio. This is the negotiation downgrade/fallback check.
4. In the manager turn on 360 audio, then head tracking. Expect
   `stage=buds_settings event=switch source=protocol`, `stage=buds_tap event=head_tracking enabled=true`,
   `attach_sent`, `attach_success` and changing `event=yaw` while moving the head. Turn tracking
   off with 360 audio still on: `detach_sent`, yaw stops, and the spatial image stays fixed with no
   audio dropout. Turn 360 audio off: playback stays as pure audio.
5. UHQ is intentionally not hooked in this version. If the manager offers an advanced-quality or
   UHQ switch, toggle it and record `ssc_encoder_init` plus `uhq_select`. The module must not log
   `uhq_installed` for Zenith; with the per-device preference absent it targets 48 kHz. A fallback
   to 48 kHz is expected, and sound/spatial/head tracking must keep working. Do not treat a 96 kHz
   result from Samsung's own UI as module support without tracing which process negotiated it.
6. While music is playing run `adb shell am force-stop com.samsung.accessory.zenithmgr`. Audio must
   continue while head tracking stops. Reopen the manager: expect a new SPP session, a
   `stage=buds_settings event=switch source=restore` line with the previous switches, a fresh attach,
   and yaw again. Repeat after a reboot with Autostart enabled and battery saver set to No
   restrictions for both Galaxy Wearable and Galaxy Buds2 Pro Manager.
7. Recheck one Buds4/4 Pro and one Buds3 Pro if available: their `installed`/`uhq_installed` logs,
   96 kHz UHQ, 360 audio, head tracking and manager-restart restoration must be unchanged. Attach
   `logcat` and `dumpsys bluetooth_manager` snapshots when reporting a hardware-specific result.
   The contributor has completed real-device testing; raw captures are not included in this checkout.

## Dolby HAL smoke test

`tools/dolby_hal_smoke` drives the Dolby Spatializer directly, without Bluetooth:

```sh
tools/dolby_hal_smoke/build.sh
adb shell mkdir -p /data/local/tmp/dhal
adb push tools/dolby_hal_smoke/build/dolby_hal_smoke /data/local/tmp/dhal/
adb shell su -c '/data/local/tmp/dhal/dolby_hal_smoke list'
adb shell su -c 'cd /data/local/tmp/dhal && ./dolby_hal_smoke run ccd4cf09-a79d-46c2-9aae-06a1698d6c8f in.wav out.wav rate=96000 yaw=60'
```

The input is a 44-byte-header float32 stereo WAV. The options are `rate=`, `yaw=<deg>`, `sweep`,
`ht=0|1`, `level=`, `in714` and `src=<ch>`.
