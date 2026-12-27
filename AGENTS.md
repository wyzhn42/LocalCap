# LocalCap 开发指南

## 接续工作

- 仓库为 `wyzhn42/LocalCap`。新任务请在已授权的代理环境或本地 Git 检出中开展。先确认 `git remote -v`、`git status --short --branch` 和用户指定的分支，可用 `git ls-remote origin HEAD` 核对读取权限。GitHub 授权仅限本仓库，凭证通过环境凭证工具配置。
- 以当前分支源码和 [README](README.md)（英文默认）及 [README_ZH](README_ZH.md)（中文）为准。用户指定发版时再按发版说明递增版本并推标签。
- 更新主界面文案或排版时，使用 `python3 scripts/render-hero.py --lang en --out docs/media/tonsentence-hero-en.png`（中文为 `--lang zh --out docs/media/tonsentence-hero.png`）同步重新渲染双语 README 预览图，确保图片语言与对应 README 及 `values/`（英文默认）、`values-zh/`（中文）字符串一致。
- 严禁在文档、代码、测试或提交信息中写入个人设备型号、序列号、本机路径、邮箱或密钥等隐私信息。

## 开发规范

- 使用 JDK 17、Gradle Wrapper 和 `gradle/libs.versions.toml` 指定的 Android SDK。最低 Android 10，应用标识 `com.wz.tscaptions`。兼容已有偏好键、导入模型和正式签名。
- `:app` 管界面、设置、权限、前台服务和通知。主导航与实时页在 `MainScreen`、插件页在 `PluginsPage`、设置与关于页在 `SettingsPage`、浮窗样式预览在 `OverlayStyleSheet`、文件字幕页在 `FileSubtitlePage`、悬浮窗渲染在 `CaptionOverlay`、偏好与默认项在 `CaptionSettings`。实时会话在 `CaptionService`、`CaptionWorker`。批量导出在 `:app` 的 `files/` 包，后台通过 SAF 遍历授权目录，结果交给现有导出服务。
- `:caption-core` 保持 JVM 独立，负责字幕更新、PCM 重采样和 SRT。播放采集在 `:playback-capture`，模型及原生资源在 `:speech-recognition`（引擎配置在 `SherpaEngineConfigs`）。两条识别路径共用 16 kHz 单声道 PCM，原生实例由 `RecognitionSlot` 串行管理。
- 实时采集与识别分线程，队列有上限。跳过积压 PCM 后重建识别流，字幕文本去重后提交主线程。批量文件使用媒体时间戳，逐文件重置识别状态。保持同名输出保护、单文件失败后继续和取消清理。
- 模型目录为 `speech-recognition/src/main/assets/model-packs.json`。变更权重时分配新包 ID，固定上游版本、大小、SHA-256 和许可证。导入沿用 `ModelPackStore` 的校验和原子写入。Lite、Standard、Large 共用代码，内置模型按需解包。原生推理运行时（`sherpa-onnx`、`llama-android`）随 APK 打包（Android 10+ W^X/SELinux 禁止从可写应用数据目录加载执行 `.so`），可下载插件 ZIP 仅包含模型权重与元数据。

## aislop删除规则

- 界面文案用于导航、操作、状态或错误恢复。删掉重复介绍、口号和常驻的原理说明。缺少模型或权限时给出可执行入口。
- 用户可见文案禁用居中点分隔。可导航的状态用 Material 3 卡片，标签与值分行。按钮标明实际动作。使用主题动态色，同步中文和英文资源。

## 调试与验证

- 运行 `./gradlew :caption-core:test :speech-recognition:testReleaseUnitTest :app:lintRelease :app:assembleRelease`。需要装机调试时用 `:app:assembleDebug`，用 `adb logcat -s OfflineCaptions LocalCapAudio LocalCapFiles` 查看采集、队列和导出错误。
- 界面验证平板横竖屏、旋转恢复与无模型入口。改音频时验证实际播放器和耳机、启停、投影撤权和持续播放。延迟按音频到字幕可见计时，区分队列、推理和界面等待，记录素材与测试设备。
- 改文件导出时验证授权目录及子目录、空目录、同名视频和 SRT、坏文件、非零音轨起点及取消。报告主机、模拟器和真机各自验证了什么。

## 发版

- 更新 `gradle.properties` 的版本名和递增版本码，验证目标提交。**用户未明确要求发版或修改版本时，禁止擅自修改 `gradle.properties` 中的版本号。**推送与版本名一致的 `vX.Y.Z` 标签，由 Actions 构建三个 APK 和模型目录中的独立插件 ZIP。APK 签名、所有资产通过校验后，仅上传 APK 与 ZIP；下载表格和 SHA-256 写入 Release 正文。日常开发可使用功能分支，发版后必须清干净非 `main` 分支。发版后核对资产、链接、SHA-256 和原签名证书。
- 写更新日志（`docs/release-notes/vX.Y.Z.md`）时，仅使用英文条目，且每行必须以 `- ` 开头（不加标题或空行，以兼容 `release-assets.py` 校验）。每条严格使用 `- Add/Fix/Improve <short phrase>`（不写实现细节）或 `- Improve Other minor issues`。**仅记录用户可感知的重大功能或布局改动**；单个图标替换、圆角微调、文案/徽章细节等非重大修改**严禁单列条目**，统一归入 `- Improve Other minor issues`。例如：
  `- Add New app name and package ID` / `- Improve Plugin page layout` / `- Improve Other minor issues`。
  - **pre-release** 的更新日志相对于上一个 `pre-release`（或最近的正式版）编写。
  - **正式 release** 的更新日志必须相对于上一个**正式 release**（非 `prerelease`）汇总编写。
  - **发布正式 release 时**，在确认新 release 发布且资产校验通过后，删除之前的所有 `pre-release` Release 记录、对应的 Git tag 以及 `docs/release-notes/` 中对应的 pre-release 日志文件（并同步确认 `README.md` / `README_ZH.md` badge 已移除 `?include_prereleases`）。
- **每次发版必须清干净非 `main` 分支**：每次发版（包括正式 release 与 pre-release）确认发布且资产校验通过后，先确认需要保留的改动与 PR 已合并入 `main`，再删除远端和本地的所有非 `main` 分支，确保仓库仅保留 `main` 分支。
- 界面排版、卡片圆角/交互、图标语义、顶栏滚动标题切换与跨页跳转高亮严格遵循 [UI 设计规范](docs/ui-design-spec.md)，并通过统一的 `AppCards`、`AppIcons` 与 `UiMotion` 调度，禁止在各页面私自拼装不一致的卡片圆角、边框或加载警告图标。
- 签名材料使用现有仓库 Actions Secrets。保持私钥和密码在仓库以外。打包脚本、体积限制和重跑步骤见 [发版说明](docs/github-release.md)。
- 所有 commit message 与 PR 标题/正文均使用英文。
- 检查更新（`UpdateChecker`）与 README release badge 均优先以非 `prerelease` 的正式版本为准，仅在仓库中尚无正式 `release` 时回退到 `pre-release`（如发布首个正式版时，从 `README.md` 与 `README_ZH.md` badge URL 移除 `?include_prereleases`）。

