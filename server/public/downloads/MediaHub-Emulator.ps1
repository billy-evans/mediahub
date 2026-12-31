<#
.SYNOPSIS
  MediaHub 1-Click Windows Android & Google TV Emulator Hub
.DESCRIPTION
  Auto-configures portable Java 17 (if missing), Android SDK command-line tools,
  Google TV (x86_64) and Android Phone (Play Store x86_64) AVDs under
  %LOCALAPPDATA%\MediaHubEmulator, downloads SHA-256 verified MediaHub APKs from
  your MediaHub server (LAN, Tailscale, or Public HTTPS), installs them via adb,
  and auto-launches MediaHub with full laptop keyboard D-pad navigation.
.PARAMETER ServerUrl
  Base URL of your MediaHub server (e.g. https://direct.mediahub.example.com or http://100.x.y.z:3000).
#>
param(
  [string]$ServerUrl = ""
)

$ErrorActionPreference = "Stop"
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$RootDir     = Join-Path $env:LOCALAPPDATA "MediaHubEmulator"
$SdkDir      = Join-Path $RootDir "sdk"
$JdkDir      = Join-Path $RootDir "jdk17"
$CmdToolsDir = Join-Path $SdkDir "cmdline-tools\latest"
$ApkCacheDir = Join-Path $RootDir "apks"
$AvdHome     = Join-Path $RootDir "avd"
$ConfigFile  = Join-Path $RootDir "config.json"

$CmdToolsZipUrl = "https://dl.google.com/android/repository/commandlinetools-win-11076708_latest.zip"
$Jdk17ZipUrl    = "https://api.adoptium.net/v3/binary/latest/17/ga/windows/x64/jdk/hotspot/normal/eclipse"
$TvImage        = "system-images;android-36;google-tv;x86_64"
$PhoneImage     = "system-images;android-36;google_apis_playstore;x86_64"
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

function Test-Java17Available {
  param([string]$JavaExe)
  if (-not $JavaExe -or -not (Test-Path $JavaExe)) { return $false }
  try {
    $verOut = (& $JavaExe -version 2>&1 | Out-String)
    if ($verOut -match 'version\s+"(\d+)') {
      return ([int]$Matches[1] -ge 17)
    }
  } catch {}
  return $false
}

function Ensure-Java17 {
  # 1. Check portable JDK already downloaded
  $portableBin = Get-ChildItem -Path $JdkDir -Filter "java.exe" -Recurse -ErrorAction SilentlyContinue | Select-Object -First 1
  if ($portableBin -and (Test-Java17Available $portableBin.FullName)) {
    $homeDir = Split-Path (Split-Path $portableBin.FullName -Parent) -Parent
    $env:JAVA_HOME = $homeDir
    $env:PATH = "$(Join-Path $homeDir 'bin');$env:PATH"
    Write-Ok "Using portable Java 17 ($homeDir)."
    return
  }

  # 2. Check existing JAVA_HOME, PATH, or Android Studio bundled JBR
  $candidates = @()
  if ($env:JAVA_HOME) { $candidates += (Join-Path $env:JAVA_HOME "bin\java.exe") }
  $cmdJava = Get-Command java -ErrorAction SilentlyContinue
  if ($cmdJava) { $candidates += $cmdJava.Source }
  $candidates += @(
    "C:\Program Files\Android\Android Studio\jbr\bin\java.exe",
    "C:\Program Files\Eclipse Adoptium\jdk-17\bin\java.exe"
  )
  foreach ($cand in $candidates) {
    if (Test-Java17Available $cand) {
      $homeDir = Split-Path (Split-Path $cand -Parent) -Parent
      $env:JAVA_HOME = $homeDir
      Write-Ok "Found Java 17+ ($homeDir)."
      return
    }
  }

  # 3. Download portable Eclipse Temurin JDK 17 (no admin rights required)
  Write-Step "Downloading portable Java 17 (required by Android SDK tools)..."
  $zipPath = Join-Path $RootDir "jdk17.zip"
  if (Test-Path $JdkDir) { Remove-Item -Recurse -Force $JdkDir }
  New-Item -ItemType Directory -Force -Path $JdkDir | Out-Null
  Invoke-WebRequest -Uri $Jdk17ZipUrl -OutFile $zipPath -UseBasicParsing
  Expand-Archive -Path $zipPath -DestinationPath $JdkDir -Force
  Remove-Item -Force $zipPath -ErrorAction SilentlyContinue

  $portableBin = Get-ChildItem -Path $JdkDir -Filter "java.exe" -Recurse -ErrorAction SilentlyContinue | Select-Object -First 1
  if (-not $portableBin) {
    throw "Failed to locate java.exe after extracting portable JDK 17."
  }
  $homeDir = Split-Path (Split-Path $portableBin.FullName -Parent) -Parent
  $env:JAVA_HOME = $homeDir
  $env:PATH = "$(Join-Path $homeDir 'bin');$env:PATH"
  Write-Ok "Installed portable Java 17 into $homeDir"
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
    Write-Host "Example: https://direct.mediahub.example.com" -ForegroundColor DarkGray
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
  $yesInput = ("y`n" * 40)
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

function Configure-AvdHardware {
  param([string]$AvdName)
  $cfgPath = Join-Path $AvdHome "$AvdName.avd\config.ini"
  if (-not (Test-Path $cfgPath)) { return }
  $lines = Get-Content -Path $cfgPath -ErrorAction SilentlyContinue
  $settings = @{
    "hw.keyboard"  = "yes"
    "hw.dPad"      = "yes"
    "hw.gpu.enabled" = "yes"
    "hw.ramSize"   = "2048"
  }
  $out = @()
  $seen = @{}
  foreach ($line in $lines) {
    $matched = $false
    foreach ($k in $settings.Keys) {
      if ($line -match "^$([regex]::Escape($k))\s*=") {
        $out += "$k=$($settings[$k])"
        $seen[$k] = $true
        $matched = $true
        break
      }
    }
    if (-not $matched) { $out += $line }
  }
  foreach ($k in $settings.Keys) {
    if (-not $seen.ContainsKey($k)) { $out += "$k=$($settings[$k])" }
  }
  Set-Content -Path $cfgPath -Value $out -Encoding ASCII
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
    Configure-AvdHardware -AvdName $AvdName
    Write-Ok "AVD '$AvdName' already exists."
    return
  }

  Write-Step "Installing Google system image ($SystemImage) — first run downloads ~1.2 GB..."
  Invoke-SdkManager @($SystemImage)

  Write-Step "Creating AVD '$AvdName' ($DeviceProfile)..."
  "no" | & $avdManager create avd --force --name $AvdName --package $SystemImage --device $DeviceProfile
  Configure-AvdHardware -AvdName $AvdName
  Write-Ok "Created AVD '$AvdName' with laptop keyboard D-pad navigation enabled."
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
  Write-Step "Waiting for Google TV / Android emulator to finish booting..."
  & $adb wait-for-device | Out-Null
  for ($i = 0; $i -lt 120; $i++) {
    $booted = ((& $adb shell getprop sys.boot_completed 2>$null) | Out-String).Trim()
    if ($booted -eq "1") {
      Write-Ok "Emulator booted."
      return
    }
    Start-Sleep -Seconds 2
  }
  Write-Warn "Boot wait timed out — attempting APK install anyway."
}

function Launch-InstalledMediaHubApp {
  param([string]$Hint)
  $adb = Join-Path $SdkDir "platform-tools\adb.exe"
  try {
    $pkgs = (& $adb shell pm list packages 2>$null) | ForEach-Object { ($_ -replace '^package:', '').Trim() }
    $target = $pkgs | Where-Object { $_ -like "*$Hint*" } | Select-Object -First 1
    if ($target) {
      Write-Step "Launching $target ..."
      & $adb shell monkey -p $target -c android.intent.category.LEANBACK_LAUNCHER 1 2>$null | Out-Null
      if ($LASTEXITCODE -ne 0) {
        & $adb shell monkey -p $target 1 2>$null | Out-Null
      }
      Write-Ok "Launched $target on emulator."
    }
  } catch {}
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
    [string[]]$Channels,
    [string]$LaunchHint
  )
  Ensure-Java17
  Ensure-CommandLineTools
  Ensure-BaseSdk
  Ensure-Avd -AvdName $AvdName -SystemImage $SystemImage -DeviceProfile $DeviceProfile

  $emu = Join-Path $SdkDir "emulator\emulator.exe"
  Write-Step "Launching emulator '$AvdName' (Tip: Arrow keys = D-Pad, Enter = OK, Esc/Backspace = Back)..."
  Start-Process -FilePath $emu -ArgumentList @("-avd", $AvdName, "-gpu", "auto", "-no-snapshot-load")
  Wait-ForEmulatorBoot
  Install-Channels -BaseUrl $BaseUrl -Channels $Channels
  if ($LaunchHint) { Launch-InstalledMediaHubApp -Hint $LaunchHint }
  Write-Host "`nAll set! '$AvdName' is running with the latest MediaHub apps." -ForegroundColor Green
}

