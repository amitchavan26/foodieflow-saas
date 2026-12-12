param(
    [string]$BaseUrl = "http://localhost:8081"
)

Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

# Fail immediately with a clear message if required secrets are missing
$webhookSecret = $env:RAZORPAY_WEBHOOK_SECRET
$adminEmail = $env:E2E_ADMIN_EMAIL
$adminPassword = $env:E2E_ADMIN_PASSWORD

$missing = @()
if ([string]::IsNullOrWhiteSpace($webhookSecret)) { $missing += "RAZORPAY_WEBHOOK_SECRET" }
if ([string]::IsNullOrWhiteSpace($adminEmail)) { $missing += "E2E_ADMIN_EMAIL" }
if ([string]::IsNullOrWhiteSpace($adminPassword)) { $missing += "E2E_ADMIN_PASSWORD" }
if ($missing.Count -gt 0) {
    Write-Error ("Missing required environment variable(s): " + ($missing -join ", "))
    exit 1
}

$apiBase = $BaseUrl.TrimEnd("/") + "/api/v1"
$runTag = [guid]::NewGuid().ToString("N").Substring(0, 8)
$script:XffCounter = 1

function Next-Xff {
    $script:XffCounter++
    return ("10.9.{0}.{1}" -f [math]::Floor($script:XffCounter / 250), ($script:XffCounter % 250 + 1))
}

function New-RuntimePassword {
    return ("P8!" + [guid]::NewGuid().ToString("N").Substring(0, 14) + "aZ9")
}

function Invoke-Api {
    param(
        [string]$Method,
        [string]$Path,
        [string]$Token = "",
        [object]$Body = $null,
        [string]$CookieHeader = "",
        [hashtable]$ExtraHeaders = @{}
    )
    $uri = if ($Path.StartsWith("http")) { $Path } else { $apiBase + $Path }
    $headers = @{ "X-Forwarded-For" = (Next-Xff) }
    if (-not [string]::IsNullOrWhiteSpace($Token)) {
        $headers["Authorization"] = "Bearer $Token"
    }
    if (-not [string]::IsNullOrWhiteSpace($CookieHeader)) {
        $headers["Cookie"] = $CookieHeader
    }
    foreach ($k in $ExtraHeaders.Keys) {
        $headers[$k] = $ExtraHeaders[$k]
    }

    $params = @{
        Uri             = $uri
        Method          = $Method
        Headers         = $headers
        UseBasicParsing = $true
    }
    if ($null -ne $Body) {
        $params["ContentType"] = "application/json"
        $params["Body"] = if ($Body -is [string]) { $Body } else { $Body | ConvertTo-Json -Depth 10 -Compress }
    }

    try {
        $resp = Invoke-WebRequest @params
        $json = $null
        if (-not [string]::IsNullOrWhiteSpace($resp.Content)) {
            try { $json = $resp.Content | ConvertFrom-Json } catch { $json = $null }
        }
        return [PSCustomObject]@{
            Status  = [int]$resp.StatusCode
            Content = $resp.Content
            Json    = $json
            Headers = $resp.Headers
        }
    } catch [System.Net.WebException] {
        $webResp = $_.Exception.Response
        if ($null -eq $webResp) { throw }
        $statusCode = [int]$webResp.StatusCode
        $reader = [System.IO.StreamReader]::new($webResp.GetResponseStream())
        $content = $reader.ReadToEnd()
        $reader.Dispose()
        $json = $null
        if (-not [string]::IsNullOrWhiteSpace($content)) {
            try { $json = $content | ConvertFrom-Json } catch { $json = $null }
        }
        return [PSCustomObject]@{
            Status  = $statusCode
            Content = $content
            Json    = $json
            Headers = $webResp.Headers
        }
    }
}

function Sign-WebhookPayload([string]$payloadJson, [string]$secret) {
    $hmac = [System.Security.Cryptography.HMACSHA256]::new([System.Text.Encoding]::UTF8.GetBytes($secret))
    try {
        $bytes = $hmac.ComputeHash([System.Text.Encoding]::UTF8.GetBytes($payloadJson))
        return ([System.BitConverter]::ToString($bytes)).Replace("-", "").ToLowerInvariant()
    } finally {
        $hmac.Dispose()
    }
}

