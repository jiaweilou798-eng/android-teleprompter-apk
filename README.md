# 镜面口播提词器 · 纯离线中文语音跟读版（支持鸿蒙 / 国行安卓）

本工程已将开源 **Sherpa-ONNX（v2.0.4）** 与 **Zipformer-ZH-14M 中文流式语音模型** 直接集成进 APK：
- **彻底脱离谷歌服务与系统语音接口**：在荣耀 V30 Pro（鸿蒙 HarmonyOS）及所有国行安卓手机上，开飞行模式也能实时逐字识别、自动把当前读到的那一句拉回屏幕中心点。
- **低延迟、防乱跳**：16kHz 实时流式收音 + 单向字符流对齐算法 + 数字与同音字容错 + 阻尼平滑滑动。

## 使用方法（3 步云端出 APK）
1. 将本压缩包解压后的所有文件（包含 `.github/workflows/build-apk.yml`）覆盖上传到你的 GitHub 仓库。
2. 打开仓库顶部的 **Actions**，等待 `Build Offline-ASR Android Teleprompter APK` 自动运行完成（约 3–4 分钟，会自动从 GitHub/HuggingFace 拉取模型打进 APK）。
3. 在底部 **Artifacts** 下载 **`MirrorTeleprompter-OfflineASR-APK`**，解压出 `app-debug.apk` 安装到荣耀 V30 Pro（安装后首次点「开始」等待 1–2 秒加载模型即可离线跟读）。
