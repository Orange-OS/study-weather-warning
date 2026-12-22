<#
  One-click release: build jar locally -> upload -> restart container (image is NOT rebuilt).

  Usage (from project root):
    powershell -ExecutionPolicy Bypass -File .\deploy\release.ps1
    powershell -ExecutionPolicy Bypass -File .\deploy\release.ps1 -SkipBuild
    powershell -ExecutionPolicy Bypass -File .\deploy\release.ps1 -Logs 100

  The container mounts ./docker/artifacts/study-weather-warning.jar at /app/app.jar
  and ./logs at /app/logs, so replacing the jar + restarting is enough.
#>
param(
    [switch]$SkipBuild,
    [int]$Logs = 30,
    [string]$HostIp = "192.168.1.8",
    [string]$RemoteDir = "/opt/study-weather-warning",
    [string]$KeyPath = "$env:USERPROFILE\.ssh\study_vm7",
    [string]$JarName = "study-weather-warning-1.0.0.jar"
)

# PS 5.1 会把 ssh/scp 的 stderr 进度信息当成终止错误，这里不全局 Stop，
# 关键步骤各自检查 $LASTEXITCODE 并显式抛错。
$ErrorActionPreference = "Continue"
$root = Split-Path -Parent $PSScriptRoot
$jar = Join-Path $root "study-warning-app\target\$JarName"

function Invoke-Remote([string]$script) {
    $b64 = [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($script))
    $out = (& ssh -i $KeyPath -o BatchMode=yes -o StrictHostKeyChecking=no -o LogLevel=ERROR "root@$HostIp" "echo $b64 | base64 -d | bash" 2>&1) | Out-String
    if ($LASTEXITCODE -ne 0) { throw "remote command failed (exit $LASTEXITCODE): $out" }
    return $out
}

if (-not $SkipBuild) {
    Write-Host "==> mvn package" -ForegroundColor Cyan
    Push-Location $root
    & mvn -B -q -DskipTests clean package
    $code = $LASTEXITCODE
    Pop-Location
    if ($code -ne 0) { throw "mvn package failed" }
}

if (-not (Test-Path $jar)) { throw "jar not found: $jar" }
Write-Host ("==> upload jar ({0:N1} MB)" -f ((Get-Item $jar).Length / 1MB)) -ForegroundColor Cyan

Invoke-Remote "mkdir -p $RemoteDir/docker/artifacts" | Out-Null
Invoke-Remote "mkdir -p $RemoteDir/logs" | Out-Null
& scp -i $KeyPath -o BatchMode=yes -o StrictHostKeyChecking=no -o LogLevel=ERROR $jar "root@${HostIp}:$RemoteDir/docker/artifacts/study-weather-warning.jar"
if ($LASTEXITCODE -ne 0) { throw "scp failed" }

# compose 里定义了 cron/数据源等环境变量，只换 jar 不换 compose 会让新配置不生效
Write-Host "==> upload docker-compose.yaml" -ForegroundColor Cyan
& scp -i $KeyPath -o BatchMode=yes -o StrictHostKeyChecking=no -o LogLevel=ERROR (Join-Path $PSScriptRoot "docker-compose.yaml") "root@${HostIp}:$RemoteDir/docker-compose.yaml"
if ($LASTEXITCODE -ne 0) { throw "scp compose failed" }

Write-Host "==> apply compose (image unchanged)" -ForegroundColor Cyan
$restart = @"
cd $RemoteDir
docker compose up -d weather-warning 2>&1
docker compose restart weather-warning 2>&1
"@
Invoke-Remote $restart

Start-Sleep -Seconds 20
Write-Host "==> status and recent logs" -ForegroundColor Cyan
$report = @"
cd $RemoteDir
docker ps --filter name=study-weather-warning --format '{{.Names}} | {{.Status}}'
echo '--- image id (should not change) ---'
docker inspect study-weather-warning --format 'image={{.Image}}'
echo '--- host log dir ---'
ls -l logs/ 2>/dev/null | tail -5
echo '--- docker logs ---'
docker logs --tail $Logs study-weather-warning 2>&1 | tail -$Logs
"@
Invoke-Remote $report

Write-Host "==> done: http://${HostIp}:8081" -ForegroundColor Green
