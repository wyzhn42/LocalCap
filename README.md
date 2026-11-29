# TonSentence 字幕

为 Android 平板正在播放的英语视频和音频生成英文字幕。应用从系统读取允许采集的媒体音频，用内置的 Zipformer 生成实时英语字幕，再由 Whisper base.en 校正句尾识别结果。应用没有网络权限，运行时不上传或保存音频和字幕。

## 使用

1. 在 Android 10 或更新版本上安装 APK，打开「TonSentence 字幕」，点「开始字幕」。
2. 首次使用时，在系统设置中允许显示在其他应用上层。根据系统提示允许录音，并确认本次屏幕共享。若系统询问共享范围，选择「整个屏幕」，以便切换到播放器。应用使用 Android 的媒体投影授权读取播放声音，不读取麦克风，也不会创建屏幕录像。
3. 切换到播放器并播放英语内容。可上下拖动浮窗，并在设置中调整字号、宽度、背景不透明度和最大行数。隐藏浮窗的停止按钮后，可从通知栏或设置页结束。
4. 如果正在播放却看到「未收到播放声音」，请确认没有投屏或切换到另一用户配置。可以换一个允许系统采集的播放器试播本地文件。

系统仅提供同一用户配置下、播放器和内容允许采集的音频。播放器禁用采集或受保护的内容可能没有字幕。多人对话、配乐、口音和设备性能都会影响识别准确度或延迟。应用目前识别英语原文。

## 项目结构

- `:app` 管理设置页、悬浮窗、授权和前台字幕服务。
- `:caption-core` 管理字幕会话和显示逻辑，可在普通 JVM 上测试。
- `:playback-capture` 实现系统内部音频采集。
- `:speech-recognition` 提供 Zipformer 和 Whisper 的两遍识别适配，并验证内置模型。

维护及功能增减见 [AGENTS.md](AGENTS.md)。标签推送、APK 签名和 GitHub Release 的配置见 [发版说明](docs/github-release.md)。

## 从源码构建

使用 JDK 17 或更新版本、Android SDK Platform 36 和 Build Tools 36.0.0。在 Android Studio 打开本目录，或运行：

```sh
./gradlew :caption-core:test :speech-recognition:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Windows 使用 `gradlew.bat`。调试 APK 生成在 `app/build/outputs/apk/debug/app-debug.apk`。这是供本机试用的调试签名版本。

首次构建会按 [模型清单](speech-recognition/model-assets.json) 下载并校验约 200 MB 的模型文件。离线构建时可将同一批文件按清单路径放入本地目录，并添加 `-PspeechModelDir=/path/to/models`。模型随 APK 一同安装，启动识别时直接读取 APK 内的资产。

- [Android 播放音频采集文档](https://developer.android.com/media/platform/av-capture)
- [Sherpa ONNX](https://github.com/k2-fsa/sherpa-onnx)与 [Zipformer 英语模型](https://huggingface.co/csukuangfj/sherpa-onnx-streaming-zipformer-en-20M-2023-02-17)使用 Apache 2.0 许可证。
- [OpenAI Whisper](https://github.com/openai/whisper)代码和模型使用 MIT 许可证。
- APK 内的 [ONNX Runtime](https://github.com/microsoft/onnxruntime) 使用 MIT 许可证，并附带其第三方软件声明。
