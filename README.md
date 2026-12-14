<p align="center">
  <img src="docs/assets/banner.jpg" alt="项目横幅" width="100%">
</p>

<p align="center">
  <img src="docs/assets/icon.png" width="88" height="88" alt="应用图标">
</p>

<h1 align="center">通话记录生成</h1>

<p align="center">
  Android 通话记录批量生成工具，使用 Kotlin 与 Jetpack Compose 开发。
</p>

<p align="center">
  <a href="https://github.com/UselessWater/CallLogGeneration/actions/workflows/ci.yml"><img src="https://github.com/UselessWater/CallLogGeneration/actions/workflows/ci.yml/badge.svg" alt="Android CI"></a>
  <a href="https://github.com/UselessWater/CallLogGeneration/releases"><img src="https://img.shields.io/github/v/release/UselessWater/CallLogGeneration" alt="Release"></a>
  <a href="LICENSE"><img src="https://img.shields.io/github/license/UselessWater/CallLogGeneration" alt="License"></a>
</p>

## 简介

本应用用于在 Android 设备上批量写入通话记录，适用于自有设备上的功能测试、演示和数据迁移。应用通过系统 `ContentProvider` 写入 `CallLog`，不修改系统数据库结构；针对不同厂商的字段差异提供运行时检测和降级处理。

本项目仅供合法测试场景使用。请勿用于伪造记录、骚扰、欺诈或其他违法用途。

## 功能

- 批量生成：每行输入一个号码，一次生成多条通话记录。
- 时间设置：按输入顺序从起始时间生成记录。通话间隔从上一通结束算起，可设为固定秒数或随机范围（0～86400 秒），默认随机 40～120 秒。未接来电计响铃时长；零秒记录按原时长写入，排期时至少留出一秒。
- 避开已有通话：按系统可读取的开始时间与时长检查所有卡槽。整段通话放不下时，顺延到第一个足够长的空档。比如已有 12:00–12:30 的通话，计划在 12:05 开始的记录最早从 12:30 开始。
- 写入前预览：确认时再次检查，若排期有变化，保留已抽取的时长和间隔，展示新时间并等待再次确认。读取失败时停止生成。检查只覆盖系统已保存且可读取的记录，不含尚未入库的通话。
- 多 SIM 卡：默认「不指定」，不附带电话账户。选择 SIM 1 或 SIM 2 后，预览和确认时都会核对卡槽及对应账户。查询失败时可取消或选择「不指定 SIM 卡」重新预览，不自动改选其他卡。
- 账户反查受限时，先核对系统默认拨号卡。仍需手动确认时，点「按已有通话选卡」，选择一通在系统电话里明确标有目标卡的已接通电话。写入并复核成功后，手记会在本机分别记住两张卡的账户。预览可重新选卡。
- 小米卡标：探测系统提供的卡槽相关列，优先沿用已确认参考通话的字段，不用卡槽序号代替账户 ID。指定电话账户后逐条读回新记录，若复核失败则暂停并提示实际写入数量。系统电话是否展示卡标还取决于其显示规则。
- 通话类型：呼出、已接、未接、拒接、呼出未接通。所有设备的「呼出未接通」均写为 0 秒呼出记录。
- 账户适配：Android 8 起匹配系统电话账户，保留账户 ID 原文和组件名。Android 5.1–7.1 仅在已识别所选卡、且通话记录表支持对应卡槽字段时使用旧版标记。
- 结果反馈：输入错误在生成按钮上方显示。生成失败时提供可复制的错误码、失败步骤、权限与卡槽查询结果、已确认写入条数及设备版本。报告排除电话号码、账户标识和原始 SQL。

## 下载

