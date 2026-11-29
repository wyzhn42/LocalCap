# 离线字幕

为 Android 平板正在播放的英语视频和音频生成英文字幕。应用从系统读取允许采集的媒体音频，使用 APK 内置的 Vosk 英语模型在设备上识别。应用没有网络权限，运行时不上传或保存音频和字幕。

## 使用

1. 在 Android 10 或更新版本上安装 APK，打开「离线字幕」，点「开始字幕」。
2. 首次使用时，在系统设置中允许显示在其他应用上层。根据系统提示允许录音，并确认本次屏幕共享。若系统询问共享范围，选择「整个屏幕」，以便切换到播放器。应用使用 Android 的媒体投影授权读取播放声音，不读取麦克风，也不会创建屏幕录像。
3. 切换到播放器并播放英语内容。可在字幕文字区域上下拖动悬浮窗，在配置页面调整字号。点悬浮窗上的「停止」即可结束，也可从配置页面或通知中停止。
4. 如果正在播放却看到「未收到播放声音」，请确认没有投屏或切换到另一用户配置。可以换一个允许系统采集的播放器试播本地文件。

系统仅提供同一用户配置下、播放器和内容允许采集的音频。播放器禁用采集或受保护的内容可能没有字幕。多人对话、配乐、口音和设备性能都会影响识别准确度或延迟。应用目前识别英语原文。

## 项目结构

- `:app` 管理设置页、悬浮窗、授权和前台字幕服务。
- `:caption-core` 管理字幕会话和显示逻辑，可在普通 JVM 上测试。
- `:playback-capture` 实现系统内部音频采集。
- `:vosk-recognition` 提供离线识别适配和内置模型。

维护及功能增减见 [AGENTS.md](AGENTS.md)。标签推送、APK 签名和 GitHub Release 的配置见 [发版说明](docs/github-release.md)。

## 从源码构建

使用 JDK 17 或更新版本、Android SDK Platform 36 和 Build Tools 36.0.0。在 Android Studio 打开本目录，或运行：

```sh
./gradlew :caption-core:test :app:lintDebug :app:assembleDebug
```

Windows 使用 `gradlew.bat`。调试 APK 生成在 `app/build/outputs/apk/debug/app-debug.apk`。这是供本机试用的调试签名版本。

首次构建会自动下载并校验约 40 MB 的英语模型。也可以从官方模型列表下载 `vosk-model-small-en-us-0.15.zip`，在命令中添加 `-PenglishModelZip=/path/to/vosk-model-small-en-us-0.15.zip`。模型随 APK 一同安装，应用首次开启字幕时会将它解压到内部存储。

- [Android 播放音频采集文档](https://developer.android.com/media/platform/av-capture)
- [Vosk 识别库](https://github.com/alphacep/vosk-api)与[英语小模型](https://alphacephei.com/vosk/models)使用 Apache 2.0 许可证。许可证副本随 APK 打包。
- [JNA](https://github.com/java-native-access/jna)采用 Apache 2.0 或 LGPL 2.1 双重许可，本项目按 Apache 2.0 使用。
