# CallSlate 开发指南

CallSlate 是一个单模块 Android 项目，界面使用 Kotlin 和 Jetpack Compose。修改排程或通话字段时，可以先在电脑上运行单元测试。要验证某款手机是否显示 SIM 卡标，还需要在对应系统的电话应用里查看记录。

## 第一次构建

1. 安装 Git 和 JDK 17。命令行的 `JAVA_HOME` 和 Android Studio 的 Gradle JDK 都选用 JDK 17。
2. 在 SDK Manager 安装 Android SDK Platform 36、Build-Tools 35.0.0 和 Platform-Tools。项目的 `minSdk` 是 22（Android 5.1），`targetSdk` 是 34。
3. 用有仓库访问权限的 GitHub 账号克隆代码：

```sh
git clone https://github.com/xinlym/callslate-android.git
cd callslate-android
```

在 Android Studio 中打开包含 `settings.gradle.kts` 的根目录并同步。如果只使用命令行，设置 `ANDROID_HOME` 指向 SDK，或在根目录的 `local.properties` 中设置 `sdk.dir`。首次构建需要联网下载 Gradle 和依赖，仓库自带 Gradle Wrapper，无须另装 Gradle。

在项目根目录运行以下命令。示例使用 Windows PowerShell，macOS 和 Linux 将 `.\gradlew.bat` 换成 `./gradlew`。

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
```

| 要查看的内容 | 构建后的相对路径 |
| --- | --- |
| 调试安装包 | `app/build/outputs/apk/debug/`，本次文件名见同目录 `output-metadata.json` |
| 单元测试结果 | `app/build/reports/tests/testDebugUnitTest/index.html` |
| Lint 报告 | `app/build/reports/lint-results-debug.html` |

## 从哪里开始改

主要源码位于 [应用包目录](../app/src/main/java/com/uselesswater/multicallloggeneration/)，对应的 [单元测试](../app/src/test/java/com/uselesswater/multicallloggeneration/) 使用 JUnit 和 Robolectric。

| 改动目标 | 入口 |
| --- | --- |
| 首页、时间选择、确认与错误弹窗 | `JournalScreen.kt`、`JournalDatePicker.kt`、`JournalDialogs.kt` |
| 权限申请、预览和写入流程 | `MainActivity.kt` 的 `checkBatch` 和 `insertCalls` |
| 生成间隔、读取已有时间、处理冲突 | `CallInterval.kt`、`CallBatch.kt`、`CallSchedule.kt` |
| 通话类型、时长和系统字段 | `CallType.kt`、`CallTypeUIState.kt`、`CallLogGenerator.kt` |
| SIM 识别、参考通话和本地记忆 | `SimLookup.kt`、`SimAccount.kt`、`ReferenceCall.kt`、`SimBindingStore.kt` |
| 小米扩展字段、写入后核对和错误报告 | `MiuiMarkers.kt`、`SimWriteCheck.kt`、`GenerationError.kt` |

例如，修改冲突处理后，可以先单独跑排程测试：

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests "*CallScheduleTest"
```

`startMillis` 使用毫秒，时长和间隔使用秒。预览时已抽取每条记录的时长和间隔，确认时应复用同一批数据，从用户选定的起点重新计算。如果排程或账户发生变化，应再次展示预览。

## 在设备上验证

连接一台开启 USB 调试的测试设备，运行 `.\gradlew.bat :app:installDebug`。调试版和正式版可同时安装，但两者都访问系统通话记录。

1. 选「不指定」，输入两行测试号码，点「生成」后取消。检查系统电话，确认没有新增记录。
2. 选一个与已有通话重叠的时段，检查预览是否顺延。确认写入后，对照系统记录的时间、顺序和条数。
3. 指定 SIM 后，分别核对应用的复核结果和系统电话的卡标。`SIM_VERIFIED` 表示回读的账户字段匹配；`SIM_WRITE_CHECK` 表示记录已写入、卡标仍待核对。遇到后者先检查已写入条数，避免重复提交整批号码。

排查问题时记录设备型号、系统版本、错误码和失败步骤。分享日志前去掉号码、电话账户 ID 和完整的系统异常原文。

## 版本和签名

[应用构建配置](../app/build.gradle.kts) 定义默认版本。`-PversionName`、`-PversionCode` 优先于环境变量 `VERSION_NAME`、`VERSION_CODE`，未设置时使用项目默认值。调试版版本名会追加 `-debug`。

正式版应用 ID 为 `com.uselesswater.multicallloggeneration`，调试版追加 `.debug`。要覆盖安装旧版，请保留对应应用 ID 和签名证书，并递增 `versionCode`。换电脑后自动生成的调试密钥可能不同。正式版签名配置可参考 [keystore.properties.example](../keystore.properties.example)，密钥和本地配置请留在本机。
