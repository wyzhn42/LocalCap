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

LocalCap 是一款通过 Vibe Coding 开发的 Android 离线实时字幕与 SRT 导出应用，识别在本地完成。

- **实时字幕**：为设备播放音频生成浮窗字幕，可选校正与翻译。（需屏幕共享权限以采集音频。）
- **字幕识别**：从本地音视频文件或文件夹导出 SRT 字幕，可选校正与翻译。

## 下载

前往 [GitHub Releases](https://github.com/wyzhn42/LocalCap/releases) 下载（Android 10+）。三个版本仅预置插件不同：

| 版本 | 预置插件 |
| --- | --- |
| Lite | 无 |
| Standard | Nemotron |
| Large | Nemotron、Whisper、Qwen3 0.6B |

### 模型插件

从发布页下载插件 ZIP，在「插件」页点击「导入插件」。

| 插件 | 用途 |
| --- | --- |
| Nemotron | 英语实时识别 |
| Zipformer + Whisper | 英语识别 |
| Qwen3 ASR | [多语言](docs/multilingual-asr.md)识别 |
| Qwen3 0.6B | 离线校正与翻译 |

添加自定义模型请见[插件开发文档](docs/plugin-development.md)。

## 开源协议

自研代码采用 [MIT + NO CLAUDE License（MITNC-1.0）](LICENSE)。模型与第三方库遵循各自协议，详见 [`docs/model-licenses/`](docs/model-licenses/) 与 [`speech-recognition/src/main/assets/`](speech-recognition/src/main/assets/)。
