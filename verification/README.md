# JVM 验证

从项目根目录执行 gradlew.bat verifyLogic（Linux/macOS: ./gradlew verifyLogic）。

verifyLogic 覆盖策略、版本、映射缓存、预置指纹、指令编码及关键分支变异测试。

真实 APK 结构验证需提供合法获取的当前与预装 GMS APK 及可选 split：

    gradlew.bat :verification:verifyMapping :verification:verifyMcsMapping "-PmappingApks=path/current.apk,path/preinstalled.apk,path/split.apk"

不得提交 GMS APK 或私有凭据。合成及结构验证不能代替真实挂载、自然待机及投递验证。

26.48.32 和 26.49.34 分别用真实主包及全部分包运行以下任务，将版本号改为对应的 264832035 或 264934035。

    gradlew.bat :verification:verifyRoles "-ProleFixture=264934035,path/base.apk,path/split1.apk,path/split2.apk"

该任务独立调用动态验证器，比较动态提取字段与预置结果，并检查未收录的版本号、错误指纹和异常结构。