function Build-OrderPaidWebhook([string]$eventId, [string]$orderId, [string]$rzpOrderId, [string]$paymentId, [long]$amount, [string]$currency) {
    return (@{
        id      = $eventId
        event   = "order.paid"
        payload = @{
            payment = @{
                entity = @{
                    id       = $paymentId
                    amount   = $amount
                    currency = $currency
                    order_id = $rzpOrderId
                }
            }
            order   = @{
                entity = @{
                    id          = $rzpOrderId
                    amount      = $amount
                    amount_paid = $amount
                    currency    = $currency
                    notes       = @{ order_id = $orderId }
                }
            }
        }
    } | ConvertTo-Json -Depth 10 -Compress)
}

function Assert-Step([string]$name, [bool]$condition, [string]$detail) {
    if ($condition) {
        Write-Host ("PASS: {0} ({1})" -f $name, $detail)
    } else {
        Write-Host ("FAIL: {0} ({1})" -f $name, $detail)
        exit 1
    }
}

# 1. Register Customer A, Customer B, Owner A, Owner B, Driver A, Driver B (runtime random passwords)
$pwCustA = New-RuntimePassword
$pwCustB = New-RuntimePassword
$pwOwnA  = New-RuntimePassword
$pwOwnB  = New-RuntimePassword
$pwDrvA  = New-RuntimePassword
$pwDrvB  = New-RuntimePassword

$emCustA = "e2e-ca-$runTag@test.com"
$emCustB = "e2e-cb-$runTag@test.com"
$emOwnA  = "e2e-oa-$runTag@test.com"
$emOwnB  = "e2e-ob-$runTag@test.com"
$emDrvA  = "e2e-da-$runTag@test.com"
$emDrvB  = "e2e-db-$runTag@test.com"

$rCA = Invoke-Api "POST" "/auth/register" "" @{ fullName = "Customer A"; email = $emCustA; password = $pwCustA }
$rCB = Invoke-Api "POST" "/auth/register" "" @{ fullName = "Customer B"; email = $emCustB; password = $pwCustB }
$rOA = Invoke-Api "POST" "/auth/register" "" @{ fullName = "Owner A"; email = $emOwnA; password = $pwOwnA }
$rOB = Invoke-Api "POST" "/auth/register" "" @{ fullName = "Owner B"; email = $emOwnB; password = $pwOwnB }
$rDA = Invoke-Api "POST" "/auth/register" "" @{ fullName = "Driver A"; email = $emDrvA; password = $pwDrvA }
$rDB = Invoke-Api "POST" "/auth/register" "" @{ fullName = "Driver B"; email = $emDrvB; password = $pwDrvB }

Assert-Step "Register runtime users" (
    $rCA.Status -eq 200 -and $rCB.Status -eq 200 -and
    $rOA.Status -eq 200 -and $rOB.Status -eq 200 -and
    $rDA.Status -eq 200 -and $rDB.Status -eq 200
) "statuses=$($rCA.Status),$($rCB.Status),$($rOA.Status),$($rOB.Status),$($rDA.Status),$($rDB.Status)"

$tokCustA = $rCA.Json.token
$tokCustB = $rCB.Json.token
$tokOwnA  = $rOA.Json.token
$tokOwnB  = $rOB.Json.token
$tokDrvA  = $rDA.Json.token
$tokDrvB  = $rDB.Json.token

# Capture Customer A JWT cookie cleanly from Set-Cookie on login for cookie-only negative check
$loginCustA = Invoke-Api "POST" "/auth/login" "" @{ email = $emCustA; password = $pwCustA }
$rawSetCookie = [string]$loginCustA.Headers["Set-Cookie"]
$custACookie = ""
if ($rawSetCookie -match '(JWT=[^;]+)') { $custACookie = $Matches[1] }

# 2. Check /auth/me shows initial CUSTOMER role
$meCA = Invoke-Api "GET" "/auth/me" $tokCustA
$meOA = Invoke-Api "GET" "/auth/me" $tokOwnA
$meDA = Invoke-Api "GET" "/auth/me" $tokDrvA
Assert-Step "Initial /auth/me roles are CUSTOMER" (
    $meCA.Status -eq 200 -and $meCA.Json.role -eq "CUSTOMER" -and
    $meOA.Status -eq 200 -and $meOA.Json.role -eq "CUSTOMER" -and
    $meDA.Status -eq 200 -and $meDA.Json.role -eq "CUSTOMER"
) "caId=$($meCA.Json.id) oaId=$($meOA.Json.id) daId=$($meDA.Json.id)"

