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

$ServletApi = Join-Path $TomcatHome "lib\servlet-api.jar"
$SourceRoot = Join-Path $ProjectRoot "src\main\java"
$FrontendRoot = Join-Path $ProjectRoot "src\main\frontend"
$WebRoot = Join-Path $ProjectRoot "src\main\webapp"
$BuildRoot = Join-Path $ProjectRoot "build\meal-rescue"
$ClassesRoot = Join-Path $BuildRoot "WEB-INF\classes"
$DeployRoot = Join-Path $TomcatHome "webapps\meal-rescue"
$LibRoot = Join-Path $WebRoot "WEB-INF\lib"

if (-not (Test-Path -LiteralPath $ServletApi)) {
    throw "Servlet API not found: $ServletApi"
}

if (Test-Path -LiteralPath $BuildRoot) {
    Remove-Item -LiteralPath $BuildRoot -Recurse -Force
}
New-Item -ItemType Directory -Path $ClassesRoot -Force | Out-Null

Copy-Item -Path (Join-Path $WebRoot "*") -Destination $BuildRoot -Recurse -Force
Copy-Item -Path (Join-Path $FrontendRoot "*") -Destination $BuildRoot -Recurse -Force

$JavaFiles = @(Get-ChildItem -LiteralPath $SourceRoot -Filter "*.java" -Recurse -File)
if ($JavaFiles.Count -eq 0) {
    throw "No Java source files found: $SourceRoot"
}

$LibraryJars = @(Get-ChildItem -LiteralPath $LibRoot -Filter "*.jar" -File)
$ClassPath = @($ServletApi) + @($LibraryJars.FullName)
$ClassPathValue = $ClassPath -join ";"

& javac --release 8 -Xlint:-options -encoding UTF-8 `
    -cp $ClassPathValue -d $ClassesRoot $JavaFiles.FullName
if ($LASTEXITCODE -ne 0) {
    throw "Java compilation failed with exit code $LASTEXITCODE."
}

if (Test-Path -LiteralPath $DeployRoot) {
    Remove-Item -LiteralPath $DeployRoot -Recurse -Force
}
Copy-Item -LiteralPath $BuildRoot -Destination $DeployRoot -Recurse

Write-Host "BUILD OK: $DeployRoot"
