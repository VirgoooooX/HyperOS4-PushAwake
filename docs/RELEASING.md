# 发布流程

正式项目身份：io.github.virgooooox.pushawake；首版 1.0.0 / Build 1。项目以独立 Initial Commit 开始，旧上游历史不作为发布分支祖先。保留 GPL-3.0 与来源、版权声明。研究资料和签名密钥仅本地保存。

- Android CI：main、PR、手动触发，构建并执行 verifyLogic。
- Release：推送 v<versionName> Tag 自动触发，校验 Tag 所指提交属于 main、版本号、包名、APK 签名及证书指纹；带后缀 Tag 自动标记预发布。
- 手动 workflow_dispatch 默认 publish=false，signed=false，可在推 Tag 前进行普通排演；已配置云端签名时可设 signed=true。publish=true 仅用于已存在且指向目标提交的 Tag 的发布恢复，不自动创建 Tag。
- 上传 APK、SHA256SUMS.txt、build-info.json；Release Notes 使用对应版本的 docs/releases 文件。已有 Release 不覆盖。
- 正式签名 secrets：RELEASE_KEYSTORE_BASE64、RELEASE_STORE_PASSWORD、RELEASE_KEY_ALIAS、RELEASE_KEY_PASSWORD；变量 RELEASE_CERT_SHA256。仅在受控发布流程使用，密钥及密码不能进入 Git。维护者应离线安全备份。
- 先完成本地测试、提交及云端签名排演，确认后推送准确 Tag。云端构建不等同于实机测试，已知验证边界应保留。

示例：

    gh workflow run release.yml --ref main -f tag=v1.0.0 -f revision=<FULL_SHA> -f publish=false -f signed=false
    git tag v1.0.0
    git push origin refs/tags/v1.0.0

发布中途失败，核查原 Tag 并手动恢复；不要随意删除或覆盖。

未配置云端私钥时，维护者可在本机使用正式密钥构建并验证签名，上传 APK、SHA256SUMS.txt、build-info.json 到目标提交的 GitHub Draft Release。推 Tag 后，CI 重新构建和测试，发布 job 独立复核 Draft 的提交、APK 元数据、签名证书和 SHA-256，全部通过才公开该 Release。此方式不上传私钥；云端测试构建与本地签名产物不要求字节级可复现。