# 3. Admin login using env credentials
$loginAdm = Invoke-Api "POST" "/auth/login" "" @{ email = $adminEmail; password = $adminPassword }
Assert-Step "Admin login" ($loginAdm.Status -eq 200 -and $loginAdm.Json.role -eq "ADMIN") "status=$($loginAdm.Status)"
$tokAdmin = $loginAdm.Json.token

# 4. Owner and Driver onboarding
$onbOA = Invoke-Api "POST" "/restaurants/onboard" $tokOwnA @{
    name = "Spice Route Pune $runTag"; description = "Pune test kitchen"; cuisine = "Indian"
    phone = "9876543210"; addressLine = "101 FC Road, Pune"; latitude = 18.5204; longitude = 73.8567
    prepTimeMinutes = 20; deliveryRadiusMeters = 5000
}
$onbOB = Invoke-Api "POST" "/restaurants/onboard" $tokOwnB @{
    name = "Bistro B $runTag"; description = "Second tenant"; cuisine = "Italian"
    phone = "9876543211"; addressLine = "202 Baner Rd, Pune"; latitude = 18.5590; longitude = 73.7868
    prepTimeMinutes = 25; deliveryRadiusMeters = 5000
}
$onbDA = Invoke-Api "POST" "/driver/onboard" $tokDrvA @{ vehicleType = "BIKE"; licenseNumber = "MH12A$runTag" }
$onbDB = Invoke-Api "POST" "/driver/onboard" $tokDrvB @{ vehicleType = "SCOOTER"; licenseNumber = "MH12B$runTag" }
Assert-Step "Owner and driver onboarding" (
    $onbOA.Status -eq 201 -and $onbOA.Json.status -eq "PENDING_APPROVAL" -and
    $onbOB.Status -eq 201 -and $onbOB.Json.status -eq "PENDING_APPROVAL" -and
    $onbDA.Status -eq 201 -and $onbDA.Json.status -eq "PENDING_APPROVAL" -and
    $onbDB.Status -eq 201 -and $onbDB.Json.status -eq "PENDING_APPROVAL"
) "statuses=$($onbOA.Status),$($onbOB.Status),$($onbDA.Status),$($onbDB.Status) restA=$($onbOA.Json.id) restB=$($onbOB.Json.id) drvA=$($onbDA.Json.id) drvB=$($onbDB.Json.id)"

$restAId = $onbOA.Json.id
$restBId = $onbOB.Json.id
$drvAId  = $onbDA.Json.id
$drvBId  = $onbDB.Json.id

# 5. Admin approves owners and drivers
$appOA = Invoke-Api "POST" "/admin/restaurants/$restAId/approve" $tokAdmin
$appOB = Invoke-Api "POST" "/admin/restaurants/$restBId/approve" $tokAdmin
$appDA = Invoke-Api "POST" "/admin/drivers/$drvAId/approve" $tokAdmin
$appDB = Invoke-Api "POST" "/admin/drivers/$drvBId/approve" $tokAdmin
Assert-Step "Admin approves owners and drivers" (
    $appOA.Status -eq 200 -and $appOA.Json.status -eq "ACTIVE" -and
    $appOB.Status -eq 200 -and $appOB.Json.status -eq "ACTIVE" -and
    $appDA.Status -eq 200 -and $appDA.Json.status -eq "OFFLINE" -and
    $appDB.Status -eq 200 -and $appDB.Json.status -eq "OFFLINE"
) "restA=$($appOA.Json.status) drvA=$($appDA.Json.status)"

# 6. /auth/me reflects promoted roles immediately without re-login
$meOAAfter = Invoke-Api "GET" "/auth/me" $tokOwnA
$meDAAfter = Invoke-Api "GET" "/auth/me" $tokDrvA
Assert-Step "Promoted /auth/me roles" (
    $meOAAfter.Status -eq 200 -and $meOAAfter.Json.role -eq "RESTAURANT_OWNER" -and
    $meDAAfter.Status -eq 200 -and $meDAAfter.Json.role -eq "DRIVER"
) "ownerRole=$($meOAAfter.Json.role) driverRole=$($meDAAfter.Json.role)"