- [GitHub Releases](https://github.com/UselessWater/CallLogGeneration/releases)：由 GitHub Actions 自动构建并发布签名 APK。
- [Gitee Releases](https://gitee.com/uselesswater/CallLogGeneration/releases)：配置 `GITEE_TOKEN` 后，同一工作流会把 APK 自动同步到 Gitee。

> 上游 v3.0.2 的签名变更仅适用于上游发布包。本地「手记」3.0.3-debug 沿用 3.0.2-debug 的调试签名，可直接覆盖安装。

## 兼容性

| 项目 | 说明 |
| --- | --- |
| 最低版本 | Android 5.1（API 22） |
| 目标版本 | Android 14（API 34） |
| 编译版本 | Android 16（API 36） |
| 已测试设备 | vivo、小米、OPPO、荣耀、华为、三星及 Google SDK 模拟器 |

| 厂商 | 支持情况 | 备注 |
| --- | --- | --- |
| vivo | 基础功能、SIM 标识、呼出未接通 | 自动适配 SIM 标识字段 |
| 小米 | 基础功能 | 兼容性较好 |
| OPPO、华为、荣耀 | 基础功能 | 部分机型无法写入响铃时长，显示为 0 |
| 三星 | 基础功能 | 响铃时长字段不可用 |
| 其他设备 | 标准字段降级 | 以实际设备为准 |

## 构建

### 环境

- JDK 17
- Android SDK Platform 36
- Android SDK Build Tools 35.0.0
- Gradle 8.13（随 Wrapper 提供）

### 本地构建

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

Debug APK 位于 `app/build/outputs/apk/debug/`。

### 自动构建

仓库使用 GitHub Actions 完成构建和发布：

| 工作流 | 触发条件 | 产物 |
| --- | --- | --- |
| Android CI | 推送到任意分支、Pull Request | Debug APK、单元测试结果、Lint 报告 |
| Release | 推送 `vX.Y.Z` tag | 签名 Release APK、GitHub Release、Gitee Release（配置 `GITEE_TOKEN` 后） |

Release 工作流需要以下仓库 Secrets。请使用与当前安装包相同的密钥库（v3.0.2 起使用新密钥），否则已安装用户无法覆盖升级：

| Secret | 说明 |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | 密钥库文件的 Base64 内容 |
| `ANDROID_KEYSTORE_PASSWORD` | 密钥库密码 |
| `ANDROID_KEY_ALIAS` | 密钥别名 |
| `ANDROID_KEY_PASSWORD` | 密钥密码 |
| `GITEE_TOKEN` | Gitee 私人令牌，勾选 `projects` 权限；未配置时跳过 Gitee 发布 |

配置 `GITEE_TOKEN` 后，发布 tag 会同时更新 GitHub Release 和 Gitee Release。Gitee 私人令牌在「设置 > 私人令牌」中生成。

生成密钥库 Base64（PowerShell）：

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("release.jks"))
```

发布新版本时推送 tag 即可，版本号会自动写入 APK：

```bash
git tag v3.0.2
git push origin v3.0.2
```

如果创建 Release 时提示权限不足，请在仓库 `Settings > Actions > General > Workflow permissions` 中允许工作流读写仓库内容。

### 本地签名

复制 `keystore.properties.example` 为 `keystore.properties`，填写密钥库路径、密码和别名。该文件已被 `.gitignore` 忽略，不会提交到仓库。

## 项目结构

```text
app/src/main/java/com/uselesswater/multicallloggeneration/
├── MainActivity.kt          页面状态、权限和生成流程
├── JournalScreen.kt         手记首页、号码输入与通话设置
├── JournalDialogs.kt        时长设置与生成确认面板
├── SimLookup.kt             卡槽查询、已启用卡列表与订阅映射
├── SimAccount.kt            匹配电话账户及写入账户字段
├── ReferenceCall.kt         筛选已接通的参考通话并排除账户歧义
├── SimBindingStore.kt       本机选卡记忆与失效检查
├── MiuiMarkers.kt           核对小米通话记录中的扩展卡标
├── SimWriteCheck.kt         按写入返回的记录 ID 复核电话账户及卡标
├── SimMarker.kt             旧版 Android 卡槽标记
├── GenerationError.kt       错误码、诊断报告与异常脱敏
├── CallLogGenerator.kt      通话记录写入逻辑
├── RuntimeFieldDetector.kt  运行时字段检测
└── DeviceFieldConfig.kt     厂商字段配置
```

## 技术栈

| 组件 | 版本 |
| --- | --- |
| Kotlin | 2.1.0 |
| Jetpack Compose BOM | 2025.01.00 |
| Android Gradle Plugin | 8.12.1 |
| Gradle | 8.13 |
| ThreeTenABP | 1.4.9 |

## 权限

| 权限 | 用途 |
| --- | --- |
| `READ_CALL_LOG`、`WRITE_CALL_LOG` | 读取和写入通话记录 |
| `READ_PHONE_STATE` | 只在指定 SIM 1 或 SIM 2 时查询卡槽和电话账户，无需读取本机号码 |

若提示权限受限，可点「去设置」检查对应权限。若系统没有返回可用的卡或唯一匹配的电话账户，可以点「不指定 SIM 卡」，保留本次号码、时长和间隔，重新检查时间并预览。只有点击「确认写入」才会添加记录。

## 已知限制

- 部分厂商 ROM 隐藏了响铃时长字段，写入后可能显示为 0。
- 通话记录字段随系统版本和 ROM 变化，运行时检测只能覆盖常见字段。
- 应用需要通话记录读写权限，权限被拒绝时无法生成记录。
- 不同 ROM 对 `CallLog` 写入的限制不同，少数设备可能无法写入。

## 相关链接

- [GitHub 仓库](https://github.com/UselessWater/CallLogGeneration)
- [Gitee 镜像](https://gitee.com/uselesswater/CallLogGeneration)
- [更新记录](UPDATE_NOTES.md)

## 许可证

[MIT License](LICENSE)

## 免责声明

本工具仅用于在本人拥有或已获授权的设备上进行测试、演示和数据迁移。请勿用于伪造通话记录、骚扰、欺诈或其他违法用途。使用本工具产生的一切后果由使用者自行承担。
