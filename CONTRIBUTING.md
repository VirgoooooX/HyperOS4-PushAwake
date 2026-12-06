# 开发说明

JDK 21、Android SDK 37.0 和 Build Tools 37.0.0。使用 ANDROID_HOME 或 local.properties 的 sdk.dir 指定 SDK。签名参数和私钥保持本地。

    gradlew.bat :app:assembleDebug :app:assembleRelease verifyLogic

Linux/macOS 使用 ./gradlew。真实 APK 结构验证参见 verification/README.md；自然待机与人工 Doze 必须分别报告，不用构建成功代替实机成功。

遵守 AGENTS.md，保留 GPL-3.0 与适用版权、来源声明。不要上传私钥、原始设备日志和私有 APK；历史研究报告与实验记录归入 local-research/，不进入 Git。模块 build/ 与本地研究数据独立，不能迁移正在写入的实验文件。