# 7. Owner A creates category, menu item (25000 paise), and opening hours
$patchHrs = Invoke-Api "PATCH" "/owner/restaurants/$restAId" $tokOwnA @{
    openingHours = @(@{ dayOfWeek = 1; openTime = "09:00"; closeTime = "22:00"; closed = $false })
}
$catA = Invoke-Api "POST" "/owner/restaurants/$restAId/categories" $tokOwnA @{ name = "Mains"; sortOrder = 1 }
$itemPrice = 25000L
$itemA = Invoke-Api "POST" "/owner/restaurants/$restAId/menu-items" $tokOwnA @{
    name = "Paneer Masala $runTag"; description = "Rich tomato gravy"; priceInCents = $itemPrice; categoryId = $catA.Json.id; isAvailable = $true
}
Assert-Step "Owner A creates hours, category, and menu item" (
    $patchHrs.Status -eq 200 -and @($patchHrs.Json.openingHours).Count -eq 1 -and
    $catA.Status -eq 201 -and $itemA.Status -eq 201
) "statuses=$($patchHrs.Status),$($catA.Status),$($itemA.Status) catId=$($catA.Json.id) itemId=$($itemA.Json.id)"
$itemId = $itemA.Json.id

# 8. Public list & nearby search (Pune vs far-away empty)
$pubDetail = Invoke-Api "GET" "/restaurants/$restAId"
$nearList = Invoke-Api "GET" "/restaurants?lat=18.5204&lng=73.8567&radiusMeters=10000&q=Spice"
$farList = Invoke-Api "GET" "/restaurants?lat=28.6139&lng=77.2090&radiusMeters=5000"
$nearMatches = @($nearList.Json | Where-Object { $_.id -eq $restAId })
Assert-Step "Public detail, Pune search match, and far-away empty" (
    $pubDetail.Status -eq 200 -and
    $nearList.Status -eq 200 -and $nearMatches.Count -eq 1 -and
    $farList.Status -eq 200 -and @($farList.Json).Count -eq 0
) "nearCount=$(@($nearList.Json).Count) farCount=$(@($farList.Json).Count)"

# 9. Customer A creates order with tampered client total (1 paise) - server must ignore and compute 25000
$ordPayload = @{
    deliveryAddress    = "55 Koregaon Park, Pune"
    totalAmountInCents = 1
    items              = @(@{ menuItemId = $itemId; quantity = 1 })
}
$createOrd = Invoke-Api "POST" "/restaurants/$restAId/orders" $tokCustA $ordPayload
Assert-Step "Customer A creates order & tampered client total ignored" (
    ($createOrd.Status -eq 200 -or $createOrd.Status -eq 201) -and
    [long]$createOrd.Json.amount -eq $itemPrice
) "status=$($createOrd.Status) ordId=$($createOrd.Json.orderId) serverAmount=$($createOrd.Json.amount)"
$ordId = $createOrd.Json.orderId
$rzpOrderId = $createOrd.Json.razorpayOrderId

# Create a second PENDING_PAYMENT order for forged-amount & forged-currency webhook negative tests
$ordForgeResp = Invoke-Api "POST" "/restaurants/$restAId/orders" $tokCustA $ordPayload
Assert-Step "Create second order for forged-webhook test" (
    $ordForgeResp.Status -eq 200 -or $ordForgeResp.Status -eq 201
) "status=$($ordForgeResp.Status) ordId=$($ordForgeResp.Json.orderId)"
$ordForgeId = $ordForgeResp.Json.orderId
$rzpForgeId = $ordForgeResp.Json.razorpayOrderId

# 10. Forged amount & forged currency signed webhooks must NOT mark PAID
$forgedAmtBody = Build-OrderPaidWebhook ("evt_amt_" + $runTag) $ordForgeId $rzpForgeId ("pay_amt_" + $runTag) 100 "INR"
$forgedAmtSig = Sign-WebhookPayload $forgedAmtBody $webhookSecret
$forgedAmtRes = Invoke-Api "POST" "/webhooks/razorpay" "" $forgedAmtBody "" @{ "X-Razorpay-Signature" = $forgedAmtSig }

$forgedCurBody = Build-OrderPaidWebhook ("evt_cur_" + $runTag) $ordForgeId $rzpForgeId ("pay_cur_" + $runTag) $itemPrice "USD"
$forgedCurSig = Sign-WebhookPayload $forgedCurBody $webhookSecret
$forgedCurRes = Invoke-Api "POST" "/webhooks/razorpay" "" $forgedCurBody "" @{ "X-Razorpay-Signature" = $forgedCurSig }

