[CmdletBinding()]
param()

$ErrorActionPreference = "Stop"
$ProjectRoot = Split-Path -Parent $PSScriptRoot
$SiblingTomcat = Join-Path (Split-Path $ProjectRoot -Parent) `
    "course-selection-system\tools\tomcat"
$TomcatCandidates = @($env:CATALINA_HOME, $SiblingTomcat)
$TomcatHome = $TomcatCandidates |
    Where-Object { $_ -and (Test-Path -LiteralPath (Join-Path $_ "bin\catalina.bat")) } |
    Select-Object -First 1

if (-not $TomcatHome) {
    throw "Tomcat not found. Set CATALINA_HOME."
}

$StartupBat = Join-Path $TomcatHome "bin\startup.bat"
$AppUrl = "http://localhost:8080/meal-rescue/"

$PortInUse = Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue
if ($PortInUse) {
    try {
        $Response = Invoke-WebRequest -Uri $AppUrl -UseBasicParsing -TimeoutSec 3
        if ($Response.StatusCode -eq 200) {
            Write-Host "Tomcat is already running: $AppUrl"
            exit 0
        }
    } catch {
        throw "Port 8080 is occupied by another application."
    }
}

if (-not $env:JAVA_HOME) {
    $JavaSettings = & $env:ComSpec /d /c "java -XshowSettings:properties -version 2>&1"
    $JavaHomeLine = $JavaSettings | Select-String -Pattern "java.home = " | Select-Object -First 1
    if ($JavaHomeLine) {
        $env:JAVA_HOME = ($JavaHomeLine.ToString() -split "=", 2)[1].Trim()
    }
}
if (-not $env:JAVA_HOME) {
    throw "JAVA_HOME is not set and the JDK path could not be detected."
}

$env:CATALINA_HOME = $TomcatHome
$env:CATALINA_BASE = $TomcatHome
& $StartupBat

$Ready = $false
for ($Attempt = 0; $Attempt -lt 40; $Attempt++) {
    Start-Sleep -Milliseconds 500
    try {
        $Response = Invoke-WebRequest -Uri $AppUrl -UseBasicParsing -TimeoutSec 2
        if ($Response.StatusCode -eq 200) {
            $Ready = $true
            break
        }
    } catch {
        # Tomcat may still be deploying the application.
    }
}

if (-not $Ready) {
    throw "Tomcat did not become ready within 20 seconds. Check Tomcat logs."
}

Write-Host "TOMCAT STARTED: $AppUrl"
