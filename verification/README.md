# JVM 验证

从项目根目录执行 gradlew.bat verifyLogic（Linux/macOS: ./gradlew verifyLogic）。

维护五组测试：PolicyTest、NightFreezePolicyTest、McsPolicyTest、McsMappingTest、EncodingEquivalenceTest。

真实 APK 结构验证需提供合法获取的当前与预装 GMS APK 及可选 split：

    gradlew.bat :verification:verifyMapping :verification:verifyMcsMapping "-PmappingApks=path/current.apk,path/preinstalled.apk,path/split.apk"

不得提交 GMS APK 或私有凭据。合成及结构验证不能代替真实挂载、自然待机及投递验证。