$ordForgeAfter = Invoke-Api "GET" "/orders/$ordForgeId" $tokCustA
Assert-Step "Forged amount/currency webhooks do not mark PAID" (
    $forgedAmtRes.Status -eq 200 -and $forgedAmtRes.Content -eq "amount_mismatch" -and
    $forgedCurRes.Status -eq 200 -and $forgedCurRes.Content -eq "currency_mismatch" -and
    $ordForgeAfter.Status -eq 200 -and $ordForgeAfter.Json.status -eq "PENDING_PAYMENT"
) "amt=$($forgedAmtRes.Content) cur=$($forgedCurRes.Content) statusAfter=$($ordForgeAfter.Json.status)"

# 11. Signed order.paid webhook transitions Order 1 to PAID
$paidEvtId = "evt_ok_" + $runTag
$paidPayId = "pay_ok_" + $runTag
$paidBody = Build-OrderPaidWebhook $paidEvtId $ordId $rzpOrderId $paidPayId $itemPrice "INR"
$paidSig = Sign-WebhookPayload $paidBody $webhookSecret
$paidRes = Invoke-Api "POST" "/webhooks/razorpay" "" $paidBody "" @{ "X-Razorpay-Signature" = $paidSig }
$ordAfterPaid = Invoke-Api "GET" "/orders/$ordId" $tokCustA
Assert-Step "Signed order.paid webhook marks order PAID" (
    $paidRes.Status -eq 200 -and $paidRes.Content -eq "ok" -and
    $ordAfterPaid.Status -eq 200 -and $ordAfterPaid.Json.status -eq "PAID"
) "webhook=$($paidRes.Content) orderStatus=$($ordAfterPaid.Json.status)"

# 12. Replayed webhook creates no duplicate notifications
Start-Sleep -Milliseconds 600
$custNotifBeforeReplay = (Invoke-Api "GET" "/notifications?page=0&size=50" $tokCustA).Json.totalElements
$replayRes = Invoke-Api "POST" "/webhooks/razorpay" "" $paidBody "" @{ "X-Razorpay-Signature" = $paidSig }
Start-Sleep -Milliseconds 600
$custNotifAfterReplay = (Invoke-Api "GET" "/notifications?page=0&size=50" $tokCustA).Json.totalElements
Assert-Step "Replayed webhook is duplicate and creates no new rows" (
    $replayRes.Status -eq 200 -and $replayRes.Content -eq "duplicate" -and
    $custNotifAfterReplay -eq $custNotifBeforeReplay
) "replay=$($replayRes.Content) countBefore=$custNotifBeforeReplay countAfter=$custNotifAfterReplay"

# 13. Owner A accept -> preparing -> Driver A online+location -> Owner A ready (dispatches Driver A)
$accRes = Invoke-Api "POST" "/owner/restaurants/$restAId/orders/$ordId/accept" $tokOwnA
$prepRes = Invoke-Api "POST" "/owner/restaurants/$restAId/orders/$ordId/preparing" $tokOwnA
$drvOnline = Invoke-Api "PATCH" "/driver/availability" $tokDrvA @{ online = $true }
$drvLoc = Invoke-Api "POST" "/driver/location" $tokDrvA @{ latitude = 18.5204; longitude = 73.8567 }
$readyRes = Invoke-Api "POST" "/owner/restaurants/$restAId/orders/$ordId/ready" $tokOwnA
Start-Sleep -Seconds 2
$custDelInfo = Invoke-Api "GET" "/orders/$ordId/delivery" $tokCustA
Assert-Step "Owner lifecycle + Driver A online/location + dispatch" (
    $accRes.Status -eq 200 -and $accRes.Json.status -eq "ACCEPTED" -and
    $prepRes.Status -eq 200 -and $prepRes.Json.status -eq "PREPARING" -and
    $drvOnline.Status -eq 200 -and $drvOnline.Json.status -eq "ONLINE" -and
    $drvLoc.Status -eq 200 -and $drvLoc.Json.hasLocation -eq $true -and
    $readyRes.Status -eq 200 -and $readyRes.Json.status -eq "READY" -and
    $custDelInfo.Status -eq 200 -and $custDelInfo.Json.assigned -eq $true
) "deliveryStatus=$($custDelInfo.Json.deliveryStatus) assigned=$($custDelInfo.Json.assigned)"

# 14. Negative cross-driver pickup (Driver B on Driver A's order -> 404), then Driver A pickup -> deliver
$negDrvB = Invoke-Api "POST" "/driver/orders/$ordId/pickup" $tokDrvB
Assert-Step "Negative: Driver B pickup on Driver A's order returns 404" ($negDrvB.Status -eq 404) "status=$($negDrvB.Status)"

