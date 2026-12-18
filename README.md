# PushAwake for HyperOS 4

**专为小米 HyperOS 4 打造的 Google FCM 全链路推送修复与即时投递优化模块：首先解决系统限制导致的推送连接异常、消息无法正常接收和应用无法唤醒问题，再进一步减少锁屏、休眠期间的消息投递延迟。**

PushAwake 是一个面向 HyperOS 4 / Android 17 的 LSPosed 模块，适用于使用 Google FCM（Firebase Cloud Messaging）推送服务的应用，例如 ChatGPT、Gmail 等。

受国内 Google 服务网络访问限制影响，国内许多应用采用小米 Push、华为 Push、OPPO Push、vivo Push 等厂商推送通道；而许多海外应用采用 Google FCM。PushAwake 仅针对 FCM 推送链路，与应用是否从 Google Play 安装无关，不负责修复国内厂商推送或应用自建推送通道。

> **网络前提：本项目不提供任何代理、VPN、节点或网络加速服务。使用前请确保手机能够正常连接 Google FCM 推送服务（直连或自行配置代理）。PushAwake 优化系统侧的 FCM 连接保护、应用唤醒及消息投递，不能让原本无法访问 Google 的网络变得可用。**

[下载最新正式版 APK](https://github.com/VirgoooooX/HyperOS4-PushAwake/releases/latest)

## 你的手机是否遇到过这些问题？

- Google FCM 网络可达，但应用仍无法正常接收推送通知。
- 推送时有时无，GMS 推送连接不稳定。
- 亮屏时通知正常，锁屏一段时间后却收不到消息。
- 手机一解锁，之前积压的通知突然全部弹出来。
- 白天通知基本正常，夜间待机时通知延迟特别明显。
- 网络明明正常，Google 推送仍然无法及时到达。

如果这些问题与 HyperOS 的后台管理、GMS 连接受限、应用冻结或消息投递机制有关，PushAwake 就是为此设计的。

## PushAwake 如何解决问题？

推送链路：Google FCM 服务端 → GMS 长连接 → GMS 本地消息队列 → HyperOS 应用唤醒 → 目标应用处理并显示通知。

1. **恢复正常推送**：减少系统对 GMS 后台运行和长连接的限制，并为指定应用放行 FCM 唤醒，使消息能够正常接收和处理。
2. **优化即时推送**：减少设备锁屏、休眠期间的 GMS 本地消息积压，并可选优化 MCS 设备休眠状态上报，减少服务端延迟投递；同时支持夜间额外冻结管理。

两类功能相互配合，从连接、接收、投递到应用唤醒优化完整推送链路，而不只是处理解锁后集中收到通知的问题。

## 安装后能做什么？

| 功能 | 实际效果 |
| --- | --- |
| 保持 Google 推送连接 | 减少系统后台管理导致的 Google 推送长连接中断，改善 FCM 消息无法接收或接收不稳定的问题。 |
| 唤醒指定应用 | 自由选择需要正常接收通知的应用，减少 HyperOS 对 FCM 唤醒的限制，使已收到的消息能够交由目标应用处理。 |
| 减少普通优先级通知延迟 | 为指定应用减少 Google 服务在手机休眠期间积压的普通优先级消息，不必等到亮屏才处理已到达手机的消息。 |
| 可选的云端即时投递 | 减少 Google 服务端因设备休眠状态而暂缓发送消息的情况。此功能针对整个设备，默认关闭。 |
| 自定义夜间冻结 | 保留系统默认规则、调整夜间额外冻结时段，或关闭该额外冻结功能，减少夜间通知受影响的情况。 |
| 自动适配 Google 服务更新 | 在支持的结构范围内自动识别和验证新版 Google 服务；不兼容时回退至原生行为。 |
| 查看模块运行状态 | 在管理界面检查模块挂载及相关功能状态，方便排查通知问题。 |

**按需开启，而不是让所有应用一直在后台运行。** 连接保护、应用唤醒和即时投递分别管理，不需要永久关闭系统 Doze 省电机制，也不要求给所有应用设置无限制后台运行。

## 使用前需要知道

- 本模块仅针对 Google FCM 推送链路，并不能修复所有应用的通知问题。应用自身仍需具备通知权限及正常的消息处理能力。
- 手机必须能够正常访问 Google FCM 服务；如当前网络无法访问，请自行解决网络连接问题。本模块不提供代理服务。
- 不绕过用户主动强行停止应用的操作，不绕过勿扰模式，不保证所有通知都能零延迟到达。
- 设备级云端即时投递可能增加流量和待机功耗，建议按需开启。

当前版本为 **1.3.0**（Build 5），内置四个 GMS 版本的 Queue 和 MCS 映射。两条链路分别显示适配结果。可通过应用内更新获取正式版本。

## 技术功能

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

## GMS 兼容版本

Queue（本地队列）和 MCS（云端休眠状态）独立识别、校验与挂载，一项不兼容不影响另一项或独立的 HyperOS 层修复。

| Google Play 服务版本 | VersionCode | Queue | MCS |
| --- | --- | --- | --- |
| 26.30.32 | 263032035 | 内置审计映射 | 内置审计映射 |
| 26.45.31 | 264531035 | 内置审计映射 | 内置审计映射 |
| 26.48.32 | 264832035 | 内置审计映射 | 内置审计映射 |
| 26.49.34 | 264934035 | 内置审计映射 | 内置审计映射 |

未命中内置映射时，App 先检查本机缓存，再扫描代码。Queue 可根据实际字段和调用分支确认目标方法，MCS 可识别已验证的诊断开关变化。关键证据不足时，仅对应链路回退原生行为。

同一 VersionCode 的不同构建仍需独立校验代码指纹；表格不代表所有构建变体或实际投递效果均已验证。其他版本如果匹配已审计结构，也可以在手机本地自动适配，不需要下载额外映射文件。未知结构保持原生行为。

若其中一项未适配，先查看 APP 中的独立适配状态和运行检测；建议通过 Google Play 等可信官方渠道正常更新 Google Play 服务，再重新检测。不要仅根据版本号强制安装、降级或使用不匹配设备的构建。适配成功并不等于 Hook 已挂载，仍应检查运行状态并实际测试锁屏通知。

## 应用内更新

打开「关于」即可检查 GitHub 正式 Release、阅读更新说明及下载安装。自动检查默认开启，约每 24 小时尝试一次；自动 Root 安装默认关闭，需主动开启。更新仅接受项目正式签名、正确包名、更高版本及 SHA-256 校验通过的 APK；不会自动重启设备。Root 安装失败时可打开 GitHub Release 手动安装。检查需要访问 GitHub，不影响 FCM 修复。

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
