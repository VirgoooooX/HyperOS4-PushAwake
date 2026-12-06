# PushAwake for HyperOS 4

面向 HyperOS 4 / Android 17 的 FCM 即时投递与连接保护 LSPosed 模块。

PushAwake 通过独立的连接保护、应用唤醒、GMS 本地即时投递和可选的 MCS 云端即时投递，减少锁屏待机下的通知延迟，同时保留系统 Doze 与正常冻结机制。

当前版本：**1.0.0**（Build 1）。已在本机 ROM 与 GMS 样本上完成核心机制及动态适配验证；新包身份的最终挂载回归须在切换 LSPosed 模块后完成。长期能耗及真实未来 GMS 更新仍需观察。

## 核心功能

| 功能 | 说明 |
| --- | --- |
| GMS 连接保护 | 减少 HyperOS 对 GMS 网络和后台运行的限制 |
| 应用级 FCM Wake | 为指定应用放行 FCM 投递所需的唤醒 |
| 应用级 GMS 即时投递 | 对授权 Normal 消息绕过本地延迟队列 |
| MCS 云端即时投递 | 独立设备级开关，默认关闭，启用后持续有效 |
| DexKit 自动适配 | Queue 与 MCS 独立验证，身份或结构未知时安全回退 |
| Night Freeze | 支持跟随系统、自定义时段及禁用夜间额外冻结 |

即时投递名单必须是 Wake 名单的子集。不修改消息正文、优先级或 TTL，不永久关闭 Android Doze，不强制启动用户已 force-stop 的应用，不绕过勿扰。MCS 是设备级功能，可能增加流量与待机功耗，不能保证外部网络始终可用。

## 安装与使用

1. 使用兼容 LibXposed API 102 的 LSPosed 环境安装模块。
2. 禁用其他重叠的 FCM 修复模块。若从旧实验包 com.local.hyperfcm 迁移，先禁用旧模块。
3. 启用 PushAwake（io.github.virgooooox.pushawake），确认作用域包含系统框架、com.miui.powerkeeper、com.google.android.gms。
4. 正常重启手机，打开管理界面，重新配置应用名单、Night Freeze 及 MCS 开关。
5. 使用运行状态检测确认挂载；先测试实际通知，再决定长期设置。

不承诺所有 ROM、GMS 版本或网络环境均可即时投递。未知结构保留原生行为；出现异常可关闭对应功能或停用模块并正常重启。

## 推荐搭配：AutoVPN

推荐与 [HyperOS4-AutoVPN](https://github.com/VirgoooooX/HyperOS4-AutoVPN) 配合使用，实现更接近无感的 FCM 长连接维护与即时通知体验。

- **AutoVPN**：根据 WiFi 连接状态自动静默启停 FlClash，在配置的家庭 WiFi 下关闭 VPN，离开后自动开启 VPN，减少手动切换操作。
- **PushAwake**：减少 HyperOS 对 GMS 网络连接、后台唤醒及 FCM 消息投递的限制。

两者分别解决网络可达性和系统后台投递问题，适合在家庭 WiFi 与移动网络等环境间切换时搭配使用。前提是家庭网络及 FlClash 的节点、分流规则均能正常访问 FCM 服务。AutoVPN 为可选搭配，并非 PushAwake 的运行依赖；实际连接与通知时效仍取决于网络环境。

## 构建与验证

JDK 21 或兼容的较新 JDK，Android SDK 37.0 / Build Tools 37.0.0。使用 ANDROID_HOME 或 local.properties 指定 SDK。

    gradlew.bat :app:assembleRelease verifyLogic

Linux/macOS 使用 ./gradlew。APK 位于 app/build/outputs/apk/release/。未配置独立签名时只作为本地测试构建；正式发布须使用项目独立签名。实际 GMS APK 的结构验证见 verification/README.md。

## 目录

| 路径 | 用途 |
| --- | --- |
| app/ | Android 管理 App、LSPosed Hook、版本适配 |
| hiddenapi/ | 编译期隐藏 API 桩 |
| verification/ | JVM 逻辑及结构验证 |
| tools/ | 独立 FCM 测试、DEX 审计及发布工具 |
| docs/ | 当前架构与发布维护说明 |
| .github/ | CI 与受控发布流程 |

私有凭据、签名私钥、APK、设备日志及实验原始数据不进入 Git。

## 文档

- [系统架构](docs/ARCHITECTURE.md)
- [文档索引](docs/README.md)
- [开发说明](CONTRIBUTING.md)
- [验证入口](verification/README.md)
- [更新记录](CHANGELOG.md)

## 隐私与安全

- 正式模块不包含广告、统计或遥测业务逻辑，不主动上传通知正文、账号信息或设备标识。
- 应用名单与适配记录保存在本地；运行状态检查仅在用户主动触发时使用 Root 读取有限的模块状态。
- MCS 云端即时投递为可选功能，使用现有 GMS 连接向 Google 服务改变相关状态，默认关闭；不接入本项目自建服务器。
- 调试版本可能记录应用包名、优先级及处理阶段等诊断元数据。提交问题前请脱敏，勿公开完整系统日志、FCM Token、签名密钥或 Firebase 凭据。
- 安全漏洞请按 [SECURITY.md](SECURITY.md) 报告。

## License & Acknowledgements

[GPL-3.0](LICENSE)。本项目基于 [XakumX/FCM-Fix-for-HyperOS4](https://github.com/XakumX/FCM-Fix-for-HyperOS4)（v1.2.0，8950401）独立维护，保留原有版权与来源声明。

Thanks to [Howard20181/HyperOS_FCM_Live](https://github.com/Howard20181/HyperOS_FCM_Live) and [dingwen07/hyperos-fcm-fix](https://github.com/dingwen07/hyperos-fcm-fix) for their original contributions.

本地完整研究档案与测试数据统一存放在 local-research/，入口为 local-research/README.md；不随 Git 仓库分发。
