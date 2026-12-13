# Run after "bash build.sh unsigned", or use -Backup with an offline destination.
[CmdletBinding(DefaultParameterSetName='Sign')]
param(
    [Parameter(ParameterSetName='Sign')][switch]$Candidate,
    [Parameter(ParameterSetName='Sign')][string]$InputApk = 'build/aligned.apk',
    [Parameter(ParameterSetName='Backup',Mandatory)][string]$Backup
)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Security
$pin = '138D0015EA0632CBBCF0249B6BC39F7BBFB74166E787FC1A3DFE42A39F168F65'
$ks = Join-Path $PSScriptRoot '.signing/release.p12'
$protected = Join-Path $PSScriptRoot '.signing/password.dpapi'
$tools = Join-Path $PSScriptRoot 'sdk/build-tools/35.0.0'
$signer = Join-Path $tools 'lib/apksigner.jar'
$pending = Join-Path $PSScriptRoot ('.signing/candidate-' + [guid]::NewGuid() + '.apk')
if (!(Test-Path -LiteralPath $ks) -or !(Test-Path -LiteralPath $protected)) {
    throw 'Release key missing. Restore the original signing key. Never generate a replacement automatically.'
}
if ($Backup) {
    if (Test-Path -LiteralPath $Backup) { throw 'Choose a new backup filename.' }
    if (![IO.Path]::IsPathRooted($Backup) -or $Backup -notlike '*.p12') {
        throw 'Provide an absolute destination ending in .p12'
    }
} else {
    $apk = (Resolve-Path -LiteralPath $InputApk).Path
    $v = ConvertFrom-StringData (Get-Content (Join-Path $PSScriptRoot 'version.properties') -Raw -Encoding UTF8)
    $info = & "$tools/aapt2.exe" dump badging $apk
    if ($LASTEXITCODE -ne 0 -or !$info[0].StartsWith("package: name='com.phoneinspect' versionCode='$($v.versionCode)' versionName='$($v.versionName)' ") -or $info -contains 'application-debuggable') {
        throw 'Wrong package/version or debuggable.'
    }
    & "$tools/zipalign.exe" -c -p 4 $apk
    if ($LASTEXITCODE -ne 0) { throw 'APK alignment failed.' }
}
try {
    $env:PI_RELEASE_P12 = [Text.Encoding]::ASCII.GetString(
        [Security.Cryptography.ProtectedData]::Unprotect([IO.File]::ReadAllBytes($protected),$null,'CurrentUser'))
    if ($Backup) {
        # keytool prompts locally for a NEW portable backup password.
        keytool -importkeystore -srckeystore $ks -srcstoretype PKCS12 -srcalias phoneinspect -srcstorepass:env PI_RELEASE_P12 -destkeystore $Backup -deststoretype PKCS12 -destalias phoneinspect
        if ($LASTEXITCODE -ne 0 -or !(Test-Path -LiteralPath $Backup)) { throw 'Backup failed.' }
        Write-Output 'Keep this backup and its new password separately.'
        return
    }
    java -jar $signer sign --ks $ks --ks-key-alias phoneinspect --ks-pass env:PI_RELEASE_P12 --v4-signing-enabled false --out $pending $apk
    if ($LASTEXITCODE -ne 0) { throw 'Signing failed.' }
} finally {
    Remove-Item Env:PI_RELEASE_P12 -ErrorAction SilentlyContinue
}
$report = java -jar $signer verify --print-certs $pending
if ($LASTEXITCODE -ne 0 -or $report -notcontains "Signer #1 certificate SHA-256 digest: $pin") {
    throw 'Signature does not match the pinned release certificate.'
}
$target = Join-Path $PSScriptRoot 'PhoneInspect.apk'
if ($Candidate) {
    $dir = Join-Path $PSScriptRoot '.workbuddy'
    if (!(Test-Path -LiteralPath $dir)) { New-Item -ItemType Directory -Path $dir | Out-Null }
    $target = Join-Path $dir ("PhoneInspect-" + $v.versionName + ".apk")
}
Move-Item -LiteralPath $pending -Destination $target -Force
if (Test-Path -LiteralPath "$target.idsig") { Remove-Item -LiteralPath "$target.idsig" }
$report | Select-Object -First 4
Write-Output "Verified $target"
