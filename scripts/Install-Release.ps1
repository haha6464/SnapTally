#Requires -Version 7.0
[CmdletBinding()]
param([Parameter(Mandatory)][ValidatePattern('^\d+\.\d+\.\d+$')][string]$Version)
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$device = Get-Content -LiteralPath "$root\.local\release-device.json" -Raw | ConvertFrom-Json
$serial = $device.serial
if (!$serial -or !$device.model) { throw 'Missing release device settings' }
$apk = "$root\.local\release\v$Version\SnapTally.apk"
$hash = (Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash
if ((Get-Content -LiteralPath "$apk.sha256" -Raw).Trim() -ne "$hash  SnapTally.apk") {
    throw 'APK checksum mismatch'
}
$tools = Join-Path $env:ANDROID_HOME 'build-tools\34.0.0'
$certificate = 'b6f6942574515e357b736dfd1d552e20756de917946e606e5a1c7fd69ff683ef'
$signers = & "$tools\apksigner.bat" verify --print-certs $apk
if ($LASTEXITCODE -or !($signers -match "^Signer #1 certificate SHA-256 digest: $certificate$")) {
    throw 'Invalid release signature'
}
$manifest = & "$tools\aapt.exe" dump badging $apk
if ($LASTEXITCODE -or ($manifest -match 'application-debuggable') -or
    $manifest[0] -notmatch "^package: name='dev\.snaptally' versionCode='(\d+)' versionName='([^']+)'") {
    throw 'Unexpected APK'
}
$code = [long]$Matches[1]
if ($Matches[2] -ne $Version) { throw 'Wrong release version' }
if ((adb -s $serial get-state) -ne 'device' -or
    (adb -s $serial shell getprop ro.product.model) -ne $device.model) {
    throw 'Release device unavailable or unauthorized'
}
function Get-SnapTallyInstallation {
    $info = (adb -s $serial shell dumpsys package dev.snaptally) -join [Environment]::NewLine
    if ($LASTEXITCODE -or $info -notmatch 'versionCode=(\d+)') { throw 'No existing SnapTally installation' }
    $installedCode = [long]$Matches[1]
    if ($info -notmatch 'versionName=(\S+)') { throw 'Cannot read version' }
    $name = $Matches[1]
    if ($info -notmatch 'firstInstallTime=([^\r\n]+)') { throw 'Cannot read installation time' }
    [pscustomobject]@{ Version = $name; Code = $installedCode; FirstInstalled = $Matches[1].Trim() }
}
$before = Get-SnapTallyInstallation
if ($before.Code -gt $code) { throw 'Refusing downgrade' }
if ($before.Code -lt $code) {
    adb -s $serial install -r $apk
    if ($LASTEXITCODE) { throw 'In-place update failed' }
}
$after = Get-SnapTallyInstallation
if ($after.Version -ne $Version -or $after.Code -ne $code -or $after.FirstInstalled -ne $before.FirstInstalled) {
    throw 'Version or original installation time mismatch'
}
$path = (adb -s $serial shell pm path dev.snaptally | Select-Object -First 1) -replace '^package:', ''
if ($path -notmatch '^/data/app/[\w./=~-]+/base\.apk$') { throw 'Unexpected package path' }
$installed = adb -s $serial shell sha256sum $path
if ($LASTEXITCODE -or $installed -notmatch "^$hash\s") { throw 'Installed APK checksum mismatch' }
Write-Output "Verified $($device.model) $($before.Version) -> $Version (code $code), first installed $($after.FirstInstalled), SHA-256 $hash"
