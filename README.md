# TonSentence

TonSentence 是一款 Android 字幕工具，所有音频都在设备上识别。

## 功能

- **实时字幕**：为其他应用播放的音频生成字幕，在屏幕上以浮窗显示。可以调整浮窗位置、字号和行数。
- **字幕识别**：为音频或视频文件批量生成 SRT 字幕，并保存到你选择的文件夹。导出时会显示进度和预计剩余时间。

## 下载

从 [GitHub Releases](https://github.com/wyzhn42/TonSentence-Subtitle/releases/latest) 下载 APK。需要 Android 10 或更新版本。

| 版本 | 内置模型 |
| --- | --- |
| Lite | 无，安装后需要导入模型插件。 |
| Standard | Nemotron，安装后即可识别英语。 |
| Large | Nemotron 和 Whisper，可以在应用中切换。 |

## 模型插件

在发布页下载模型 ZIP，打开应用的「插件」页，点击「导入插件 ZIP 文件」。三个版本都可以导入并切换模型。

| 模型 | 用途 |
| --- | --- |
| Nemotron | 默认英语模型。随着语音播放更新字幕，同时输出大小写和标点。 |
| Zipformer + Whisper | 识别英语。Zipformer 先生成实时字幕，Whisper 在一句结束后校正文本。 |
| Qwen | 从 v0.1.8 起，应用可以按段自动识别多种语言。Qwen 需要单独安装。[支持的语言](docs/multilingual-asr.md) |

插件 ZIP 只包含模型数据。新增模型的方式见[插件开发文档](docs/plugin-development.md)。

## 使用限制

- 实时字幕只能识别 Android 允许应用采集的播放音频。如果某个播放器禁止采集，换模型也无法获取声音。
- 文件识别使用视频的第一条音轨。锁屏后，文件识别可以继续。重新打开应用后，只要系统仍允许应用读取原文件和写入保存位置，就可以从上次保存的位置继续。[文件识别说明](docs/file-transcription.md)
- 从 v0.1.8 起，ARM64 设备可以为 Whisper 启用实验性的 NNAPI 加速。此选项默认关闭，状态卡会显示识别是否使用了 NNAPI。

[开发指南](AGENTS.md) · [构建与发版](docs/github-release.md)
