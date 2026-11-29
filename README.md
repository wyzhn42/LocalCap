# TonSentence 字幕

为 Android 平板正在播放的媒体生成字幕。应用读取系统允许采集的内部播放音频，识别全程在设备上进行。应用没有网络权限，也不会保存音频或字幕。

## 安装与使用

1. 从 [GitHub Releases](https://github.com/wyzhn42/TonSentence-Subtitle/releases) 安装 Android 10 或更新版本可用的 APK，再下载同一发布页的一个 `TonSentence-model-*.zip`。APK 不含模型权重。
2. 打开「TonSentence 字幕」，点「导入模型 ZIP」，通过系统文件选择器选中下载好的 ZIP。导入会校验模型文件并将它们复制到应用的私有目录。导入完成后可以删除下载目录里的原 ZIP。
3. 导入多个模型后，在「识别模型」一栏切换。开始字幕前选择模型。每次字幕会话只会加载选中的一组权重。
4. 点「开始字幕」，按系统提示允许悬浮窗、录音和本次屏幕共享。系统询问范围时选择「整个屏幕」。应用用这项授权读取播放音频。
5. 切换到英语播放器。浮窗可上下拖动。设置页可调字号、最大宽度、背景不透明度和行数，也可隐藏浮窗停止按钮。通知栏和设置页保留停止入口。

系统仅提供同一用户配置下、播放器和内容允许采集的音频。换模型不会改变 Android 播放捕获权限。 [Android 播放音频采集文档](https://developer.android.com/media/platform/av-capture)

## 模型怎么选

| 模型 ZIP | 权重约占 | 适用场景 |
| --- | ---: | --- |
| `TonSentence-model-whisper-en-v1.zip` | 195 MiB | **轻量**。与 `0.1.1` 的识别方式相同。Zipformer 实时生成初稿，Whisper 在句尾校正。 |
| `TonSentence-model-nemotron-en-v1.zip` | 631 MiB | **实时**。英语流式识别，直接输出大小写和标点。适合更在意字幕及时性和可读性的播放场景。 |
| `TonSentence-model-qwen-asr-v1.zip` | 983 MiB | **媒体**。Zipformer 实时生成初稿，Qwen 校正英文定稿。内存占用较高。 |

导入时，系统中要同时容纳下载包和解压后的权重。文件大小与运行内存不同。实测方法和结果见 [模型对照](docs/model-benchmarks.md)。每个下载包附有模型许可证和适用的署名文件。

## 项目结构

- `:app` 管理设置、模型选择、通知、悬浮窗和前台字幕服务。
- `:caption-core` 管理音频源、识别器接口及字幕会话，可在普通 JVM 上测试。
- `:playback-capture` 实现 Android 内部播放音频采集。
- `:speech-recognition` 管理模型包目录和导入校验，并通过 Sherpa-ONNX 运行已选模型。

维护与功能增减见 [AGENTS.md](AGENTS.md)。自动签名和发布见 [发版说明](docs/github-release.md)。

## 从源码构建

用 JDK 17、Android SDK Platform 36 和 Build Tools 36.0.0 构建。首次构建需下载 Gradle 依赖与 Sherpa-ONNX Android 运行库。普通 APK 构建无需下载模型。

```sh
./gradlew :caption-core:test :speech-recognition:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

调试 APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。要从固定的上游版本单独生成模型 ZIP，使用 Python 3.11 或更新版本。

```sh
python3 scripts/package-models.py dist --cache /tmp/tonsentence-model-cache
```
