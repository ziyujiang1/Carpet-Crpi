# CRPI Minecraft 26.3 — GitHub 上传与自动发布

## 包含内容
- 原始 CRPI 26.3 源码。
- `.github/workflows/build-release.yml`：Java 25 构建两个子模块；推送 `v*` 标签时创建 GitHub Release 并附上两个模组 JAR。
- `PUSH-TO-GITHUB-WINDOWS.ps1`：Windows PowerShell 推送脚本。

## Windows 推送步骤
1. 解压本压缩包。项目根目录是 `CRPI-26.3-source`。
2. 在 PowerShell 中运行（将路径替换为实际解压路径）：

```powershell
Set-ExecutionPolicy -Scope Process Bypass
.\PUSH-TO-GITHUB-WINDOWS.ps1 -SourceFolder "D:\path\to\CRPI-26.3-source"
```

3. 脚本会先克隆目标仓库，再将源码复制进去，保留远端现有 README/LICENSE 和 Git 历史，然后提交并推送到 `main`。按提示完成 GitHub 登录。

## 自动构建和发布
- 推送到 `main`：运行构建并在 Actions 中保存两个模组 JAR。
- 推送新标签 `v*`：构建成功后自动创建 Release 并上传 `crpi-fakeplayer` 与 `crpi-carpet` JAR。
- 仅在确认构建成功、版本号正确后创建新标签；不要重复使用已有标签。

```powershell
git -C "$env:TEMP\crpi-git-push-实际目录名" tag v0.2.0-26.3.1
git -C "$env:TEMP\crpi-git-push-实际目录名" push origin v0.2.0-26.3.1
```

## 验证范围
本包仅加入上传脚本和自动化配置，没有执行 Gradle 编译或 Minecraft 游戏内测试。首次构建结果以 GitHub Actions 日志为准。
