param(
    [Parameter(Mandatory = $true)]
    [string]$SourceFolder,
    [string]$Repository = "https://github.com/ziyujiang1/Carpet-Crpi-ReplayBot.git",
    [string]$Branch = "main"
)
$ErrorActionPreference = "Stop"
$source = (Resolve-Path $SourceFolder).Path
if (!(Test-Path (Join-Path $source "settings.gradle")) -or !(Test-Path (Join-Path $source "gradlew"))) {
    throw "SourceFolder must be the project root containing settings.gradle and gradlew."
}
$temp = Join-Path $env:TEMP ("crpi-git-push-" + [guid]::NewGuid().ToString("N"))
try {
    git clone $Repository $temp
    if ($LASTEXITCODE -ne 0) { throw "git clone failed. Check repository access and GitHub sign-in." }

    # Copy the source tree into the clone while preserving the existing remote .git history.
    robocopy $source $temp /E /XD .git /XF .git
    if ($LASTEXITCODE -ge 8) { throw "robocopy failed with exit code $LASTEXITCODE." }

    Push-Location $temp
    try {
        git add -A
        git status --short
        git diff --cached --quiet
        if ($LASTEXITCODE -ne 0) {
            git commit -m "Import CRPI Minecraft 26.3 source and release workflow"
            if ($LASTEXITCODE -ne 0) { throw "git commit failed." }
            git push origin $Branch
            if ($LASTEXITCODE -ne 0) { throw "git push failed. Check branch protection or permissions." }
        } else {
            Write-Host "No changes to commit; remote already matches this source."
        }
    } finally { Pop-Location }
    Write-Host "Source push completed. After the Actions build succeeds, create a NEW version tag in the cloned repository:"
    Write-Host "git -C `"$temp`" tag v0.2.0-26.3.1"
    Write-Host "git -C `"$temp`" push origin v0.2.0-26.3.1"
    Write-Host "The temporary clone will be retained at: $temp"
} catch {
    Write-Error $_
    throw
}
