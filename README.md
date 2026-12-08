# TonSentence

![TonSentence 的平板界面渲染图](docs/media/tonsentence-hero.png)

TonSentence 是一款支持 NNAPI 硬件加速的 Android 字幕应用。所有音视频均在设备上进行本地识别。

- **实时字幕**：为设备正在播放的音视频生成字幕，并显示在浮窗中。启动时，Android 会请求屏幕共享授权，以便应用获取播放音频。
- **字幕识别**：选择音视频文件，识别语音并导出 SRT 字幕。

## 下载

从 [GitHub Releases](https://github.com/wyzhn42/TonSentence-Subtitle/releases/latest) 下载安装包。TonSentence 支持 Android 10 及更新版本。

你可以根据需求选择应用版本。三个版本的区别只在于预置的模型插件。

| 版本 | 预置模型插件 |
| --- | --- |
| Lite | 无 |
| Standard | Nemotron |
| Large | Nemotron、Whisper |

### 模型插件

从发布页下载模型插件 ZIP 文件，在应用的「插件」页点击「导入插件 ZIP 文件」。

| 模型插件 | 识别语言 |
| --- | --- |
| Nemotron | 英语 |
| Zipformer + Whisper | 英语 |
| Qwen3-ASR | [多语言](docs/multilingual-asr.md) |

要向应用添加你自己的模型，请参考[插件开发文档](docs/plugin-development.md)。
