param(
    [string]$Server = "192.168.1.8",
    [string]$KeyPath = "$env:USERPROFILE\.ssh\study_vm7",
    [string]$RemoteDir = "/opt/study-weather-grid",
    [switch]$SkipBuild
)

$ErrorActionPreference = "Stop"
$projectRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$staging = Join-Path $env:TEMP ("weather-grid-release-" + [guid]::NewGuid().ToString("N"))
$archive = Join-Path $env:TEMP "study-weather-grid-release.tar.gz"
$remoteArchive = "/tmp/study-weather-grid-release.tar.gz"

if (-not (Test-Path -LiteralPath $KeyPath)) {
    throw "SSH key not found: $KeyPath"
}

try {
    New-Item -ItemType Directory -Path $staging | Out-Null
    Copy-Item -LiteralPath (Join-Path $projectRoot "Dockerfile") -Destination $staging
    Copy-Item -LiteralPath (Join-Path $projectRoot ".dockerignore") -Destination $staging
    Copy-Item -LiteralPath (Join-Path $projectRoot "pyproject.toml") -Destination $staging
    Copy-Item -LiteralPath (Join-Path $projectRoot "README.md") -Destination $staging
    Copy-Item -LiteralPath (Join-Path $projectRoot "src") -Destination $staging -Recurse
    Copy-Item -LiteralPath (Join-Path $projectRoot "docker-compose.yaml") -Destination $staging
    Get-ChildItem -LiteralPath $staging -Recurse -Directory -Filter "__pycache__" |
        Remove-Item -Recurse -Force

    if (Test-Path -LiteralPath $archive) {
        Remove-Item -LiteralPath $archive -Force
    }
    & tar.exe -czf $archive -C $staging .
    if ($LASTEXITCODE -ne 0) {
        throw "Failed to package the deployment archive"
    }

    $sshArgs = @("-i", $KeyPath, "-o", "BatchMode=yes")
    $target = "root@$Server"
    $mkdirCommand = 'mkdir -p "{0}"' -f $RemoteDir
    & ssh @sshArgs $target $mkdirCommand
    if ($LASTEXITCODE -ne 0) {
        throw "Failed to create the remote directory"
    }
    & scp @sshArgs $archive "${target}:${remoteArchive}"
    if ($LASTEXITCODE -ne 0) {
        throw "Failed to upload the deployment archive"
    }
    $extractCommand = 'tar -xzf "{0}" -C "{1}" && rm -f "{0}"' -f $remoteArchive, $RemoteDir
    & ssh @sshArgs $target $extractCommand
    if ($LASTEXITCODE -ne 0) {
        throw "Failed to extract the deployment archive"
    }

    $composeArgs = if ($SkipBuild) { "up -d" } else { "up -d --build" }
    $upCommand = 'cd "{0}" && docker compose {1}' -f $RemoteDir, $composeArgs
    & ssh @sshArgs $target $upCommand
    if ($LASTEXITCODE -ne 0) {
        throw "Failed to start the service"
    }

    $ready = $false
    for ($i = 0; $i -lt 30; $i++) {
        try {
            $health = Invoke-RestMethod -Uri "http://${Server}:8082/healthz" -TimeoutSec 3
            if ($health.status -eq "ok") {
                $ready = $true
                break
            }
        } catch {
            Start-Sleep -Seconds 2
        }
    }
    if (-not $ready) {
        throw "The service started, but the health check failed"
    }
    Write-Output "Deployment ready: http://${Server}:8082/docs"
} finally {
    if (Test-Path -LiteralPath $staging) {
        Remove-Item -LiteralPath $staging -Recurse -Force
    }
    if (Test-Path -LiteralPath $archive) {
        Remove-Item -LiteralPath $archive -Force
    }
}
