<div align="center">

# LocalCap

[![License: MITNC-1.0](https://img.shields.io/badge/License-MITNC--1.0-blue.svg)](LICENSE)
[![Release](https://img.shields.io/github/v/release/wyzhn42/LocalCap?color=6750A4)](https://github.com/wyzhn42/LocalCap/releases)
[![Android](https://img.shields.io/badge/Android-10%2B-3DDC84?logo=android&logoColor=white)](https://github.com/wyzhn42/LocalCap/releases)

[English](README.md) | **简体中文**

<br />

<img src="docs/media/tonsentence-hero.png" alt="LocalCap 的平板界面渲染图" width="820" />

</div>

LocalCap 是一个为 Android 平台开发的离线字幕应用，支持 内录实时音视频字幕显示 与 文件字幕识别与翻译。

- **实时字幕**：应用支持为设备正在播放的音视频生成字幕并显示为字幕浮窗。
- **文件字幕**：你可以选择音视频文件或文件夹，自动识别音轨并一键导出 SRT 字幕，可选用在线或本地大语言模型进行校正与翻译，并支持翻译已有字幕。

## 下载

你可以从 [GitHub Releases](https://github.com/wyzhn42/LocalCap/releases) 下载安装包。LocalCap 支持 Android 10 及更新版本。

你可以根据需求选择应用版本，不同版本区别仅在于安装包中预置插件数量。

| 版本 | 预置模型插件 |
| --- | --- |
| Lite | 无 |
| Standard | Nemotron |
| Large | Nemotron、Whisper、Qwen3 0.6B |

### 模型插件

你可以从 [GitHub Releases](https://github.com/wyzhn42/LocalCap/releases) 下载模型插件 ZIP 文件，并在应用内「插件」页完成导入。

| 模型插件 | 用途 |
| --- | --- |
| Nemotron | 英语实时识别 |
| Zipformer + Whisper | 英语识别，句尾由 Whisper 校正 |
| Qwen3 ASR | [多语言](docs/multilingual-asr.md)识别 |
| Qwen3 0.6B | 离线字幕校正与翻译 |

要向应用添加你自己的模型，请参考[插件开发文档](docs/plugin-development.md)。

## 维护

本应用使用了生成式人工智能进行 Vibe Coding 开发与维护。如若对该技术存在疑虑，请不要使用本项目。

如果你有功能优化或补充开发的意愿，欢迎直接参与项目。

## 开源协议

本项目源代码采用 [MITNC-1.0](LICENSE) 协议。各预置及可选语音识别模型插件与第三方推理库遵循其各自的开源协议，详见 [`docs/model-licenses/`](docs/model-licenses/) 与 [`speech-recognition/src/main/assets/`](speech-recognition/src/main/assets/)。
