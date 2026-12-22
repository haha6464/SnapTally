# SnapTally 发布流程

正式版本从 `master` 发布。版本标签为 `vX.Y.Z`，每次都使用同名 APK 和校验文件，保证 README 的最新版下载链接持续可用。

1. 更新 `app/build.gradle` 的 `versionName` 并递增 `versionCode`。设置页从构建配置读取版本。核对变更说明，确认相同标签和 Release 尚不存在。
2. 使用 JDK 17、Android SDK 35、Build Tools 34.0.0 和 PowerShell 7。在模拟器或测试机上运行 `.\gradlew.bat :app:connectedDebugAndroidTest`。调试包的包名带有 `.debug`。
3. 发布者运行 `.\scripts\Build-Release.ps1 -Version X.Y.Z`。脚本执行单元测试、构建、签名和校验，在 `.local/release/vX.Y.Z/` 生成 `SnapTally.apk` 和 `SnapTally.apk.sha256`。
4. 审核暂存区和安装包，排除密钥、账单、备份、设备截图和测试报告。只提交源码和公开文档，推送至 `master`。以该提交为目标创建 GitHub Release 草稿，填写用户可见的变化、最低系统要求、备份提示和 SHA-256。
5. 上传上述两个文件。核对文件大小和 SHA-256，确认后发布为 Latest。检查标签指向、README 徽章与下载链接，匿名下载最新版并与本地文件比对。保留已经发布的版本，修复时递增版本另发。

6. 公开下载校验通过后，运行 `.\scripts\Install-Release.ps1 -Version X.Y.Z`，通过 ADB 给指定手机覆盖安装同一份正式 APK。核对版本号、首次安装时间和安装包 SHA-256。若手机未连接或未授权，保留发布结果，说明手机尚未更新。设备重新连接后，可重跑同一命令。

## 发布设备

在本机 `.local/release-device.json` 中保存目标设备的 `serial` 和 `model`，分别对应 ADB 序列号及 `ro.product.model`。该文件不提交。脚本只更新匹配设备上已有的正式应用，已是同一版本时只校验。安装失败时保留原应用和数据，不卸载、不清空、不降级。

## 签名资料

官方包使用本机 `$HOME\.android\snaptally-release` 下的 `snaptally.p12`、`signing.lineage` 和 `password.dpapi`。脚本会核对发布证书指纹。私钥和密码不得提交、上传至 Release 或写入日志。

密码文件由当前 Windows 账户保护。重装系统或更换电脑前，请将密钥库和签名沿革文件做离线加密备份，并将解密后的密钥库密码另存到可信密码管理器。仅复制密码文件不足以跨机恢复。换机后使用原密钥库和密码重建本机密码文件，避免重新生成签名。
