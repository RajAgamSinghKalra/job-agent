#Requires -Version 5.1
<#
.SYNOPSIS
  Local Qwen 3.8 27B inference host for the JobAgent Android app.

  Binds llama-server to 127.0.0.1 only (never LAN/WAN) and keeps
  `adb reverse tcp:8080 tcp:8080` alive so the phone talks over USB.
#>
[CmdletBinding()]
param(
    [int] $Port = 8080,
    [int] $Context = 8192,
    [int] $GpuLayers = 999,
    [string] $ModelPath = "",
    [switch] $SkipModelDownload,
    [switch] $NoMtp,
    [switch] $Thinking
)

$ErrorActionPreference = "Stop"
$Root = Split-Path -Parent $MyInvocation.MyCommand.Path
$BinDir = Join-Path $Root "bin"
$ModelDir = Join-Path $Root "models"
$ServerExe = Join-Path $BinDir "llama-server.exe"
$VulkanTag = "b10453"
$VulkanZipName = "llama-$VulkanTag-bin-win-vulkan-x64.zip"
$VulkanUrl = "https://github.com/ggml-org/llama.cpp/releases/download/$VulkanTag/$VulkanZipName"
$GgufName = "Qwen3.8-27B-UD-Q3_K_XL.gguf"
$GgufUrl = "https://huggingface.co/unsloth/Qwen3.8-27B-GGUF/resolve/main/$GgufName"
$ExpectedGgufBytes = 13441059904

New-Item -ItemType Directory -Force -Path $BinDir, $ModelDir | Out-Null

function Write-Banner([string] $Message) {
    Write-Host ""
    Write-Host "==> $Message" -ForegroundColor Cyan
}

function Find-Adb {
    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $scrcpy = Get-ChildItem "$env:LOCALAPPDATA\Microsoft\WinGet\Packages" -Recurse -Filter "adb.exe" -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($scrcpy) { return $scrcpy.FullName }
    throw "adb.exe not found. Install Android platform-tools (or scrcpy) and reconnect the phone with USB debugging on."
}

function Ensure-VulkanServer {
    if (Test-Path $ServerExe) {
        Write-Host "llama-server: $ServerExe"
        return
    }
    Write-Banner "Downloading llama.cpp $VulkanTag Windows Vulkan build"
    $zip = Join-Path $Root $VulkanZipName
    curl.exe -L --fail --retry 3 -o $zip $VulkanUrl
    if ($LASTEXITCODE -ne 0) { throw "Failed to download $VulkanUrl" }
    Expand-Archive -Path $zip -DestinationPath $BinDir -Force
    if (-not (Test-Path $ServerExe)) { throw "llama-server.exe missing after unzip" }
}

function Resolve-ModelPath {
    if ($ModelPath -and (Test-Path $ModelPath)) { return (Resolve-Path $ModelPath).Path }
    if ($env:JOBAGENT_MODEL -and (Test-Path $env:JOBAGENT_MODEL)) { return (Resolve-Path $env:JOBAGENT_MODEL).Path }
    $default = Join-Path $ModelDir $GgufName
    if (Test-Path $default) {
        $len = (Get-Item $default).Length
        if ($len -ge [int64]($ExpectedGgufBytes * 0.98)) { return $default }
        Write-Host "Partial GGUF ($len bytes) — resuming download." -ForegroundColor Yellow
    }
    if ($SkipModelDownload) {
        throw "Model not found. Place $GgufName in $ModelDir or pass -ModelPath."
    }
    Write-Banner "Downloading $GgufName (~12.5 GB) from Hugging Face"
    Write-Host "This is the real Qwen 3.8 27B open-weight GGUF (Apache 2.0). Resume-safe."
    curl.exe -L --fail --retry 5 -C - -A "JobAgentHost/0.1" -o $default $GgufUrl
    if ($LASTEXITCODE -ne 0) { throw "GGUF download failed" }
    return $default
}

function Start-LlamaServer([string] $Gguf) {
    $llamaArgs = @(
        "-m", $Gguf,
        "--host", "127.0.0.1",
        "--port", "$Port",
        "-c", "$Context",
        "-ngl", "$GpuLayers",
        "-ctk", "q8_0",
        "--flash-attn", "auto",
        "--no-webui",
        "--jinja"
    )
    if ($Thinking) { $llamaArgs += @("--reasoning", "on") } else { $llamaArgs += @("--reasoning", "off") }
    if (-not $NoMtp) { $llamaArgs += @("--spec-type", "draft-mtp", "--spec-draft-n-max", "2", "--parallel", "1") }

    Write-Banner "Starting llama-server (Vulkan, localhost:$Port)"
    Write-Host ("  model:  " + $Gguf)
    Write-Host ("  ctx:    " + $Context)
    Write-Host ("  ngl:    " + $GpuLayers)
    Write-Host "  bind:   127.0.0.1 (not exposed to the network)"
    Write-Host "  llm:    Qwen3.8-27B  transport: USB/ADB  cloud: OFF"

    $p = Start-Process -FilePath $ServerExe -ArgumentList $llamaArgs -WorkingDirectory $BinDir -PassThru -WindowStyle Minimized
    return $p
}

function Wait-Health {
    $deadline = (Get-Date).AddMinutes(8)
    $url = "http://127.0.0.1:$Port/health"
    while ((Get-Date) -lt $deadline) {
        try {
            $r = Invoke-WebRequest -Uri $url -UseBasicParsing -TimeoutSec 3
            if ($r.StatusCode -eq 200) {
                Write-Host "Health: OK ($url)" -ForegroundColor Green
                return
            }
        } catch {
            Start-Sleep -Seconds 2
        }
    }
    throw "llama-server did not become healthy on $url. Check the server window for a load/architecture error."
}

function Maintain-AdbReverse([string] $Adb) {
    Write-Banner "USB tunnel: adb reverse tcp:$Port tcp:$Port"
    Write-Host "Connect the phone over USB with debugging enabled. Wi-Fi is not required for inference."
    $last = ""
    while ($true) {
        try {
            $devices = & $Adb devices 2>$null | Select-Object -Skip 1 | Where-Object { $_ -match "\tdevice$" }
            $state = if ($devices) { ($devices -join "; ") } else { "no device" }
            if ($state -ne $last) {
                Write-Host ("  adb devices: " + $state)
                $last = $state
            }
            if ($devices) {
                & $Adb reverse --remove-all 2>$null | Out-Null
                & $Adb reverse "tcp:$Port" "tcp:$Port" 2>$null | Out-Null
            }
        } catch {
            Write-Host ("  adb reverse failed: " + $_.Exception.Message) -ForegroundColor Yellow
        }
        Start-Sleep -Seconds 5
    }
}

Ensure-VulkanServer
$gguf = Resolve-ModelPath
$adb = Find-Adb
$server = Start-LlamaServer $gguf

try {
    Wait-Health
    Write-Host ""
    Write-Host "Phone endpoint after reverse: http://127.0.0.1:$Port/v1/chat/completions" -ForegroundColor Green
    Write-Host "Ctrl+C stops the host (llama-server is also stopped)."
    Maintain-AdbReverse $adb
} finally {
    if ($server -and -not $server.HasExited) {
        Write-Host "Stopping llama-server pid $($server.Id)"
        Stop-Process -Id $server.Id -Force -ErrorAction SilentlyContinue
    }
}
