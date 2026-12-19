<#
  前端一键发布：构建 dist → 打包 tar.gz → 上传「替换包」→ 解压替换 html/ → reload nginx。
  镜像与容器不重建，只替换静态包。

  用法（在 study-warning-frontend 目录执行）：
    powershell -ExecutionPolicy Bypass -File .\deploy\release.ps1
    powershell -ExecutionPolicy Bypass -File .\deploy\release.ps1 -SkipBuild
    powershell -ExecutionPolicy Bypass -File .\deploy\release.ps1 -KeepOld 5

  远端目录结构（/opt/study-warning-web）：
    docker-compose.yaml      nginx 容器编排（固定镜像）
    nginx/default.conf       站点配置 + /api 反代
    artifacts/web-*.tar.gz   历次上传的包
    html/                    当前生效的静态站点
    html.old-<时间戳>/       替换下来的历史版本（默认保留 3 份）
    logs/                    nginx 日志
#>
param(
    [switch]$SkipBuild,
    [string]$HostIp = "192.168.1.8",
    [string]$RemoteDir = "/opt/study-warning-web",
    [string]$KeyPath = "$env:USERPROFILE\.ssh\study_vm7",
    [int]$KeepOld = 3,
    [int]$HttpPort = 80
)

# 远端输出（含接口 JSON 里的中文）是 UTF-8；Windows PowerShell 5.1 默认按控制台代码页（GBK）解码，
# 会把部署日志里的中文显示成乱码。这里统一按 UTF-8 解码，保证部署日志和校验输出可读。
try {
    [Console]::OutputEncoding = [Text.UTF8Encoding]::new($false)
    $OutputEncoding = [Console]::OutputEncoding
} catch {
    # 非交互宿主可能禁止修改控制台编码，忽略即可，不影响发布流程
}

$ErrorActionPreference = "Continue"
$root = Split-Path -Parent $PSScriptRoot
$npm = "D:\JavaEnvironments\Node\npm.cmd"

function Invoke-Remote([string]$script) {
    $b64 = [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($script))
    # 远端命令自带 2>&1：不把 nginx -t 之类的 stderr 输出留给 PowerShell 当 NativeCommandError，
    # 否则每次都刷一屏「远程命令出错」的假红字，真正的退出码反而要靠 $LASTEXITCODE 才能看清。
    $out = (& ssh -i $KeyPath -o BatchMode=yes -o StrictHostKeyChecking=no -o LogLevel=ERROR "root@$HostIp" "echo $b64 | base64 -d | bash 2>&1" 2>&1) | Out-String
    if ($LASTEXITCODE -ne 0) { throw "remote command failed (exit $LASTEXITCODE): $out" }
    return $out
}

# ── 1. 构建 ────────────────────────────────────────────
if (-not $SkipBuild) {
    Write-Host "==> npm run build" -ForegroundColor Cyan
    Push-Location $root
    & $npm run build
    $code = $LASTEXITCODE
    Pop-Location
    if ($code -ne 0) { throw "vite build failed" }
}

$dist = Join-Path $root "dist"
if (-not (Test-Path (Join-Path $dist "index.html"))) { throw "dist not found: $dist" }

# ── 2. 打包（放在 dist 外层，避免包把自己打进去）────────
$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$pkgDir = Join-Path $root ".pkg"
New-Item -ItemType Directory -Force -Path $pkgDir | Out-Null
$pkgName = "web-$stamp.tar.gz"
$pkg = Join-Path $pkgDir $pkgName
Get-ChildItem $pkgDir -Filter "web-*.tar.gz" -ErrorAction SilentlyContinue | Remove-Item -Force
& tar.exe -czf $pkg -C $dist .
if ($LASTEXITCODE -ne 0) { throw "tar failed" }
Write-Host ("==> package {0} ({1:N0} KB)" -f $pkgName, ((Get-Item $pkg).Length / 1KB)) -ForegroundColor Cyan

# ── 3. 上传编排文件与替换包 ─────────────────────────────
Invoke-Remote "mkdir -p $RemoteDir/{artifacts,logs,nginx,html}" | Out-Null

foreach ($pair in @(
    @{ local = (Join-Path $PSScriptRoot 'docker-compose.yaml'); remote = "$RemoteDir/docker-compose.yaml" },
    @{ local = (Join-Path $PSScriptRoot 'nginx/default.conf'); remote = "$RemoteDir/nginx/default.conf" },
    @{ local = (Join-Path $PSScriptRoot 'apply.sh'); remote = "$RemoteDir/apply.sh" }
)) {
    & scp -i $KeyPath -o BatchMode=yes -o StrictHostKeyChecking=no -o LogLevel=ERROR $pair.local "root@${HostIp}:$($pair.remote)"
    if ($LASTEXITCODE -ne 0) { throw "scp failed: $($pair.local)" }
}

& scp -i $KeyPath -o BatchMode=yes -o StrictHostKeyChecking=no -o LogLevel=ERROR $pkg "root@${HostIp}:$RemoteDir/artifacts/$pkgName"
if ($LASTEXITCODE -ne 0) { throw "scp package failed" }

# ── 4. 替换包 → 解压 → 原子替换 html/ → 起容器/重载 ────────
Write-Host "==> swap html and reload nginx" -ForegroundColor Cyan
# 把远端每一步的回显打出来（解包、版本归档、容器内外包名比对、HTTP 校验都在里面）
# 注意：本文件必须存成 UTF-8 with BOM。Windows PowerShell 5.1 对无 BOM 文件按 GBK 解码，
# 中文注释的字节会被错位吞掉紧随其后的代码行（表现为远程替换静默跳过、脚本却报成功）。
$applyCmd = "cd $RemoteDir && bash apply.sh $RemoteDir $pkgName $KeepOld $HttpPort"
$remote = Invoke-Remote $applyCmd
Write-Host ($remote -replace "`r", "").TrimEnd()

Write-Host "==> done: http://${HostIp}:$HttpPort" -ForegroundColor Green
