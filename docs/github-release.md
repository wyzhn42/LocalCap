# GitHub Actions 发版

推送 `vX.Y.Z` 标签后，GitHub 的 Linux runner 检出对应源码，运行字幕核心、识别和应用测试、Android Lint，并编译一份基础 APK。工作流校验上游模型并构建三个可单独下载的 ZIP，再从基础 APK 组装 Lite、Standard 和 Large，分别对齐、签名并验证。最后重新核对 APK 和 ZIP 的 SHA-256，只上传签名 APK 和模型插件 ZIP 到同名 GitHub Release。发布正文有每个文件的大小、用途和直接下载链接，SHA-256 显示在表格下方，不再上传单独的校验文件。GitHub 自行生成的源码归档不属于工作流上传的资产。

发版工作流位于 [release.yml](../.github/workflows/release.yml)。首次推标签前，确认仓库已配置签名，且标签的目标提交包含该工作流和签名脚本。项目维护者推送单个标签即可触发。标签来自一次真实的 Git 推送，GitHub 会为工作流自动提供当前仓库的 `GITHUB_TOKEN`。

## 所需材料

| 材料 | 用途 |
| --- | --- |
| 当前项目的 GitHub 仓库地址，例如 `OWNER/REPO` | 代码和 Release 的存放位置。确认仓库允许 Actions 和 GitHub 托管 runner。私有仓库的下载者需要该仓库的读取权限。 |
| 版本号和递增的版本码 | 写入 `gradle.properties`。例如应用版本名 `0.1.0` 对应标签 `v0.1.0`。之后发版递增 `appVersionCode`。 |
| 一份长期用于这个应用的 Android 正式签名 keystore | 每次安装升级需使用相同应用标识和兼容的签名证书。首个正式版本可由维护者创建密钥，并保存加密备份。 |
| 当前仓库的 Actions Secrets | `ANDROID_KEYSTORE_BASE64` 为 keystore 文件内容的 Base64。另设 `ANDROID_KEYSTORE_PASSWORD`、`ANDROID_KEY_PASSWORD`。在当前仓库的 Settings → Secrets and variables → Actions 写入，避免将材料发送到聊天或提交进 Git。Secrets 单项上限为 48 KB，计算大小时使用 Base64 编码后的值。 |

