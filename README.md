# 镜面口播提词器 · 安卓 APK 打包工程

本项目已将网页版提词器封装为 **Capacitor 安卓工程**，并内置了：
- **安卓原生语音识别桥接（`MainActivity.java`）**：直接调用手机系统自带或已安装的语音识别服务（支持中文流式实时返回，不依赖 WebView 兼容性），同时支持系统离线语音包；若设备无语音服务则自动降级为**纯离线本地声控**。
- **沉浸式全屏 + 横竖屏自由旋转 + 屏幕常亮**：录口播期间不息屏、不显示状态栏和底部导航栏。
- **GitHub Actions 云端一键出 APK**：无需在电脑安装 Android Studio。

---

## 最快 3 步拿到 `.apk` 安装包（免装 Android Studio）

1. **上传到 GitHub**：在 GitHub 新建一个仓库（公开或私有均可），把本压缩包解压后的所有文件（包含隐藏目录 `.github/workflows/build-apk.yml`）上传进去。
2. **等待云端自动编译**：上传完成后，点击仓库顶部的 **Actions** 标签页，能看到 `Build Android Teleprompter APK` 正在自动运行（约 2–3 分钟）。
3. **下载安装 APK**：编译变绿后点进去，在底部的 **Artifacts** 区域点击 **`MirrorTeleprompter-Android-APK`** 下载，解压出 `app-debug.apk` 发到安卓手机点击安装即可。

> **小提示**：如果手机端希望**断网/飞行模式**也能用「语音跟读」，只需在安卓系统设置 → 语言与输入法 → 语音识别服务里下载中文离线语音包；或者直接切换到提词器底部的 **「本地声控」** 模式（100% 离线、开口就滚、停顿就停）。

---

## 本地电脑打包命令（可选，需已装 Node.js 20 + Java 17 + Android SDK）

```bash
npm install
npm run android:init
npm run android:build
```

生成的安装包路径：`android/app/build/outputs/apk/debug/app-debug.apk`
