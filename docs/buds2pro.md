# Galaxy Buds2 Pro

Galaxy Buds2 Pro uses its own manager app, `com.samsung.accessory.zenithmgr`. CodecInjector reuses its
360 audio and head tracking switches and its SPP session, as it does for the other Galaxy Buds
managers. UHQ is not managed for this model, so SSC runs at 48 kHz.

Status: implemented from the manager APK, covered by host unit tests, and tested on a physical device
by the contributor. Device logs are still to be added.

## Audited APK

| Item | Value |
|---|---|
| Package | `com.samsung.accessory.zenithmgr` |
| `versionName` / `versionCode` | `8.0.25081451` / `2025081451` |
| `targetSdkVersion` | 35 |
| Native ABIs | arm64-v8a, armeabi-v7a, x86, x86_64 |
| Size | 41,742,643 bytes |
| SHA-256 | `81E3F0204F907CE553BE7EF8E37303082DED95DC181D021C6337AB21CD06DFE5` |

Source: [Galaxy Buds2 Pro Manager 8.0.25081451](https://www.apkmirror.com/apk/samsung-electronics-co-ltd/galaxy-buds2-pro-manager/galaxy-buds2-pro-manager-8-0-25081451-release/galaxy-buds2-pro-manager-8-0-25081451-android-apk-download/)
on APKMirror, retrieved 2026-12-27. The APK is not part of this repository. To check the installed one:

```sh
apk_path="$(adb shell pm path com.samsung.accessory.zenithmgr | tr -d '\r' | head -n 1 | cut -d: -f2)"
adb pull "$apk_path" buds2pro-base.apk
shasum -a 256 buds2pro-base.apk
aapt2 dump badging buds2pro-base.apk | grep -E '^package:|^targetSdkVersion:'
aapt2 dump xmltree --file AndroidManifest.xml buds2pro-base.apk \
  | grep -A22 'BudsControllerMessengerService'
```

## Findings

Obfuscated names below identify code in this build only. They must not be used in hooks or DexKit rules.

### Controller service

- The manifest declares
  `com.samsung.accessory.hearablemgr.core.budscontroller.BudsControllerMessengerService`. It is
  exported, protected by `com.samsung.android.hostmanager.permission.ACCESS_UNIFIED_HOST_MANAGER`, with
  the intent filter action `com.samsung.accessory.hearablemgr.ACTION_MESSENGER`.
- The `BudsControllerService` of the other managers does not exist here, so `BudsController` falls back
  to `.BudsControllerMessengerService`. It binds the service from inside the manager.

### Messenger protocol

The protocol is the one `BudsController` already uses:

- The handler (`I7.C0087f`) registers a client Messenger on `what=1000` and takes JSON requests on
  `what=2000`.
- For `msg_id="set_device"`, `w7.h.C(...)` reads the booleans `360_audio` and `head_tracking` from
  `extra`. Either one updates the spatial audio state. The answer is `set_device_rsp`, on `what=2000`.
- The device state snapshot (`w7.h.q()`) uses the same two keys.

### UHQ

- `semIsCodecSupported` and `semIsCodecEnabled` are wrapped in instance methods (`I()` / `J()`, codec
  type 8), not in the static ones the hearable rules match. No `semSetCodecEnabled` setter was found.
- `BudsSettingsBridge` therefore installs no UHQ hook and logs
  `event=uhq_unavailable manager=hearable`. This is expected. The per-device UHQ preference stays off
  and SSC is negotiated at 48 kHz.

### Head tracking

`BudsPoseTap` needs no change: the SPP frames, attach / detach and the pose path are shared with the
other managers. The head axes in `BudsPoseTap` were measured on another model, so the direction of
turns and nods should be checked on Buds2 Pro.

## Code

| File | Role |
|---|---|
| `BudsManagers.java` | manager packages, process ownership, controller service selection |
| `BudsController.java` | binds the selected service and sends `set_device` |
| `BudsSettingsBridge.java` | 360 audio and head tracking switches; reports missing UHQ targets |
| `SscFeature.java` | routes the manager's process and package to the hooks |
| `scope.list` | adds `com.samsung.accessory.zenithmgr` to the LSPosed scope |
| `BudsManagersTest.java` | unit tests of the package, process and service rules |

## Fallback behavior

- **360 audio on, head tracking off:** the tap detaches and the spatial image stays fixed.
- **360 audio off, or no pose data:** playback continues without head tracking.
- **Manager killed:** SSC and the applied spatial setting keep working in the Bluetooth process; head
  tracking stops. Once the manager runs again and reconnects over SPP, the stored switches are restored
  and the tap attaches again.

## Device checks

The full procedure is in [Verification](verification.md). Filter the logs with
`adb logcat -s CodecInjector CodecInjectorBuds`.

| Check | Expected |
|---|---|
| Manager start | `stage=buds_settings event=installed manager=hearable`, then `event=uhq_unavailable` |
| Switches in the Security app's sound panel | `stage=buds_control event=request`, answered with `set_device_rsp` |
| Head tracking on | `event=attach_sent`, `event=attach_success`, then changing `event=yaw` lines |
| Head turned left / right, nodding | the sound image moves in the right direction |
| Codec | `ssc_encoder_init` with `b=48000`, no `uhq_installed` |
| Manager force-stopped and reopened | audio continues; `source=restore`, a new attach and yaw again |

## Newer manager versions

If a check fails after a manager update, inspect the new APK first and change only what it shows:

- **Other service name:** add its exact suffix to `BudsManagers.CONTROLLER_SERVICE_SUFFIXES`, with unit
  tests. Do not match arbitrary services of the package.
- **Renamed JSON fields:** update `BudsController`.
- **UHQ setter present:** add a DexKit rule based on stable strings and signatures. The getters alone are
  not enough.
- Update the version and SHA-256 above.