Write-Host "=====================================================" -ForegroundColor Red
Write-Host "   MediaHub 1-Click Windows Android / Google TV Hub" -ForegroundColor White
Write-Host "=====================================================" -ForegroundColor Red

$ActiveServer = Resolve-ServerUrl -InputUrl $ServerUrl
Write-Ok "Using MediaHub Server: $ActiveServer"

Write-Host ""
Write-Host "Choose an action:" -ForegroundColor White
Write-Host "  1) Launch Google TV Emulator (1080p Google TV + MediaHub TV APK)"
Write-Host "  2) Launch Android Phone Emulator (Pixel 7 + MediaHub Android APK)"
Write-Host "  3) Update All MediaHub APKs on Running Emulator"
Write-Host ""
$choice = (Read-Host "Select [1-3]").Trim()

switch ($choice) {
  "1" {
    Start-MediaHubEmulator -AvdName $TvAvdName -SystemImage $TvImage -DeviceProfile "tv_1080p" -BaseUrl $ActiveServer -Channels @("tv") -LaunchHint "mediahubtv"
  }
  "2" {
    Start-MediaHubEmulator -AvdName $PhoneAvdName -SystemImage $PhoneImage -DeviceProfile "pixel_7" -BaseUrl $ActiveServer -Channels @("mobile-cinema", "mobile") -LaunchHint "mediahubmobile"
  }
  "3" {
    Ensure-Java17
    Ensure-CommandLineTools
    Ensure-BaseSdk
    $adb = Join-Path $SdkDir "platform-tools\adb.exe"
    $devices = (& $adb devices 2>$null) | Where-Object { $_ -match '\tdevice$' }
    if (-not $devices) {
      throw "No running Android emulator detected. Launch option 1 or 2 first."
    }
    Write-Step "Updating all available MediaHub APKs on running emulator..."
    Install-Channels -BaseUrl $ActiveServer -Channels @("tv", "mobile-cinema", "mobile")
    Write-Host "`nUpdate complete!" -ForegroundColor Green
  }
  default {
    Write-Warn "No valid option selected. Exiting."
  }
}
