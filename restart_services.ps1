$ErrorActionPreference = "SilentlyContinue"

$Root = Split-Path -Parent $MyInvocation.MyCommand.Path
$RunDir = Join-Path $Root ".run"
$LogDir = Join-Path $Root ".run\logs"

New-Item -ItemType Directory -Path $RunDir -Force | Out-Null
New-Item -ItemType Directory -Path $LogDir -Force | Out-Null

function Resolve-EnvValue([string]$name) {
    $processVal = [Environment]::GetEnvironmentVariable($name, "Process")
    if ($processVal) { return $processVal }
    $userVal = [Environment]::GetEnvironmentVariable($name, "User")
    if ($userVal) { return $userVal }
    $machineVal = [Environment]::GetEnvironmentVariable($name, "Machine")
    if ($machineVal) { return $machineVal }
    return $null
}

function Write-Step($msg) {
    Write-Host "==> $msg" -ForegroundColor Cyan
}

function Stop-IfExists([string]$pidFile) {
    if (Test-Path $pidFile) {
        $pidText = Get-Content $pidFile -Raw
        $pidText = $pidText.Trim()
        if ($pidText) {
            $pidNum = 0
            [int]::TryParse($pidText, [ref]$pidNum) | Out-Null
            if ($pidNum -gt 0) {
                Stop-Process -Id $pidNum -Force
            }
        }
        Remove-Item $pidFile -Force
    }
}

function Stop-ByPort([int]$port) {
    $conns = Get-NetTCPConnection -LocalPort $port -State Listen
    if ($conns) {
        $pids = $conns | Select-Object -ExpandProperty OwningProcess -Unique
        foreach ($p in $pids) {
            if ($p -gt 0) {
                Stop-Process -Id $p -Force
            }
        }
    }
}

function Save-Pid([string]$pidFile, [int]$pid) {
    Set-Content -Path $pidFile -Value $pid -Encoding ASCII
}

$resolvedGptKey = Resolve-EnvValue "GPT_LLM_API_KEY"
if (-not $resolvedGptKey) {
    $resolvedGptKey = Resolve-EnvValue "LLM_API_KEY"
}
if (-not $resolvedGptKey) {
    $resolvedGptKey = Resolve-EnvValue "OPENAI_API_KEY"
}
if ($resolvedGptKey) {
    # Ensure child processes inherit a usable GPT key even if current shell env is stale.
    $env:GPT_LLM_API_KEY = $resolvedGptKey
    if (-not (Resolve-EnvValue "LLM_API_KEY")) {
        $env:LLM_API_KEY = $resolvedGptKey
    }
    Write-Step "GPT LLM key loaded for this run."
} else {
    Write-Step "GPT LLM key not found. GPT insights will be optional."
}

$resolvedInsightProvider = Resolve-EnvValue "INSIGHT_LLM_PROVIDER"
if (-not $resolvedInsightProvider) {
    $resolvedInsightProvider = "gpt"
}
$env:INSIGHT_LLM_PROVIDER = $resolvedInsightProvider
Write-Step "Insight provider: $resolvedInsightProvider"

Write-Step "Stopping previous services..."
Stop-IfExists (Join-Path $RunDir "predict_service.pid")
Stop-IfExists (Join-Path $RunDir "backend.pid")
Stop-IfExists (Join-Path $RunDir "frontend.pid")

# Safety stop by ports (default ports in this project)
Stop-ByPort 5000
Stop-ByPort 8080
Stop-ByPort 5173

Write-Step "Starting Python predict service (port 5000)..."
$py = Start-Process `
    -FilePath "python" `
    -ArgumentList "predict_service.py" `
    -WorkingDirectory $Root `
    -WindowStyle Hidden `
    -PassThru `
    -RedirectStandardOutput (Join-Path $LogDir "predict.out.log") `
    -RedirectStandardError (Join-Path $LogDir "predict.err.log")
Save-Pid (Join-Path $RunDir "predict_service.pid") $py.Id

Write-Step "Starting Spring Boot backend (port 8080)..."
$be = Start-Process `
    -FilePath "cmd.exe" `
    -ArgumentList "/c", "mvn -f backend/pom.xml spring-boot:run" `
    -WorkingDirectory $Root `
    -WindowStyle Hidden `
    -PassThru `
    -RedirectStandardOutput (Join-Path $LogDir "backend.out.log") `
    -RedirectStandardError (Join-Path $LogDir "backend.err.log")
Save-Pid (Join-Path $RunDir "backend.pid") $be.Id

Write-Step "Starting frontend dev server (vite)..."
$fe = Start-Process `
    -FilePath "cmd.exe" `
    -ArgumentList "/c", "npm --prefix frontend run dev" `
    -WorkingDirectory $Root `
    -WindowStyle Hidden `
    -PassThru `
    -RedirectStandardOutput (Join-Path $LogDir "frontend.out.log") `
    -RedirectStandardError (Join-Path $LogDir "frontend.err.log")
Save-Pid (Join-Path $RunDir "frontend.pid") $fe.Id

Write-Step "Waiting a few seconds for startup..."
Start-Sleep -Seconds 6

function Check-Port([int]$port) {
    $ok = $false
    $conn = Get-NetTCPConnection -LocalPort $port -State Listen
    if ($conn) { $ok = $true }
    return $ok
}

$p5000 = Check-Port 5000
$p8080 = Check-Port 8080
$p5173 = Check-Port 5173

Write-Host ""
Write-Host "Restart finished." -ForegroundColor Green
Write-Host "predict_service PID: $($py.Id) | port 5000: $p5000"
Write-Host "backend PID:         $($be.Id) | port 8080: $p8080"
Write-Host "frontend PID:        $($fe.Id) | port 5173: $p5173"
Write-Host ""
Write-Host "Logs:"
Write-Host "  $LogDir\predict.out.log"
Write-Host "  $LogDir\predict.err.log"
Write-Host "  $LogDir\backend.out.log"
Write-Host "  $LogDir\backend.err.log"
Write-Host "  $LogDir\frontend.out.log"
Write-Host "  $LogDir\frontend.err.log"
