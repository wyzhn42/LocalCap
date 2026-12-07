# TonSentence 字幕识别

为 Android 平板正在播放的媒体生成字幕。应用读取系统允许采集的内部播放音频，识别全程在设备上进行。应用没有网络权限。实时字幕不保存音频或字幕；文件模式可将 SRT 导出到指定目录。

## 安装与使用

在 [GitHub Releases](https://github.com/wyzhn42/TonSentence-Subtitle/releases/latest) 选择一个 APK。三个版本支持 Android 10 及更新版本，沿用同一个应用标识和签名，可在保留设置和已导入模型的情况下覆盖安装。

| APK | 内置模型 | 怎么开始 |
| --- | --- | --- |
| Lite | 无 | 在「插件」页下载并导入模型插件 ZIP。 |
| Standard | Nemotron | 可直接使用推荐模型，也可在「插件」页导入其他模型。 |
| Large | Nemotron、Whisper | 默认使用 Nemotron，可在「插件」页切换。 |

1. 在「插件」页查看全部已知官方插件，未安装的也有卡片和下载按钮。Qwen 可单独安装，三个 APK 都不内置。首次使用优先选 Nemotron；已主动选择的模型保持不变。任一版本可导入同一个 Release 中的多个模型 ZIP；导入成功后可以删除下载目录里的原 ZIP。每次会话只加载一个模型，内置模型首次启用时会解包到应用的私有目录。
2. 在「实时字幕」点「开始实时字幕」，按系统提示允许悬浮窗、录音和本次屏幕共享。系统询问范围时选择「整个屏幕」。切换到英语播放器。
3. 拖动浮窗可调整上下位置。在「浮窗样式」调整字号、浮窗最大宽度、背景不透明度和行数，或隐藏浮窗停止按钮。通知栏和「实时字幕」页也能停止。
4. 点右上角「关于」里的「检查更新」打开最新 Release。下载私有仓库的资产需要在浏览器登录有读取权限的 GitHub 账号。

在支持的桌面启用主题图标后，TonSentence 图标可随系统配色变化。系统仅提供同一用户配置下、播放器和内容允许采集的音频。换模型不会改变 Android 播放捕获权限。 [Android 播放音频采集文档](https://developer.android.com/media/platform/av-capture)

## 为文件生成字幕

打开「字幕识别」页，在「输入文件」中选择视频、音频或存放视频的文件夹。选择文件夹时，应用也会查找子文件夹中的视频。确认文件、保存位置和模型后，点「生成 SRT」。如果实时字幕正在运行，可以在这页停止，已经选择的文件仍会保留。这一页会显示整批任务的进度和预计剩余时间。锁屏后仍可继续生成字幕；如果应用能在重新打开后访问这些文件，就可以从保存的进度继续。

文件使用当前模型，视频使用第一条音轨。一个文件读不开时，其他选中的文件会继续处理。

播放时在播放器中加载对应的 SRT。视频和同名 SRT 保存在同一目录时，支持自动匹配的播放器可直接加载。同名文件已存在时，应用会为新字幕添加编号。可通过文件页或通知暂停。更多行为和限制见[文件转写说明](docs/file-transcription.md)。

## 模型怎么选

插件格式和二次开发入口见 [TonSentence 插件开发](docs/plugin-development.md)。

| 模型 ZIP | 权重约占 | 适用场景 |
| --- | ---: | --- |
| `TonSentence-model-whisper-en-v1.zip` | 195 MiB | **轻量**。与 `0.1.1` 的识别方式相同。Zipformer 实时生成初稿，Whisper 在句尾校正。 |
| `TonSentence-model-nemotron-en-v1.zip` | 631 MiB | **实时**。英语流式识别，直接输出大小写和标点。适合更在意字幕及时性和可读性的播放场景。 |
| `TonSentence-model-qwen-asr-v1.zip` | 983 MiB | **多语言**。Qwen 自动识别语言，每段语音结束后输出字幕，内存占用较高。见[支持语言和使用限制](docs/multilingual-asr.md)。 |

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
