# TonSentence

TonSentence 是一款支持 NNAPI 硬件加速的 Android 字幕应用。所有音视频均在设备上进行本地识别。硬件加速目前适用于 ARM64 设备上的 Whisper，默认关闭。

## 功能

- **实时字幕**：识别其他应用播放的音频，在浮窗中显示字幕。
- **字幕识别**：为音频或视频文件批量生成 SRT 字幕，保存到你选择的文件夹。

## 下载

在 [GitHub Releases](https://github.com/wyzhn42/TonSentence-Subtitle/releases/latest) 下载 APK。需要 Android 10 或更新版本。

你可以根据需求选择不同的应用版本。各版本的唯一区别是预置的模型插件。

| 应用版本 | 预置模型插件 |
| --- | --- |
| Lite | 无 |
| Standard | Nemotron |
| Large | Nemotron、Whisper |

### 模型插件

在发布页下载所需的插件 ZIP，然后在应用的「插件」页点击「导入插件 ZIP 文件」。

| 模型插件 | 识别语言 |
| --- | --- |
| Nemotron（默认） | 英语 |
| Zipformer + Whisper | 英语 |
| Qwen | [多语言](docs/multilingual-asr.md) |

要向应用添加你自己的模型，请参考[插件开发文档](docs/plugin-development.md)。

## 识别原理与权限

实时字幕通过 [Android 的播放音频采集接口](https://developer.android.com/media/platform/av-capture) 获取其他应用播放的声音。启动时，系统要求授权录音和屏幕共享，用于采集播放音频；悬浮窗权限用于在播放器上方显示字幕。

[开发指南](AGENTS.md) · [构建与发版](docs/github-release.md)
