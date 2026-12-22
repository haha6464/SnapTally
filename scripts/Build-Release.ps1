#Requires -Version 7.0
[CmdletBinding()]
param([Parameter(Mandatory)][ValidatePattern('^\d+\.\d+\.\d+$')][string]$Version)
$ErrorActionPreference = 'Stop'
$dir = Join-Path $HOME '.android\snaptally-release'
$tools = Join-Path $env:ANDROID_HOME 'build-tools\34.0.0'
$signer = Join-Path $tools 'apksigner.bat'
$certificate = 'b6f6942574515e357b736dfd1d552e20756de917946e606e5a1c7fd69ff683ef'
Push-Location (Split-Path $PSScriptRoot -Parent)
try {
    & .\gradlew.bat :app:testDebugUnitTest :app:assembleRelease --console plain
    if ($LASTEXITCODE) { throw 'Release build or tests failed' }
    $folder = 'app\build\outputs\apk\release'
    $metadata = Get-Content "$folder\output-metadata.json" -Raw | ConvertFrom-Json
    if ($metadata.applicationId -ne 'dev.snaptally' -or $metadata.elements.Count -ne 1 -or
        $metadata.elements[0].versionName -ne $Version) { throw 'Unexpected package or version' }
    $out = New-Item -ItemType Directory -Force -Path ".local\release\v$Version"
    $apk = Join-Path $out.FullName 'SnapTally.apk'
    $password = Get-Content "$dir\password.dpapi" -Raw
    try {
        $env:SNAPTALLY_SIGNING_PASSWORD = $password.Trim() | ConvertTo-SecureString | ConvertFrom-SecureString -AsPlainText
        & $signer sign --ks "$dir\snaptally.p12" --ks-key-alias snaptally --ks-pass env:SNAPTALLY_SIGNING_PASSWORD --lineage "$dir\signing.lineage" --rotation-min-sdk-version 28 --v1-signing-enabled false --v2-signing-enabled false --v3-signing-enabled true --v4-signing-enabled false --out $apk "$folder\app-release-unsigned.apk"
        if ($LASTEXITCODE) { throw 'Signing failed' }
    } finally {
        $env:SNAPTALLY_SIGNING_PASSWORD = $null
    }
    $certs = & $signer verify --min-sdk-version 28 --verbose --print-certs $apk
    if ($LASTEXITCODE -or !($certs -match "Signer #1 certificate SHA-256 digest: $certificate")) {
        throw 'Unexpected release certificate or invalid signature'
    }
    $badging = & "$tools\aapt.exe" dump badging $apk
    $code = $metadata.elements[0].versionCode
    if ($LASTEXITCODE -or ($badging -match 'application-debuggable') -or
        !($badging -match "^sdkVersion:'28'") -or
        !$badging[0].StartsWith("package: name='dev.snaptally' versionCode='$code' versionName='$Version'")) {
        throw 'Unexpected app metadata or debuggable APK'
    }
    $digest = (Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash.ToLowerInvariant()
    "$digest  SnapTally.apk" | Set-Content -LiteralPath "$apk.sha256" -Encoding ascii
    Write-Output "$apk  SHA-256 $digest"
} finally {
    Pop-Location
}
