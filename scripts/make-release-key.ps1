# Makes the release signing key for Latest News. Run it once, from the project folder:
#
#   powershell -ExecutionPolicy Bypass -File scripts\make-release-key.ps1
#
# It creates a key in a folder OUTSIDE the project (Documents\LatestNews-signing by
# default), with a long random password, and writes keystore.properties (git-ignored)
# so release builds are signed with it. A copy of keystore.properties is kept next
# to the key. Back up that whole folder: without it you can't update the app.
# The password is never shown.

param(
    [string]$KeyFolder = (Join-Path ([Environment]::GetFolderPath('MyDocuments')) 'LatestNews-signing'),
    [string]$JavaHome = $env:JAVA_HOME
)
$ErrorActionPreference = 'Stop'

$project = Split-Path -Parent $PSScriptRoot
$keystore = Join-Path $KeyFolder 'latest-news-release.jks'
$props = Join-Path $project 'keystore.properties'
$keytool = if ($JavaHome) { Join-Path $JavaHome 'bin\keytool.exe' } else { '' }

if (Test-Path $keystore) {
    Write-Host "A release key already exists at $keystore. Nothing was changed." -ForegroundColor Yellow
    Write-Host "(Never replace it: the phone only accepts updates signed with the same key.)"
    exit 1
}
if (Test-Path $props) {
    Write-Host "keystore.properties already exists in the project. Nothing was changed." -ForegroundColor Yellow
    exit 1
}
if (-not $JavaHome -or -not (Test-Path $keytool)) {
    Write-Host "Can't find keytool. Set JAVA_HOME to your JDK folder, or pass -JavaHome <JDK folder>." -ForegroundColor Red
    exit 1
}

# 32 random letters and digits.
$chars = [char[]]'abcdefghijkmnopqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789'
$bytes = New-Object byte[] 32
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$rng.GetBytes($bytes)
$password = -join ($bytes | ForEach-Object { $chars[$_ % $chars.Length] })

New-Item -ItemType Directory -Force $KeyFolder | Out-Null
# keytool reports progress on stderr, which Windows PowerShell would treat as an error.
$ErrorActionPreference = 'Continue'
& $keytool -genkeypair -keystore $keystore -storetype PKCS12 -alias latestnews `
    -keyalg RSA -keysize 4096 -validity 36500 `
    -storepass $password -keypass $password -dname 'CN=Latest News' 2>&1 | Out-Null
$ErrorActionPreference = 'Stop'
if ($LASTEXITCODE -ne 0 -or -not (Test-Path $keystore)) {
    Write-Host "keytool couldn't make the key." -ForegroundColor Red
    exit 1
}

$text = @"
# Release signing for Latest News. Keep this file private and backed up with the key.
storeFile=$($keystore -replace '\\', '/')
storePassword=$password
keyAlias=latestnews
keyPassword=$password
"@
Set-Content -Path $props -Value $text -Encoding ascii
Copy-Item $props (Join-Path $KeyFolder 'keystore.properties')

Write-Host ""
Write-Host "Release key made." -ForegroundColor Green
Write-Host "  Key and its passwords: $KeyFolder"
Write-Host "  Project settings:      $props (not committed to git)"
Write-Host ""
Write-Host "Back up the folder $KeyFolder now (a USB stick and a cloud drive)." -ForegroundColor Yellow
Write-Host "If it's lost, the app can't be updated: it would have to be uninstalled and set up again."
