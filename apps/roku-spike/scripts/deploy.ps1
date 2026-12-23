<#
.SYNOPSIS
  Builds the ANALO Roku spike (diagnostic) package and installs it on a Roku in developer mode.

.DESCRIPTION
  Uses Roku's developer-mode web installer (HTTP digest auth, user "rokudev") and the External Control Protocol
  (ECP, port 8060) to launch the dev channel. Nothing is stored: the developer password comes from the
  ROKU_DEV_PASSWORD environment variable or an interactive prompt, never from the repository.
  Written from Roku's documented developer-mode interface; not yet run against a real device by the author.
  -PackagePath installs any zip (default: build/analo-roku-spike.zip). Treat the first run as a test.

.EXAMPLE
  $env:ROKU_IP = "192.168.1.50"; $env:ROKU_DEV_PASSWORD = "secret"; ./scripts/deploy.ps1
  ./scripts/deploy.ps1 -RokuIp 192.168.1.50 -SkipBuild -Launch:$false
#>
[CmdletBinding()]
param(
    [string]$RokuIp = $env:ROKU_IP,
    [switch]$SkipBuild,
    [string]$PackagePath = "",
    [bool]$Launch = $true
)

$ErrorActionPreference = "Stop"
if (-not $RokuIp) { throw "Pass -RokuIp or set ROKU_IP (Settings > Network > About on the Roku)." }
if ($RokuIp -notmatch '^\d{1,3}(\.\d{1,3}){3}$') { throw "RokuIp must be an IPv4 address." }

$password = $env:ROKU_DEV_PASSWORD
if (-not $password) {
    $secure = Read-Host "Roku developer password" -AsSecureString
    $password = [System.Net.NetworkCredential]::new("", $secure).Password
}

$app = Split-Path -Parent $PSScriptRoot
Push-Location $app
try {
    if (-not $SkipBuild) {
        npm run build
        if ($LASTEXITCODE -ne 0) { throw "Build failed." }
    }
    $zip = if ($PackagePath) { $PackagePath } else { Join-Path $app "build/analo-roku-spike.zip" }
    if (-not (Test-Path $zip)) { throw "Package not found: $zip" }

    # curl.exe ships with Windows 10+. -K - reads the credentials from stdin so the password never appears in
    # the process list.
    Write-Host "Installing $zip on $RokuIp ..."
    $config = "user = `"rokudev:$password`""
    $out = $config | curl.exe --silent --show-error --digest -K - `
        -F "mysubmit=Install" -F "archive=@$zip" "http://$RokuIp/plugin_install"
    if ($LASTEXITCODE -ne 0) { throw "Upload failed. Is developer mode on and the IP right?" }
    $out = ($out -join "`n")  # the installer page is several lines; match against all of it
    if ($out -match "Identical to previous version") { Write-Host "Roku reports the package is identical to the installed one." }
    elseif ($out -notmatch "Install Success|Application Received") { throw "The Roku did not confirm the install. Check the password and developer mode." }
    Write-Host "Installed."

    if ($Launch) {
        # dev is the channel id of the sideloaded app.
        Invoke-RestMethod -Method Post -Uri "http://${RokuIp}:8060/launch/dev" | Out-Null
        Write-Host "Launched."
    }
}
finally {
    Pop-Location
    $password = $null
}
