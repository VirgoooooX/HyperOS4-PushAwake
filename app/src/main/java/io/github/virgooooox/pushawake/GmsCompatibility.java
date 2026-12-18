package io.github.virgooooox.pushawake;

/** Public compatibility evidence, not a substitute for fingerprint verification. */
final class GmsCompatibility {
    private GmsCompatibility() {}
    static final String SUMMARY =
        "已通过 Queue / MCS 离线结构回归：\n"
        + "26.30.32（263032035）· 内置映射\n"
        + "26.45.31（264531035）· 内置映射\n"
        + "26.48.32（264832035）· 内置映射，已通过真机扫描\n"
        + "26.49.34（264934035）· 内置映射，已通过真机自动扫描\n"
        + "同版本的不同构建仍需校验代码指纹。其他版本也可能自动适配。若未适配，请优先通过 Google Play 正常更新 Google Play 服务后重新检测；不要强制降级。映射通过不等于 Hook 已挂载或实际推送已验证。";
}