$pickRes = Invoke-Api "POST" "/driver/orders/$ordId/pickup" $tokDrvA
$delivRes = Invoke-Api "POST" "/driver/orders/$ordId/deliver" $tokDrvA
Assert-Step "Driver A pickup and deliver" (
    $pickRes.Status -eq 200 -and $pickRes.Json.orderStatus -eq "OUT_FOR_DELIVERY" -and
    $delivRes.Status -eq 200 -and $delivRes.Json.orderStatus -eq "DELIVERED"
) "pickup=$($pickRes.Json.orderStatus) deliver=$($delivRes.Json.orderStatus)"

# 15. Notifications per user (counts and titles)
Start-Sleep -Seconds 2
$nCA = Invoke-Api "GET" "/notifications?page=0&size=50" $tokCustA
$nOA = Invoke-Api "GET" "/notifications?page=0&size=50" $tokOwnA
$nDA = Invoke-Api "GET" "/notifications?page=0&size=50" $tokDrvA
$nCB = Invoke-Api "GET" "/notifications?page=0&size=50" $tokCustB
$titlesCA = ($nCA.Json.content | ForEach-Object { $_.title }) -join "; "
$titlesOA = ($nOA.Json.content | ForEach-Object { $_.title }) -join "; "
$titlesDA = ($nDA.Json.content | ForEach-Object { $_.title }) -join "; "
Assert-Step "Notifications delivered per recipient" (
    $nCA.Json.totalElements -ge 7 -and
    $nOA.Json.totalElements -ge 3 -and
    $nDA.Json.totalElements -ge 2 -and
    $nCB.Json.totalElements -eq 0
) "custA=$($nCA.Json.totalElements) [$titlesCA] | ownerA=$($nOA.Json.totalElements) [$titlesOA] | drvA=$($nDA.Json.totalElements) [$titlesDA] | custB=$($nCB.Json.totalElements)"

# 16. Remaining negative security & tenancy checks
$negNoTok      = Invoke-Api "GET" "/orders/my-orders"
$negCustOwner  = Invoke-Api "GET" "/owner/restaurants/me" $tokCustB
$negCustAdmin  = Invoke-Api "GET" "/admin/metrics" $tokCustB
$negOwnBRest     = Invoke-Api "PATCH" "/owner/restaurants/$restAId" $tokOwnB @{ description = "Hijack" }
$negOwnBOrders    = Invoke-Api "GET" "/owner/restaurants/$restAId/orders" $tokOwnB
$negOwnBOrdMutate = Invoke-Api "POST" "/owner/restaurants/$restAId/orders/$ordId/accept" $tokOwnB
$negCustBOrder    = Invoke-Api "GET" "/orders/$ordId" $tokCustB
$negCookiePost    = Invoke-Api "POST" "/orders/$ordForgeId/cancel" "" @{} $custACookie
$negBadWhSig      = Invoke-Api "POST" "/webhooks/razorpay" "" $paidBody "" @{ "X-Razorpay-Signature" = "0000000000000000" }

Assert-Step "Negative: no token -> 401" ($negNoTok.Status -eq 401) "status=$($negNoTok.Status)"
Assert-Step "Negative: customer on /owner -> 403" ($negCustOwner.Status -eq 403) "status=$($negCustOwner.Status)"
Assert-Step "Negative: customer on /admin -> 403" ($negCustAdmin.Status -eq 403) "status=$($negCustAdmin.Status)"
Assert-Step "Negative: Owner B on Owner A restaurant -> 404" ($negOwnBRest.Status -eq 404) "status=$($negOwnBRest.Status)"
Assert-Step "Negative: Owner B on Owner A order list -> 404" ($negOwnBOrders.Status -eq 404) "status=$($negOwnBOrders.Status)"
Assert-Step "Negative: Owner B on Owner A order action -> 404" ($negOwnBOrdMutate.Status -eq 404) "status=$($negOwnBOrdMutate.Status)"
Assert-Step "Negative: Customer B on Customer A order -> 404" ($negCustBOrder.Status -eq 404) "status=$($negCustBOrder.Status)"
Assert-Step "Negative: cookie-only POST -> 401" ($negCookiePost.Status -eq 401) "status=$($negCookiePost.Status)"
Assert-Step "Negative: bad webhook signature -> 400" ($negBadWhSig.Status -eq 400) "status=$($negBadWhSig.Status)"

Write-Host "E2E_COMPLETED_SUCCESSFULLY runTag=$runTag"
exit 0