直接从 GitHub Release 下载 APK 的用户用的是你签署的证书。现有试用 APK 使用调试签名。若平板已安装试用包，首次改用正式签名时，Android 会要求先卸载同包名的试用包，届时应用内设置也会清除。后续正式版沿用同一正式签名，版本码持续递增，就可原地升级。保管好原始 keystore 和密码，GitHub 中的副本供构建使用。[Android 签名和升级](https://developer.android.com/studio/publish/app-signing)

如果这是第一个正式版，可以在自己的电脑上运行 JDK 的 `keytool`，按交互提示设置密码。

```sh
keytool -genkeypair -storetype PKCS12 -keystore offline-captions-release.p12 \
  -alias offline-captions -keyalg RSA -keysize 2048 -validity 10000
```

对 PKCS12 密钥可在两个密码 Secret 中填相同的密码。发版工作流使用固定的密钥别名 `offline-captions`。将 keystore 的 Base64 内容直接写入当前仓库的签名 Secret。

## 当前仓库内的权限

- 工作流只授予当前仓库的 `contents: write`，在同一 runner 组装并发布，省去体积较大的 APK 在任务之间的传输。签名 Secrets 和供 GitHub CLI 使用的 `GH_TOKEN` 分别传给对应步骤。
- 你可以自行提交代码、设置 Secrets 和推标签，此时无需授权代理访问 GitHub。如果以后交给代理提交，GitHub App 或细粒度令牌仅选择这个项目的仓库，并授予提交所需的 `Contents` 读写。若使用细粒度令牌提交 `.github/workflows/`，还需该仓库的 `Workflows` 读写。签名材料由有权限的维护者在仓库设置中录入。
- 能推发布标签的人员也能选择工作流运行的提交。有多位协作者时，可用仓库规则限制谁创建 `v*` 发布标签。

## 发版步骤

维护者可以在自己的电脑上用 Git 和有仓库权限的 GitHub 账号发版。编译工具和签名步骤都由 GitHub 托管 runner 准备，签名使用 GitHub 仓库的 Actions Secrets。使用 GitHub CLI 登录并配置 HTTPS 凭证时，可执行以下命令。

```sh
gh auth login --hostname github.com --git-protocol https --web
gh auth setup-git
gh repo clone wyzhn42/LocalCap
cd LocalCap
```

1. 在 `docs/release-notes/vX.Y.Z.md` 写本版的更新条目，每行一条 `- ` 列表，不加标题或空行（`pre-release` 相对于上一个 `pre-release` 或最近的正式版写，正式 `release` 相对于上一个正式 `release` 汇总写）。发布正文固定为「更新日志 → 下载表格 → SHA-256」，无需手动拼接下载链接。确认版本、更新条目、测试及工作流已经提交，并把提交推到当前仓库。
2. 从发版提交读取 `appVersionName`，确认相应标签尚未使用，再创建并推送。

   ```sh
   release_version=$(sed -n 's/^appVersionName=//p' gradle.properties)
   git tag -a "v$release_version" -m "LocalCap $release_version"
   git push origin "refs/tags/v$release_version"
   ```

3. 到 Actions 查看构建，到 Releases 核对 Lite、Standard、Large APK、插件 ZIP 及发布正文里的下载表格和 SHA-256 校验值。失败时先确认该标签是否已经有 Release 或草稿，检查日志后再重跑。工作流的创建操作会拒绝覆盖已有 Release。发布正式 `release` 并核对通过后，删除之前的所有 `pre-release` Release 记录、对应 Git tag 以及 `docs/release-notes/` 下的对应日志。插件 ZIP 的清单取自模型目录；新增插件必须先登记到应用的同一目录，并随包含该目录的 APK 一起发布。插件页会显示该条目（包括未安装状态），发布流程会自动生成 ZIP 和下载行。也可在目录条目中提供 `releaseDescription` 说明用途。

如果已有标签的发布失败，而修复只涉及工作流调用方式，先把工作流修复推到默认分支，再从该分支启动同一个 Actions 工作流。它会检出原标签并自动测试、签名和发布。

```sh
gh workflow run release.yml --ref main -f release_tag=vX.Y.Z
```

编译采用 Gradle Wrapper、Temurin 17、版本目录指定的 Android SDK 和 Build Tools。基础 APK 编译无需访问模型下载地址。Standard 包含默认的 Nemotron，Large 只内置 Nemotron 和 Whisper；Lite 不内置模型。Qwen 和其他未指定的官方插件只发独立 ZIP。签名后每个资产必须小于 GitHub Release 的 2 GiB 上限。发版后核对签名证书，确保用户可以覆盖安装。

本地可以运行 `./gradlew :caption-core:test :speech-recognition:testReleaseUnitTest :app:lintRelease :app:assembleRelease` 检查构建。签名脚本可在 Linux 上用 Python 3.11+、相同版本的 Android Build Tools 和临时测试密钥验证，文件路径见工作流。

- [GitHub 标签过滤与触发](https://docs.github.com/en/actions/reference/workflows-and-actions/workflow-syntax#onpushbranchestagsbranches-ignoretags-ignore)
- [GitHub Actions 的 GITHUB_TOKEN 权限](https://docs.github.com/en/actions/tutorials/authenticate-with-github_token)
- [仓库 Actions Secrets](https://docs.github.com/en/actions/how-tos/write-workflows/choose-what-workflows-do/use-secrets)
- [GitHub CLI 创建 Release](https://cli.github.com/manual/gh_release_create)

## 验证 ARM64 的 NNAPI 构建

正式发版时，工作流使用 Android NDK r27d，把 Sherpa 2.0.3 的 ARM64 JNI 按 Android API 27 重新编译。其他 ABI、Java 绑定和 ONNX Runtime 保持原样。可用下列命令在 Linux 上复现（需要 CMake 3.31.10、Ninja、Python 3.11+ 和 r27d）：

```sh
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/27.3.13750724"
bash scripts/build-sherpa-nnapi.sh "$PWD/build/sherpa-nnapi"
./gradlew -PsherpaNnapiRepo="$PWD/build/sherpa-nnapi" :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease
```

不传 `sherpaNnapiRepo` 时，本地构建仍使用上游 AAR，硬件开关不可用。启用 NNAPI 只影响下一次 Whisper 识别；Zipformer 初稿及其他模型继续使用 CPU。只有成功推理且查到图分配给 NNAPI 时，状态卡才显示「NNAPI + CPU」。Android 不提供具体加速器名称。打开后如果驱动导致进程异常退出，应用重启时会关闭此选项。
