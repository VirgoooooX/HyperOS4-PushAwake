# 系统架构

FCM 服务端 → GMS 长连接 → GMS 本地队列 → HyperOS 广播和应用唤醒 → 目标应用通知。MCS 向服务端反馈设备休眠状态。

生产代码位于 app/src/main/java/io/github/virgooooox/pushawake/。

| 组件 | 源码 | 边界 |
| --- | --- | --- |
| LSPosed Hook | Hooker、Utils | 连接、唤醒、队列、MCS |
| 策略 | Policy、NightFreezePolicy、McsPolicy | 应用授权、时段、MCS 持续开关 |
| Queue 适配 | GmsMapping、MappingVerifier、QueueTemplate、QueueProof | 完整模板与字段角色验证 |
| MCS 适配 | McsMapping、McsMappingVerifier、McsTemplate | 独立严格结构模板及协议字段 |
| 公共适配 | GmsIdentity、GmsVersion、MappingStore、Adaptation*、DexKitScanner | 管理 App 扫描、指纹绑定、缓存、更新触发；未知结构原生回退 |
| 管理界面 | MainActivity、UiKit、ServiceBroker、RuntimeStatus、RuntimeStatusReader | 配置与各层诊断 |

MCS 默认关闭，用户启用后持续生效；只允许验证过的出站结构，保留系统实际 Doze 和消息正文、Priority、TTL。连接保护和两个 APP 级策略继续独立。未知 GMS 版本不得猜测符号。

当前版本为 1.3.0（Build 5）。预置表覆盖 26.30.32、26.45.31、26.48.32、26.49.34，匹配条件包括版本、主 APK 和含 DEX 的 split 指纹。动态缓存另校验本机安装标识。原有缓存格式保持不变，管理端升级时会按新 Build 重新评估已拒绝的版本。

## 动态适配

1. 管理端在未命中预置映射和已验证缓存时调用 DexKit。Queue 和 MCS 分开扫描，每条链路均要求唯一候选。完整模板优先。
2. QueueProof 对已审核的双调用方结构检查队列入口、TTL 位与跳转、优先级 5/10/17 对应的派发分支、配额降级写入和两处队列返回路径。目标包从解析方法读取。将字段角色、协议布局、辅助方法、方法签名和消息字段访问顺序一起校验，避免依赖全局引用序号。
3. McsTemplate 在发送模板匹配后检查写入和回调。只对已审核位置的三条诊断指令做等价处理，要求字段引用一致、返回值未使用且临时寄存器立即被覆盖。其余指令、跳转目标、协议布局、六组状态位与标签继续校验。
4. 扫描前后核对安装身份，结果写入 LSPosed 远程偏好。Hooker 只消费通过验证的记录。旧进程可能仍运行旧版模块，适配、实际挂载、消息投递和自然待机须分开验证。

26.49.34 在加入预置表前通过手机动态扫描及后台缓存复查。私有样本和本机研究资料保存在 local-research/。
