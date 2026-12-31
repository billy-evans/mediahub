<#
.SYNOPSIS
  MediaHub 1-Click Windows Android Emulator & APK Installer
.DESCRIPTION
  Auto-configures Android SDK command-line tools, Android TV (API 34 Google TV x86_64)
  and Android Phone (API 34 Play Store x86_64) AVDs under %LOCALAPPDATA%\MediaHubEmulator,
  downloads SHA-256 verified MediaHub APKs from your MediaHub server (LAN, Tailscale, or HTTPS),
  and installs/updates them cleanly via adb.
.PARAMETER ServerUrl
  Base URL of your MediaHub server (e.g. https://mediahub.example.com or http://100.x.y.z:3000).
#>
param(
  [string]$ServerUrl = ""
)

$ErrorActionPreference = "Stop"
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$RootDir     = Join-Path $env:LOCALAPPDATA "MediaHubEmulator"
$SdkDir      = Join-Path $RootDir "sdk"
$CmdToolsDir = Join-Path $SdkDir "cmdline-tools\latest"
$ApkCacheDir = Join-Path $RootDir "apks"
$AvdHome     = Join-Path $RootDir "avd"
$ConfigFile  = Join-Path $RootDir "config.json"

$CmdToolsZipUrl = "https://dl.google.com/android/repository/commandlinetools-win-11076708_latest.zip"
$TvImage        = "system-images;android-34;google-tv;x86_64"
$PhoneImage     = "system-images;android-34;google_apis_playstore;x86_64"
$TvAvdName      = "MediaHub_TV"
$PhoneAvdName   = "MediaHub_Phone"

New-Item -ItemType Directory -Force -Path $RootDir, $SdkDir, $ApkCacheDir, $AvdHome | Out-Null

$env:ANDROID_HOME      = $SdkDir
$env:ANDROID_SDK_ROOT  = $SdkDir
$env:ANDROID_AVD_HOME  = $AvdHome

function Write-Step($msg) {
  Write-Host "`n==> $msg" -ForegroundColor Cyan
}

function Write-Ok($msg) {
  Write-Host "  [OK] $msg" -ForegroundColor Green
}

function Write-Warn($msg) {
  Write-Host "  [WARN] $msg" -ForegroundColor Yellow
}

function Resolve-ServerUrl {
  param([string]$InputUrl)
  $url = $InputUrl.Trim()
  if (-not $url -and (Test-Path $ConfigFile)) {
    try {
      $cfg = Get-Content $ConfigFile -Raw | ConvertFrom-Json
      if ($cfg.serverUrl) { $url = [string]$cfg.serverUrl }
    } catch {}
  }
  while (-not ($url -match '^https?://[^/\s]+')) {
    Write-Host ""
    Write-Host "Enter your MediaHub Server URL (LAN, Tailscale, or Public HTTPS)" -ForegroundColor White
    Write-Host "Example: https://mediahub.example.com" -ForegroundColor DarkGray
    $url = (Read-Host "Server URL").Trim()
  }
  $url = $url.TrimEnd("/")
  @{ serverUrl = $url } | ConvertTo-Json | Set-Content -Path $ConfigFile -Encoding UTF8
  return $url
}

function Ensure-CommandLineTools {
  $sdkManager = Join-Path $CmdToolsDir "bin\sdkmanager.bat"
  if (Test-Path $sdkManager) {
    Write-Ok "Android SDK command-line tools already installed."
    return
  }

  Write-Step "Downloading Android SDK command-line tools..."
  $zipPath = Join-Path $RootDir "cmdline-tools.zip"
  $tmpDir  = Join-Path $RootDir "cmdline-tools-extract"
  if (Test-Path $tmpDir) { Remove-Item -Recurse -Force $tmpDir }
  Invoke-WebRequest -Uri $CmdToolsZipUrl -OutFile $zipPath -UseBasicParsing
  Expand-Archive -Path $zipPath -DestinationPath $tmpDir -Force
  Remove-Item -Force $zipPath -ErrorAction SilentlyContinue

  New-Item -ItemType Directory -Force -Path (Split-Path $CmdToolsDir -Parent) | Out-Null
  if (Test-Path $CmdToolsDir) { Remove-Item -Recurse -Force $CmdToolsDir }
  Move-Item -Path (Join-Path $tmpDir "cmdline-tools") -Destination $CmdToolsDir
  Remove-Item -Recurse -Force $tmpDir -ErrorAction SilentlyContinue
  Write-Ok "Installed command-line tools into $CmdToolsDir"
}

function Invoke-SdkManager {
  param([string[]]$Packages)
  $sdkManager = Join-Path $CmdToolsDir "bin\sdkmanager.bat"
  $yesInput = ("y`n" * 30)
  $yesInput | & $sdkManager "--sdk_root=$SdkDir" @Packages
}

function Ensure-BaseSdk {
  $adb = Join-Path $SdkDir "platform-tools\adb.exe"
  $emu = Join-Path $SdkDir "emulator\emulator.exe"
  if ((Test-Path $adb) -and (Test-Path $emu)) {
    Write-Ok "platform-tools & emulator already installed."
    return
  }
  Write-Step "Installing Android platform-tools & emulator..."
  Invoke-SdkManager @("platform-tools", "emulator")
  Write-Ok "Base Android SDK components ready."
}

function Ensure-Avd {
  param(
    [string]$AvdName,
    [string]$SystemImage,
    [string]$DeviceProfile
  )
  $avdManager = Join-Path $CmdToolsDir "bin\avdmanager.bat"
  $existing = & $avdManager list avd -c 2>$null
  if ($existing -contains $AvdName) {
    Write-Ok "AVD '$AvdName' already exists."
    return
  }

  Write-Step "Installing system image ($SystemImage)..."
  Invoke-SdkManager @($SystemImage)

  Write-Step "Creating AVD '$AvdName'..."
  "no" | & $avdManager create avd --force --name $AvdName --package $SystemImage --device $DeviceProfile
  Write-Ok "Created AVD '$AvdName'."
}

function Download-VerifiedApk {
  param(
    [string]$BaseUrl,
    [string]$Channel
  )
  $endpoint = "$BaseUrl/api/updates/download/$Channel"
  $outFile  = Join-Path $ApkCacheDir "mediahub-$Channel.apk"
  Write-Host "  Fetching $endpoint ..." -ForegroundColor Gray

  try {
    $resp = Invoke-WebRequest -Uri $endpoint -OutFile $outFile -PassThru -UseBasicParsing
  } catch {
    $code = $_.Exception.Response.StatusCode.value__
    if ($code -eq 404) {
      Write-Warn "Channel '$Channel' not published on server yet (404) — skipping."
      return $null
    }
    throw "Failed downloading '$Channel' APK: $($_.Exception.Message)"
  }

  $expectedSha = $resp.Headers["X-Checksum-SHA256"]
  if ($expectedSha) {
    if ($expectedSha -is [array]) { $expectedSha = $expectedSha[0] }
    $actualSha = (Get-FileHash -Path $outFile -Algorithm SHA256).Hash.ToLowerInvariant()
    if ($actualSha -ne $expectedSha.Trim().ToLowerInvariant()) {
      Remove-Item -Force $outFile -ErrorAction SilentlyContinue
      throw "SHA-256 mismatch for '$Channel' APK! Expected $expectedSha, got $actualSha."
    }
    Write-Ok "Verified SHA-256 for '$Channel' ($($actualSha.Substring(0,12))...)"
  } else {
    Write-Ok "Downloaded '$Channel' APK."
  }
  return $outFile
}

function Wait-ForEmulatorBoot {
  $adb = Join-Path $SdkDir "platform-tools\adb.exe"
  Write-Step "Waiting for emulator to finish booting..."
  & $adb wait-for-device | Out-Null
  for ($i = 0; $i -lt 90; $i++) {
    $booted = (& $adb shell getprop sys.boot_completed 2>$null).Trim()
    if ($booted -eq "1") {
      Write-Ok "Emulator booted."
      return
    }
    Start-Sleep -Seconds 2
  }
  Write-Warn "Boot wait timed out — attempting APK install anyway."
}

function Install-Channels {
  param(
    [string]$BaseUrl,
    [string[]]$Channels
  )
  $adb = Join-Path $SdkDir "platform-tools\adb.exe"
  foreach ($ch in $Channels) {
    $apk = Download-VerifiedApk -BaseUrl $BaseUrl -Channel $ch
    if ($apk -and (Test-Path $apk)) {
      Write-Host "  Installing $ch via adb install -r ..." -ForegroundColor Gray
      & $adb install -r $apk
      if ($LASTEXITCODE -eq 0) {
        Write-Ok "Installed MediaHub '$ch' APK."
      } else {
        Write-Warn "adb install returned exit code $LASTEXITCODE for '$ch'."
      }
    }
  }
}

function Start-MediaHubEmulator {
  param(
    [string]$AvdName,
    [string]$SystemImage,
    [string]$DeviceProfile,
    [string]$BaseUrl,
    [string[]]$Channels
  )
  Ensure-CommandLineTools
  Ensure-BaseSdk
  Ensure-Avd -AvdName $AvdName -SystemImage $SystemImage -DeviceProfile $DeviceProfile

  $emu = Join-Path $SdkDir "emulator\emulator.exe"
  Write-Step "Launching emulator '$AvdName'..."
  Start-Process -FilePath $emu -ArgumentList @("-avd", $AvdName, "-gpu", "auto", "-no-snapshot-load")
  Wait-ForEmulatorBoot
  Install-Channels -BaseUrl $BaseUrl -Channels $Channels
  Write-Host "`nAll set! '$AvdName' is running with the latest MediaHub apps." -ForegroundColor Green
}

Write-Host "=====================================================" -ForegroundColor Red
Write-Host "   MediaHub 1-Click Windows Android Emulator Hub" -ForegroundColor White
Write-Host "=====================================================" -ForegroundColor Red

$ActiveServer = Resolve-ServerUrl -InputUrl $ServerUrl
Write-Ok "Using MediaHub Server: $ActiveServer"

Write-Host ""
Write-Host "Choose an action:" -ForegroundColor White
Write-Host "  1) Launch Android TV Emulator (Google TV + MediaHub TV APK)"
Write-Host "  2) Launch Android Phone Emulator (Watchtower + Mobile Cinema APKs)"
Write-Host "  3) Update All MediaHub APKs on Running Emulator"
Write-Host ""
$choice = (Read-Host "Select [1-3]").Trim()

switch ($choice) {
  "1" {
    Start-MediaHubEmulator -AvdName $TvAvdName -SystemImage $TvImage -DeviceProfile "tv_1080p" -BaseUrl $ActiveServer -Channels @("tv")
  }
  "2" {
    Start-MediaHubEmulator -AvdName $PhoneAvdName -SystemImage $PhoneImage -DeviceProfile "pixel_7" -BaseUrl $ActiveServer -Channels @("mobile", "mobile-cinema")
  }
  "3" {
    Ensure-CommandLineTools
    Ensure-BaseSdk
    $adb = Join-Path $SdkDir "platform-tools\adb.exe"
    $devices = (& $adb devices 2>$null) | Where-Object { $_ -match '\tdevice$' }
    if (-not $devices) {
      throw "No running Android emulator detected. Launch option 1 or 2 first."
    }
    Write-Step "Updating all available MediaHub APKs on running emulator..."
    Install-Channels -BaseUrl $ActiveServer -Channels @("tv", "mobile", "mobile-cinema")
    Write-Host "`nUpdate complete!" -ForegroundColor Green
  }
  default {
    Write-Warn "No valid option selected. Exiting."
  }
}
