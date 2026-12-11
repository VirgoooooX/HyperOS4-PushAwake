# 系统架构

FCM 服务端 → GMS 长连接 → GMS 本地队列 → HyperOS 广播和应用唤醒 → 目标应用通知。MCS 向服务端反馈设备休眠状态。

生产代码位于 app/src/main/java/io/github/virgooooox/pushawake/。

| 组件 | 源码 | 边界 |
| --- | --- | --- |
| LSPosed Hook | Hooker、Utils | 连接、唤醒、队列、MCS |
| 策略 | Policy、NightFreezePolicy、McsPolicy | 应用授权、时段、MCS 持续开关 |
| Queue 适配 | GmsMapping、MappingVerifier、QueueTemplate | 独立严格结构模板 |
| MCS 适配 | McsMapping、McsMappingVerifier、McsTemplate | 独立严格结构模板及协议字段 |
| 公共适配 | GmsIdentity、GmsVersion、MappingStore、Adaptation*、DexKitScanner | 管理 App 扫描、指纹绑定、缓存、更新触发；未知结构原生回退 |
| 管理界面 | MainActivity、UiKit、ServiceBroker、RuntimeStatus、RuntimeStatusReader | 配置与各层诊断 |

MCS 默认关闭，用户启用后持续生效；只允许验证过的出站结构，保留系统实际 Doze 和消息正文、Priority、TTL。连接保护和两个 APP 级策略继续独立。未知 GMS 版本不得猜测符号。

正式身份：io.github.virgooooox.pushawake / 1.2.0 / Build 4。GMS 26.48.32 已通过真机扫描；新增 MCS 字段语义提取及 DEX 内存复用，仍要求完整已审计模板。前置 0.3.3 动态缓存挂载与人工 Doze 投递回归已通过；新身份须重新加载验收。详见 本地研究资料索引：local-research/README.md。

Queue 与 MCS 的完整审计映射独立编译至 PresetMappings；三个历史样本的 Base APK 与包含 DEX 的 split 指纹均须精确匹配。缓存按 VersionCode 保存且读取时仍严格校验本机安装身份；未知构建走原有扫描与结构验证，禁止按版本号猜测。适配状态与 Hook 实际挂载分别展示。
