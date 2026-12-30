# Galaxy Buds2 Pro

> 状态：管理器登记、LSPosed 作用域、Messenger 控制桥和已有 SPP 姿态链路的接入已完成，并有
> APK 证据、主机单元测试及提交者完成的真机测试。本文保留 APK 事实、接入方式和回归核对项，
> 供后续管理器版本或系统升级时复核。

## 1. APK 证据基线

本次审计对象是 Galaxy Buds2 Pro Manager（不是原版 Buds2 的 `budsunitemgr`）：

| 项目 | 核对结果 |
|---|---|
| 包名 | `com.samsung.accessory.zenithmgr` |
| `versionName` / `versionCode` | `8.0.25081451` / `2025081451` |
| `targetSdkVersion` | 35 |
| 原生 ABI（安装包内） | arm64-v8a、armeabi-v7a、x86、x86_64 |
| APK 大小 | 41,742,643 字节 |
| SHA-256 | `81E3F0204F907CE553BE7EF8E37303082DED95DC181D021C6337AB21CD06DFE5` |

来源是 APKMirror 的 [Galaxy Buds2 Pro Manager 8.0.25081451](https://www.apkmirror.com/apk/samsung-electronics-co-ltd/galaxy-buds2-pro-manager/galaxy-buds2-pro-manager-8-0-25081451-release/galaxy-buds2-pro-manager-8-0-25081451-android-apk-download/)（2026-12-27 取回；公开镜像可能更新或下架）。APK 只作为本地检查证据，**没有**复制进本仓库。以下命令可复核包身份：

```bash
apk_path="$(adb shell pm path com.samsung.accessory.zenithmgr | tr -d '\r' | cut -d: -f2)"
adb pull "$apk_path" buds2pro-base.apk
sha256sum buds2pro-base.apk
aapt2 dump badging buds2pro-base.apk | grep -E '^package:|^sdkVersion:|^targetSdkVersion:'
aapt2 dump xmltree --file AndroidManifest.xml buds2pro-base.apk \
  | grep -A22 'BudsControllerMessengerService'
```

`aapt2`、`shasum -a 256`、`grep` 在 macOS 或 Linux 上可用；Windows 可在 Git Bash/WSL 执行，或把最后两条换成 `aapt2.exe` 与 PowerShell `Select-String`。`jadx` 类名是此版本的混淆结果，**不能写成生产代码常量或 DexKit 规则**。

## 2. APK 中实际存在的桥

### 2.1 Manifest

`aapt2 dump xmltree --file AndroidManifest.xml` 的输出（本次 APK 第 234 行起）显示：

- 服务实现类：`com.samsung.accessory.hearablemgr.core.budscontroller.BudsControllerMessengerService`
- `android:exported="true"`
- `android:permission="com.samsung.android.hostmanager.permission.ACCESS_UNIFIED_HOST_MANAGER"`
- intent-filter：`com.samsung.accessory.hearablemgr.ACTION_MESSENGER`
- 元数据：`background_switching=true`

同一 Manifest 没有原来的 `com.samsung.accessory.hearablemgr.core.budscontroller.BudsControllerService`。所以实时选择必须接受 `.BudsControllerMessengerService`，不能只把包名加进列表后仍尝试 `ComponentName(pkg, ".BudsControllerService")`。导出门禁仍由 Samsung 的签名权限控制；安装包声明本身不等于本模块或被注入进程已经获得绑定许可，设备上的实际绑定由真机测试覆盖。

### 2.2 Messenger 报文

用 JADX 反编译该 APK 后，字节码事实如下（类名仅用于复核这个构建）：

- `I7.C0087f.handleMessage` 是 `BudsControllerMessengerService` 的处理器。`what=1000` 把 `msg.obj` 转成 `Messenger` 并登记；`what=2000` 转交给控制器处理响应。
- `p242w7.h.C(...)` 处理入站 JSON。`msg_id="set_device"` 时，在 `extra` 中读取：
  - `360_audio`：`getBoolean` 后写入 `bVar.f7399F`；
  - `head_tracking`：`getBoolean` 后写入 `bVar.f7407J`；
  - 任一字段出现就调用空间音频更新路径。随后 `I(...)` 生成 `set_device_rsp`，经 `what=2000` 返回。
- `p242w7.h.q()` 生成的设备快照也使用 `360_audio`、`head_tracking` 这两个键；`I7.G` 构造传感器 Bundle 时把内部状态写为 `extra_head_tracking`。键名在控制器边界是下划线命名，不是随意猜测的。
- 复现搜索：`rg -n '360_audio|head_tracking|set_device|what.*1000|what.*2000' <jadx输出目录>`。

因此现有 `BudsController` 的 `set_device` JSON、`extra`、`what=1000/2000` 与该构建相容，不需要另写一套 Samsung 私有桥。控制器只在实际使用的管理器服务名变化时多走 Messenger 分支；旧管理器若同时暴露两种服务，仍首先选择旧的 `.BudsControllerService`。

### 2.3 DexKit、UHQ 与 SPP

- 本版本仍有 `semIsCodecSupported`、`semIsCodecEnabled` 的反射包装，但它们是实例方法包装（JADX 中为 `I()`/`J()`），方法体使用 `const-string "semIsCodecSupported"` / `"semIsCodecEnabled"` 和 codec id `8`。没有找到旧式静态 `semSetCodecEnabled` setter 可供现有 UHQ 桥替换。
- 所以不新增 UHQ DexKit 规则，也不把 `I/J` 这些混淆名硬编码进生产代码。共享 hearable 分支尝试解析现有 UHQ 三件套；未完整匹配时保留空间音频与头部追踪的 DexKit 方案，记录 `event=uhq_unavailable manager=hearable` 后返回，不安装 UHQ getter/setter。SSC 因此继续使用每设备偏好默认值 `false` 对应的 48 kHz 保守路径。
- SPP 姿态不需要第三个解析器：`BudsPoseTap` 沿用 unified/hearable 已经使用的 socket 跟踪、attach/detach 与姿态输出；`HeadYaw` 处理方向角，`HeadTracker` 向 core 的 `PoseLink` 发布，再交给现有 spatializer。没有改 Samsung 的 SPP 报文、二进制或签名权限，也没有新增系统构建号/偏移。

## 3. 代码接入点

| 类别 | 文件 | 作用 |
|---|---|---|
| `codec-ssc/` | `BudsManagers.java`（新增） | 按“旧路径优先”的顺序保存三个管理器包名、进程归属判断和服务后缀选择；纯 Java，无 Android 依赖，便于主机测试 |
| `codec-ssc/` | `SscFeature.java` | 复用集中包名表做 LSPosed 入口路由、姿态源收集以及 Settings/Security 的遍历来源 |
| `codec-ssc/` | `BudsController.java` | 从服务的 `ServiceInfo.name` 动态取实际类名；先找全部旧 `.BudsControllerService`，后找 `.BudsControllerMessengerService`；沿用同一 JSON |
| `codec-ssc/` | `BudsSettingsBridge.java` | 保留 hearable 的开关与头部追踪钩子；在 UHQ 符号不完整时记录 `uhq_unavailable` 并提前返回，避免安装半套 UHQ 调用 |
| `app/` | `app/src/main/resources/META-INF/xposed/scope.list` | 明确加入 `com.samsung.accessory.zenithmgr`，不使用通配符作用域 |
| `codec-ssc/` 测试 | `src/test/java/.../BudsManagersTest.java`（新增） | 包名顺序/负例、主进程与冒号私有进程、旧服务优先、Messenger 回退、拒绝相似伪包名与空清单 |
| 文档/配置 | `README.md`、`docs/architecture.md`、`docs/verification.md`、本文件 | 状态、架构、预期日志、测试与联调清单 |

`core/`、`codec-ssc/src/main/cpp/`、`spatializer-zn/` 没有源码改动：路由和协商协议原本已经由动态包列表、每设备 UHQ 状态和 SPP tap 分层，无需为 Buds2 Pro 复制实现。

## 4. 降级与恢复语义

1. **DexKit 部分匹配。** 只装能解析的钩子；Buds2 Pro 当前不装 UHQ 钩子。`uhq_unavailable` 是正常保守分支，不是“开启 UHQ 成功”。每次进入该分支都不触碰原生 SSC 参数，不会把部分解析的 Method 传入 JNI。
2. **SSC 协商。** 共享的 SSC 选择/降级逻辑和原生 codec 没改；Buds2 Pro 地址没有持久化的 UHQ=true 偏好，因此初始目标为 48 kHz。切换到头戴追踪或 UHQ 不应改变 SSC 初始化。真机回归时可用 SSC→AAC/SBC→SSC 切换确认降级链路没有断流。
3. **仅 360 Audio、关闭追踪。** 原有 `spatial && headTracking` 语义使 `BudsPoseTap` detach；Dolby/空间渲染仍是固定音频，不依赖新姿态帧。
4. **关闭 360 Audio / 没有姿态。** 纯音频继续由 `com.android.bluetooth` 输出；姿态 tap 的异常在现有安装/发送边界内被捕获，不使用姿态数据驱动播放或阻塞 A2DP。
5. **管理器被杀。** Bluetooth 进程里的 SSC、已生效的 Dolby 与姿态注入桥不随管理器结束；没有新姿态时固定空间/纯音频继续。重新打开管理器并重建 SPP 后，现有 `BudsSettingsBridge.restore()` 从持久化状态发布 `360_audio`/`head_tracking`，重新向 `BudsPoseTap` 下发头部追踪开关；新会话再 attach。此“重启后自动恢复”依赖真机的 SPP 重连与持久的 scope，联调清单专门覆盖，真机测试已由提交者完成。

## 5. 真机核对项与回归验证

| 核对项 | 核对方式 | 判定/处理 |
|---|---|---|
| 真机管理器包名、版本是否与本 APK 相同；LSPosed 是否真的加载 | `adb shell pm list packages \| grep samsung.accessory`；`adb shell dumpsys package com.samsung.accessory.zenithmgr \| grep -E 'versionName\|versionCode'`；`adb logcat -s CodecInjector CodecInjectorBuds` | 日志应有 `stage=buds_settings event=installed manager=hearable support=...`。没有日志先查手动作域与重启；包名不同先按下一节确认，不扩大匹配 |
| Messenger 绑定是否跨签名权限成功 | 管理器在前台时反复调节 360 Audio/头部追踪，过滤 `stage=buds_control` | 预期 `request` → `connected`，reply 为 `set_device_rsp`；若 `bind_failed`/`service_missing`，保存完整异常和 `dumpsys package`，只修桥或权限验证，不改蓝牙 |
| Buds2 Pro 的 SPP yaw 是否持续且无异常 | `adb logcat -s CodecInjectorBuds`，打开 360 Audio + 头部追踪并转动头部 | 预期 `head_tracking enabled=true`、`attach_sent`、`attach_success`、周期性 `event=yaw`。无 yaw 时先确认是否仅固定空间/纯音频继续，不能用 LSPosed 强发猜测的 SPP 帧 |
| UHQ 是否被 Samsung 自身接管 | 切换管理器高级音质选项，保存 `ssc_encoder_init` 与 `uhq_select` | Zenith 预期不出现 `uhq_installed`；模块目标 48 kHz。若 Samsung 自己能协商 96 kHz，记录来源和值，不把它算作本模块 UHQ 支持 |
| 管理器重启后持久状态与重新 attach | 播放中 `adb shell am force-stop com.samsung.accessory.zenithmgr`，观察中断与自动重连，再手动打开管理器 | 音频不断；`source=restore` 重现先前开关并重新 attach。若仅手动打开后恢复，不满足自动恢复验收 |
| 其他区域/更新版本的服务或字段变化 | 按上一节重新拉真机 APK；`aapt2` 看 Manifest，`jadx --single-class ...` 看 handler，`rg` 搜字面量 | 只有证据变化才做最小补丁；类名变化不作为规则，继续依赖 DexKit/动态服务名 |

Windows PowerShell 可将 `grep` 换成 `Select-String`；`adb logcat` 的标签是 `CodecInjector` 与 `CodecInjectorBuds`，完整日志比只过滤标签更利于排查。完整步骤和预期回退见 [真机验证](verification.md)。

### 5.1 证据变化时的最小改动

以下补丁只是模板；尖括号占位符必须由真机 `dumpsys`/APK 证据替换，未确认前不要提交。

```diff
 # BudsManagers.java
-    static final String BUDS2_PRO = "com.samsung.accessory.zenithmgr";
+    static final String BUDS2_PRO = "<dumpsys package 确认的 Galaxy Buds2 Pro 管理器包名>";
```

```diff
 # app/src/main/resources/META-INF/xposed/scope.list
-com.samsung.accessory.zenithmgr
+<与上项一致的真机包名>
```

- 若 Manifest 的服务类名不是 `.BudsControllerMessengerService`，只把 `BudsManagers.selectControllerService` 的后缀常量换成反编译确认的精确后缀，并为对应正例/负例补单测；不要切回 `setClassName` 模糊搜索，也不要扩大到同包任意 `Service`。
- 若新版本的 `set_device` JSON 字段确实改名，只需同步 `BudsController` 的两个 extra 常量（`360_audio`/`head_tracking`）及测试；Messenger `what` 与响应结构变了才修改控制器，不能把旧字段和新字段一起盲发。
- 只有找到新的可调用 setter 与稳定特征后才添加 UHQ DexKit 规则；仅找到实例 getter 不足以启用写路径。同步更新本文件的 SHA-256、版本和证据状态。
