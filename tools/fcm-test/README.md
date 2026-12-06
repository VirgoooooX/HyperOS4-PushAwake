# FCM 测试工具

独立 debug-only Android 接收器和 FCM HTTP v1 发送脚本，不进入生产 APK。

创建自己的 Firebase 项目并注册 com.local.fcmtest，将 google-services.json 和 service-account.json 放入忽略的 FCM-Test-Config/。从根目录运行：

    python -m venv local-research/fcm/venv
    local-research\fcm\venv\Scripts\python.exe -m pip install -r tools/fcm-test/requirements.txt
    local-research\fcm\venv\Scripts\python.exe tools/fcm-test/configure.py
    gradlew.bat -p tools/fcm-test :app:assembleDebug

输出 tools/fcm-test/app/build/outputs/apk/debug/。手动安装并授权通知，用 adb devices 查看设备序列号。

使用同一 Python 环境执行 send.py、run_matrix.py、run_natural.py，参数见 --help。自然待机脚本仅支持 Windows。人工矩阵需要真实 USB 充电起始状态，并在 finally 恢复系统状态；不要在自然实验进行时并行操作设备。新记录位于 local-research/fcm/runs/，生成资源位于 local-research/fcm/generated/。