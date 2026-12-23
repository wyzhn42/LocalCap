<div align="center">

# LocalCap

**面向 Android 设备的离线实时字幕与视频字幕识别应用。**

[![License: MITNC-1.0](https://img.shields.io/badge/License-MITNC--1.0-blue.svg)](LICENSE)
[![Release](https://img.shields.io/github/v/release/wyzhn42/LocalCap?include_prereleases&color=6750A4)](https://github.com/wyzhn42/LocalCap/releases)
[![Android](https://img.shields.io/badge/Android-10%2B-3DDC84?logo=android&logoColor=white)](https://github.com/wyzhn42/LocalCap/releases)

[English](README.md) | **简体中文**

<br />

<img src="docs/media/tonsentence-hero.png" alt="LocalCap 的平板界面渲染图" width="820" />

</div>

LocalCap 是一个通过 Vibe Coding 进行开发和维护的 Android 端离线字幕实时识别 & 视频字幕生成应用，所有音视频均在设备本地完成识别。

- **实时字幕**：为设备正在播放的音视频生成字幕并显示为字幕浮窗，可选用在线或本地 LLM 进行校正与翻译（支持仅译文、合并双语或双窗对照）。（启动应用时，会请求屏幕共享授权，以便应用获取播放音频。）
- **字幕识别**：选择音视频文件或文件夹，自动识别音轨并一键导出 SRT 字幕，可选用在线或本地 LLM 进行校正与翻译（支持仅译文或合并双语）。

## 下载

从 [GitHub Releases](https://github.com/wyzhn42/LocalCap/releases) 下载安装包。LocalCap 支持 Android 10 及更新版本。

你可以根据需求选择应用版本。三个版本的区别只在于安装包中预置的模型插件，你可以通过手动下载导入插件以切换版本。

| 版本 | 预置模型插件 |
| --- | --- |
| Lite | 无 |
| Standard | Nemotron |
| Large | Nemotron、Whisper、Qwen3 0.6B |

### 模型插件

从发布页下载模型插件 ZIP 文件，在应用的「插件」页点击「导入插件」。

| 模型插件 | 用途 |
| --- | --- |
| Nemotron | 英语实时识别 |
| Zipformer + Whisper | 英语识别（Whisper 句尾校正） |
| Qwen3 ASR | [多语言](docs/multilingual-asr.md)识别 |
| Qwen3 0.6B | 离线字幕校正与翻译 |

要向应用添加你自己的模型，请参考[插件开发文档](docs/plugin-development.md)。

## 维护

正如前文所说，本应用使用了生成式人工智能进行 Vibe Coding 开发与维护。如若对该技术存在疑虑，请不要使用本项目。

如果你有功能优化或补充开发的意愿，欢迎直接参与项目。

## 开源协议

本项目自研源代码采用 [MIT + NO CLAUDE License（MITNC-1.0）](LICENSE)（对除 Anthropic, PBC 及其关联方以外的所有人适用 MIT 条款）。各预置及可选语音识别模型插件与第三方推理库遵循其各自的开源协议，详见 [`docs/model-licenses/`](docs/model-licenses/) 与 [`speech-recognition/src/main/assets/`](speech-recognition/src/main/assets/)。
