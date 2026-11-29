# TonSentence 字幕维护指南

## 模块与依赖

项目使用 Java 17。Android 应用标识为 `org.offlinecaptions`，支持 Android 10 及以上。入口在 `:app`，模块按运行职责划分。

| 模块 | 职责 | 修改入口 |
| --- | --- | --- |
| `:app` | 权限与前台服务、设置持久化、通知、悬浮窗。组装音频源、识别器和字幕会话。 | `MainActivity`、`CaptionService`、`session/CaptionWorker`、`ui/`、`settings/` |
| `:caption-core` | 音频源和识别器接口，以及临时字幕、句尾结果、静音和显示节流。 | `PcmSource`、`SpeechRecognizer`、`CaptionSession`、`CaptionUpdate` |
| `:playback-capture` | Android 内部播放音频采集，将系统许可的播放流交给字幕会话。 | `AndroidPlaybackSource` |
| `:speech-recognition` | 模型包目录、导入与加载，Zipformer、Whisper、Nemotron 与 Qwen 识别配置。 | `SherpaSpeechRecognizer`、`ModelLibrary`、`ModelPackStore`、`model-packs.json` |

`:app` 依赖其余三个模块。两个 Android 适配模块分别依赖 `:caption-core`，彼此独立。`:caption-core` 的生产代码只依赖 JVM 标准库。Android 资源 ID、`Context`、`MediaProjection`、识别模型和 JNI 留在各自的 Android 模块。核心会话只使用接口提供的 PCM、识别文本和单调时钟。

## 新增和删除功能

- 调整字幕何时出现或消失，改 `CaptionSession`，用测试音频源、识别器和时钟覆盖字幕更新顺序。文案、样式、字号和用户配置放在 `:app`。
- 更换采集方案，实现 `PcmSource`，在 `CaptionWorker` 接入。源与识别器须使用相同采样率。现有配置为 16 kHz、单声道、PCM 16 位。修改格式、缓冲或线程时，测实际播放器和耳机上的延迟、断续及停止释放。
- 更换引擎，实现 `SpeechRecognizer` 并在 `CaptionWorker` 接入。引擎自己管理模型及原生句柄。更新模型时核对上游固定版本、SHA-256、许可证、APK 体积和推理延迟。模型记录在 `speech-recognition/src/main/assets/model-packs.json`。每个发布包固定 ID、格式、路径、文件大小、SHA-256、上游版本和许可证。变更权重时分配新包 ID，避免覆盖仍在使用的版本。
- 在 `MainScreen` 的字幕、模型、设置页面放置相应控件，沿用 Material 3 主题和系统动态色。新增设置时，沿用 `CaptionSettings` 保存偏好，更新预览和运行中的应用路径。验证触控、键盘操作、重新打开和运行中更新。用平板横竖屏验证初次布局，避免靠布局回调修改 padding 触发第二次测量。删除功能时一并检查入口、资源、清单、偏好键、模块依赖、测试和使用说明，兼容仍需读取的旧偏好。
- Lite、Standard、Full 共用 Gradle 产出的 APK。发版时 `scripts/package-edition.py` 在签名前组装所需的模型 ZIP。`ModelLibrary` 根据 APK 内容和已导入模型确定选项，在首次启用内置模型时按需解包。模型 ZIP 由 `scripts/package-models.py` 构建，三个版本都支持通过系统文件选择器导入和切换。`ModelPackStore` 只写入目录登记的文件，校验成功后原子安装。旋转界面、进程中断、重新导入及覆盖安装时，检查原有配置和模型仍可用。
- 保持改动集中在承担职责的模块。已有接口能表达的功能沿用其实现。新增模块时说明它的职责和依赖方向，并一起更新本指南。

## aislop删除规则

- 逐项检查标题、副标题、按钮、提示和空状态。保留能帮助用户定位功能、做决定、完成操作或了解当前状态的文字。删除重复介绍、宣传语和从所在页面已经能看出的用途说明，例如「为平板上播放的英语视频生成字幕」。
- 权限和故障提示出现在用户需要采取行动时，并写明具体操作。删除常驻的原理或隐私说明，例如「系统会提示录音，全程在平板识别」。使用说明和隐私文档继续记录相关事实。
- 按钮用简短动词说明点击后会做什么。前置条件未满足时提供下一步，例如无可用模型时显示「添加模型」，直接打开可下载或导入模型的页面。检查处理中、空白和错误状态，确保有明确的反馈和恢复入口。
- 检查中文和英文资源，删除过时文案资源。用户提出的新 de-aislop 规则追加到本节，并同步检查受影响的界面。

## 生命周期与兼容性

`MainActivity` 获取系统许可，`CaptionService` 持有本次会话并在主线程管理通知、悬浮窗和会话状态。`CaptionWorker` 在后台线程加载模型、打开音频源及运行识别，使用资源作用域关闭采集和识别器。采集线程与识别线程分离，短时积压进入有界队列，满时优先处理当前播放。系统撤回投影或用户点击停止时，服务退出并释放投影。测试连续启停和撤权后的新会话，避免旧线程向新窗口发布字幕。

应用采集的是系统允许的播放流。添加采集、存储或网络能力前，以用户需求为准并更新权限与隐私说明。保留当前应用标识、设置键和设备支持范围，除非变更明确要求迁移或缩小兼容范围。依赖版本、最低及目标 API、SDK Build Tools 版本集中在 `gradle/libs.versions.toml`。

## 验证与发版

- 常规改动运行 `./gradlew :caption-core:test :speech-recognition:testDebugUnitTest :app:lintDebug :app:assembleDebug`。改动发布构建时再运行 `:speech-recognition:testReleaseUnitTest :app:lintRelease :app:assembleRelease`。
- 改动采集、识别或悬浮窗时，使用允许采集的英语播放器，检查切换应用、耳机播放、临时字幕、长时间静音、停止和系统撤权。变更模型时比较同一段媒体 PCM，记录词错误率、首字与定稿延迟、平均推理速度、峰值内存和持续播放是否积压。说明哪些结论来自自动测试、模拟器和真机。
- 发版修改 `gradle.properties` 的 `appVersionName` 和 `appVersionCode`。标签应为 `v<appVersionName>`，版本码要大于已有发布版本。按 [发版说明](docs/github-release.md) 配置仓库和签名。GitHub 操作仅使用当前项目仓库的授权。正式私钥和密码由仓库维护者保管，通过仓库 Secrets 提供给发版任务。
