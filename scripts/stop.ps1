[CmdletBinding()]
param()

$ErrorActionPreference = "Stop"
$ProjectRoot = Split-Path -Parent $PSScriptRoot
$SiblingTomcat = Join-Path (Split-Path $ProjectRoot -Parent) `
    "course-selection-system\tools\tomcat"
$TomcatCandidates = @($env:CATALINA_HOME, $SiblingTomcat)
$TomcatHome = $TomcatCandidates |
    Where-Object { $_ -and (Test-Path -LiteralPath (Join-Path $_ "bin\shutdown.bat")) } |
    Select-Object -First 1

if (-not $TomcatHome) {
    throw "Tomcat not found. Set CATALINA_HOME."
}

if (-not (Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue)) {
    Write-Host "Tomcat is not running."
    exit 0
}

if (-not $env:JAVA_HOME) {
    $JavaSettings = & $env:ComSpec /d /c "java -XshowSettings:properties -version 2>&1"
    $JavaHomeLine = $JavaSettings | Select-String -Pattern "java.home = " | Select-Object -First 1
    if ($JavaHomeLine) {
        $env:JAVA_HOME = ($JavaHomeLine.ToString() -split "=", 2)[1].Trim()
    }
}

$env:CATALINA_HOME = $TomcatHome
$env:CATALINA_BASE = $TomcatHome
& (Join-Path $TomcatHome "bin\shutdown.bat")

for ($Attempt = 0; $Attempt -lt 20; $Attempt++) {
    Start-Sleep -Milliseconds 500
    if (-not (Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue)) {
        Write-Host "TOMCAT STOPPED"
        exit 0
    }
}

throw "Tomcat did not stop within 10 seconds."
