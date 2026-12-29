# MuseDive for Android

[English](README.md) · [日本語](README.ja.md)

与 Muse 对话，让它操作你的 Android 手机。MuseDive 将手机作为一个智能设备（Gadget，名称为 “MuseDive Android”）注册到你自己的 Muse 中，并通过 Android 无障碍服务执行 Muse 的 `phone.*` 指令：读取屏幕文字、点击、滑动、输入文字（包括日语和表情符号）以及打开应用。

**[在 GitHub Releases 下载 MuseDive for Android](https://github.com/notef-neighbor/musedive-android/releases)** · [设计](docs/DESIGN.md) · [工具](docs/API-REFERENCE.md)

这是一个独立的社区项目，需要你拥有自己的 Muse，无需 ESP32 开发板。我们已验证的同一部手机配对方式需要使用 Mac 和 USB 进行一次设置。下文也介绍了社区用户关于不使用 Mac 进行配对的报告。参见[与 Muse 配对](#与-muse-配对)。本应用仍在开发中，请在让 Muse 执行敏感操作前确认当前屏幕。

**隐私。** 在收到相关请求时，屏幕内容、截图和语音输入可能会发送到 Meta 服务器上属于你的 Muse。最近一次上传的屏幕图片会保留在 Muse 中，直到被新图片替换。请在「详情」中排除涉及敏感信息的应用。若要停止控制，请通过通知暂停，或在 Android 无障碍设置中关闭 MuseDive。请妥善保管配对文件及 SDK 令牌。

## 从源码构建

如需动态虚拟形象，请安装 Android NDK 27.2.12479018，并参阅 [avatar 模块](avatar/README.md)。调试版 APK 与正式发布版 APK 的签名密钥不同，在两者之间切换需要重新安装和配对。

环境要求：JDK 17 或更高版本（设置 `JAVA_HOME`，或确保 `java` 位于 `PATH` 中），以及包含 android-36 平台的 Android SDK（在 `local.properties` 中设置 `sdk.dir=…`，或设置 `ANDROID_HOME`）。

```sh
./gradlew test assembleDebug
```

APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。Gradle Wrapper 会下载指定版本的 Gradle；依赖项版本固定在 `gradle/libs.versions.toml` 中。

## 安装

如需签名发布版，请从 Releases 下载 APK，将其 SHA-256 哈希值与发布页提供的校验值进行比对，然后在手机上打开 APK。以下调试版安装说明面向开发者。

需要 Android 8.0（API 26）或更高版本。向 Muse 提供截图需要 Android 11，不依赖键盘的文字输入方式需要 Android 13。

- 使用 USB 数据线连接手机并开启开发者选项：`adb install -r app/build/outputs/apk/debug/app-debug.apk`。
- 或将 APK 复制到手机并打开（如系统提示，请允许文件管理器「安装未知应用」）。

在 Android 13 及更高版本中，从 Google Play 以外渠道安装的应用需要先获得许可，才能启用无障碍服务：设置 › 应用 › MuseDive › ⋮ › **允许受限设置**。应用的设置引导也会在对应步骤提示你。

## 设置（在应用内）

1. **欢迎**。
2. **MuseDive 读取什么，以及为什么读取**：阅读说明并点击 **同意**（在此之前不会启用任何功能）。
3. **无障碍**：在设置 › 无障碍中启用 MuseDive。
4. **麦克风**。
5. **通知**：授予麦克风和通知权限。
6. **保持后台运行**：为 MuseDive 选择「不优化」或「不受限制」。
7. **与 Muse 配对**（参见下一节）。
8. **你的 Muse 虚拟形象**。点击 Muse 开始对话，长按可隐藏且不会断开连接。拖动到屏幕任意一侧，只保留面部显示。点击面部即可恢复。通过 **MUSE** 快捷设置磁贴和首页开关，可以显示或隐藏 Muse，而无需启动麦克风。也可以通过通知、可选的无障碍快捷方式或数字助理开始对话。
9. **开始**：启动并保持连接，通知会显示连接状态，并提供 **对话**、**暂停** 和 **退出** 按钮（Muse 执行任务时还会显示 **停止**）。

点击对话按钮并说话，Muse 就会在手机上执行操作；你当前所在的屏幕会保持原样。Muse 完成操作后，会显示带有最后一条回复的「Muse」，或显示「完成 ✓」。**详情**会显示各项设置状态、配对情况、最近执行的指令（名称、结果及耗时，不包含屏幕文字），以及禁止 MuseDive 读取或操作的应用列表。

此安装实例中的新语音请求会共用一个专属的 Muse 独立聊天。重启应用或重新连接会保留同一聊天。清除应用数据或重新安装则会开始一个新的聊天。已有的主聊天消息仍会保留在原处。

**PayPay** — MuseDive 检测到 PayPay 窗口时，会关闭自己的无障碍服务并停止连接。如果 PayPay 仍显示限制，请重新打开它。支付完成后，点击通知，或前往设置 → 无障碍 → MuseDive，重新启用服务。

## 与 Muse 配对

### Muse Pair 二维码（0.1.2 及以上版本）

1. 在 MuseDive 中选择 **Mac** 或 **Windows**。在电脑上下载适用于 [Mac](https://museearth.ai/download/muse-pair)（`Muse-Pair-macOS.dmg`）或 [Windows](https://museearth.ai/download/muse-pair-windows)（`Muse-Pair-Windows.zip`）的 Muse Pair，打开蓝牙，启动 Muse Pair 并选择 **MuseDive**。
2. 在 Muse Pair 中输入你的 [SDK 令牌](https://gadgets.muse.ai/settings/sdk-tokens)（`mgst_…`，Muse Pair 中也会显示获取令牌的链接）。在 Muse → 设置 → 设备中添加 Muse Pair 所显示的设备，以显示手机配对二维码。
3. 在 MuseDive 中通过 Google Play 服务扫描私密二维码。切勿分享或截取该二维码。Android 真机验证尚待完成。

使用下列方式时，请选择 **USB、蓝牙或配对文件**。

**Muse 运行在同一部手机上。** 首次设置时，使用 USB 将手机连接到可信的 Mac。按照 [Mac 中继说明](mac-relay/README.md)，通过这部手机上的 Muse 完成注册，无需传输配对文件。

### 没有 Mac？向 Muse 咨询适合你的设置方案（进阶）

有一位用户报告称，在向 Muse 授予 SSH 和 Android Debug Bridge（ADB）访问权限后，无需 Mac 即可完成配对。我们尚未复现这一过程，其主机设备、连接方式及使用的命令均未知。这并非应用内置的配对模式，也不是经过确认的纯手机端设置方案。

请先在**不授予访问权限**的情况下询问 Muse：

> 你能帮我在没有 Mac 的情况下为 Android 上的 MuseDive 配对吗？请先解释需要哪些设备和权限、每条命令的作用，以及如何撤销访问权限。修改前请等待我的批准。

SSH 和 ADB 可能赋予对电脑和手机的广泛控制权限。请仅使用你自己控制的设备，审查每个步骤，避免将调试服务暴露在公共互联网，并且切勿将私钥、SDK 令牌或配对文件粘贴到聊天中。在 MuseDive 中确认所连接的 Muse。即使设置失败，也请撤销临时 SSH 访问权限、移除 ADB 授权，并关闭此前启用的调试功能。

### 配对文件

配对脚本位于 MuseDive for iPhone 仓库：
[github.com/notef-neighbor/musedive-iphone](https://github.com/notef-neighbor/musedive-iphone)。需要一台支持蓝牙并安装了 `swiftc` 的 Mac（可通过 Xcode 或 Xcode Command Line Tools 安装：`xcode-select --install`）。克隆该仓库后执行：

```sh
git clone https://github.com/notef-neighbor/musedive-iphone.git && cd musedive-iphone
bash Scripts/muse-pair.sh --token-file /path/to/sdk-token --out ~/muse-pairing-android.json
```

当脚本提示时，在 Muse 应用中添加智能设备，然后将文件复制到手机（例如执行
`adb push ~/muse-pairing-android.json /sdcard/Download/`），并在 **与 Muse 配对 › 选择配对文件** 中选择该文件。

MuseDive 会通过 Muse 验证文件，利用 Android Keystore 对其进行加密保存，并提供删除副本的选项。请为这部手机使用新生成的文件：重复使用 iPhone 的配对文件，会导致两部手机不断将对方挤下 Muse 连接。切勿提交或分享该文件，其中包含 Muse 令牌。

**蓝牙（已实现，未经测试）。** 当 Muse 应用运行在另一部手机或平板电脑上时：粘贴你的 Muse SDK 令牌，点击 **开始蓝牙配对**，然后在另一台设备上的 Muse 应用中添加智能设备。

## 测试

```sh
./gradlew test                       # 在 JVM 上测试协议、指令、计划及提示
ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest   # 在模拟器上运行（android-35 镜像）
```

仪器化测试会自行启用无障碍服务，并操作仅在调试版中提供的测试界面：读取文字及边界、密码输入框、点击、输入日语和表情符号、回车、滑动、按键、截图、计划执行、打开应用及返回主屏幕。请在模拟器而非自己的手机上运行这些测试（测试会更改无障碍设置）。

## 项目结构

参见 [docs/STRUCTURE.md](docs/STRUCTURE.md)。

## 开源许可证

Apache License 2.0（[LICENSE](LICENSE)）。部分代码译自 Meta 的 Muse Gadget SDK；请参见 [NOTICE](NOTICE) 和 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
