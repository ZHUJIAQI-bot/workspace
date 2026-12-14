[CmdletBinding()]
param()

$ErrorActionPreference = "Stop"
$BaseUrl = "http://localhost:8080/meal-rescue"

function Invoke-Api {
    param([string]$Method, [string]$Path, $Body = $null, $Session = $null)
    $params = @{
        Uri = "$BaseUrl$Path"
        Method = $Method
        UseBasicParsing = $true
        TimeoutSec = 10
    }
    if ($null -ne $Session) { $params.WebSession = $Session }
    if ($null -ne $Body) {
        $params.ContentType = "application/json"
        $params.Body = ($Body | ConvertTo-Json -Compress)
    }
    try {
        $response = Invoke-WebRequest @params
        $json = if ($response.Content) { $response.Content | ConvertFrom-Json } else { $null }
        return [PSCustomObject]@{ Status = [int]$response.StatusCode; Json = $json }
    } catch {
        $webResponse = $_.Exception.Response
        if ($null -eq $webResponse) { throw }
        $content = $_.ErrorDetails.Message
        $json = if ($content) { $content | ConvertFrom-Json } else { $null }
        return [PSCustomObject]@{ Status = [int]$webResponse.StatusCode; Json = $json }
    }
}

function Assert-Equal {
    param([string]$Name, $Actual, $Expected)
    if ($Actual -ne $Expected) { throw "FAILED: $Name expected '$Expected', got '$Actual'." }
    Write-Host "PASS: $Name"
}

function New-Session {
    return New-Object Microsoft.PowerShell.Commands.WebRequestSession
}

function Login {
    param([string]$Username, $Session)
    return Invoke-Api -Method POST -Path "/api/sessions" `
        -Body @{ username = $Username; password = "123456" } -Session $Session
}

& (Join-Path $PSScriptRoot "build.ps1")
& (Join-Path $PSScriptRoot "run-tomcat.ps1")

$page = Invoke-WebRequest -Uri "$BaseUrl/" -UseBasicParsing -TimeoutSec 10
Assert-Equal "Frontend page loads" $page.StatusCode 200

$anonymous = Invoke-Api -Method GET -Path "/api/offers"
Assert-Equal "Anonymous offer query is rejected" $anonymous.Status 401

$student1 = New-Session
$student2 = New-Session
$merchant = New-Session
$admin = New-Session
Assert-Equal "Student 1 login" (Login "student" $student1).Status 201
Assert-Equal "Student 2 login" (Login "student2" $student2).Status 201
Assert-Equal "Merchant login" (Login "merchant" $merchant).Status 201
Assert-Equal "Admin login" (Login "admin" $admin).Status 201

$offers = Invoke-Api -Method GET -Path "/api/offers?campus=%E5%8C%97%E6%A0%A1%E5%8C%BA&maxWalk=30&diet=" -Session $student1
Assert-Equal "Recommended offers use GET" $offers.Status 200
if ($offers.Json.items.Count -lt 1) { throw "FAILED: No seeded offers returned." }

$forbiddenOffer = Invoke-Api -Method POST -Path "/api/offers" `
    -Body @{ title = "forbidden"; quantity = 1 } -Session $student1
Assert-Equal "Student cannot publish offers" $forbiddenOffer.Status 403

$title = "并发测试餐-" + (Get-Date -Format "HHmmss")
$start = (Get-Date).AddMinutes(10).ToString("yyyy-MM-ddTHH:mm")
$deadline = (Get-Date).AddHours(2).ToString("yyyy-MM-ddTHH:mm")
$created = Invoke-Api -Method POST -Path "/api/offers" `
    -Body @{ title = $title; description = "自动测试"; quantity = 1; dietaryTags = "轻食"; pickupStart = $start; pickupDeadline = $deadline } `
    -Session $merchant
Assert-Equal "Merchant creates offer" $created.Status 201
$offerId = $created.Json.id

$reserve1 = Invoke-Api -Method POST -Path "/api/reservations" `
    -Body @{ offerId = $offerId; waitlist = $false } -Session $student1
Assert-Equal "Last portion reserved" $reserve1.Status 201
$firstCode = $reserve1.Json.pickupCode

$reserve2 = Invoke-Api -Method POST -Path "/api/reservations" `
    -Body @{ offerId = $offerId; waitlist = $true } -Session $student2
Assert-Equal "Second student joins waitlist" $reserve2.Status 202
Assert-Equal "Waitlist response code" $reserve2.Json.code "WAITLISTED"

$reservation1 = Invoke-Api -Method GET -Path "/api/reservations" -Session $student1
$reservationId = $reservation1.Json.items[0].id
Assert-Equal "Student cancels reservation" (Invoke-Api -Method DELETE -Path "/api/reservations/$reservationId" -Session $student1).Status 204

Start-Sleep -Milliseconds 700
$reservation2 = Invoke-Api -Method GET -Path "/api/reservations" -Session $student2
$promoted = $reservation2.Json.items | Where-Object { $_.status -eq "HELD" } | Select-Object -First 1
if ($null -eq $promoted) { throw "FAILED: Waitlisted student was not promoted." }
Write-Host "PASS: Waitlisted student received the released portion"

$redeem = Invoke-Api -Method POST -Path "/api/redemptions" `
    -Body @{ code = $promoted.pickupCode } -Session $merchant
Assert-Equal "Merchant redeems pickup code" $redeem.Status 200
$redeemAgain = Invoke-Api -Method POST -Path "/api/redemptions" `
    -Body @{ code = $promoted.pickupCode } -Session $merchant
Assert-Equal "Pickup code cannot be reused" $redeemAgain.Status 409

$overview = Invoke-Api -Method GET -Path "/api/admin/overview" -Session $admin
Assert-Equal "Admin overview loads" $overview.Status 200
if ($overview.Json.reservations -lt 1) { throw "FAILED: Admin statistics are empty." }
Write-Host "PASS: Admin statistics available"

Write-Host ""
Write-Host "ALL MEAL RESCUE TESTS PASSED"
Write-Host "URL: $BaseUrl/"
