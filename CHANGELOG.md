# 更新记录

## 1.0.0

- 独立项目身份 PushAwake，applicationId 与 namespace：io.github.virgooooox.pushawake；Build 1。
- MCS 云端即时投递正式化：默认关闭，启用后持续生效，独立设备级授权及安全回退。
- Queue 与 MCS 使用独立 DexKit 定位、DEX 结构校验及指纹映射；当前 GMS 动态挂载和投递已通过前置验证。
- 保留 GMS 连接保护、应用级 Wake、Queue Bypass、Night Freeze 时段控制。
- 统一模块入口、后台更新通知、运行状态识别及构建发布产物名称。
- 保留历史研究及 GPL-3.0 来源声明；旧实验包不与新包同时启用。

当前待完成最终包身份切换后的实机挂载回归；长期功耗与真实未来 GMS 更新待验证。
