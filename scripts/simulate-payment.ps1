param(
    [Parameter(Mandatory = $true)]
    [string]$OrderId,

    [Parameter(Mandatory = $true)]
    [string]$RazorpayOrderId,

    [Parameter(Mandatory = $true)]
    [long]$AmountInCents,

    [string]$PaymentId = ("pay_sim_" + [guid]::NewGuid().ToString("N").Substring(0, 12)),
    [string]$EventId = ("evt_sim_" + [guid]::NewGuid().ToString("N").Substring(0, 12)),
    [string]$Currency = "INR",
    [string]$BaseUrl = "http://localhost:8081"
)

Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

$secret = $env:RAZORPAY_WEBHOOK_SECRET
if ([string]::IsNullOrWhiteSpace($secret)) {
    Write-Error "RAZORPAY_WEBHOOK_SECRET environment variable must be set."
    exit 1
}

$payloadObject = @{
    id      = $EventId
    event   = "order.paid"
    payload = @{
        payment = @{
            entity = @{
                id       = $PaymentId
                amount   = $AmountInCents
                currency = $Currency
                order_id = $RazorpayOrderId
            }
        }
        order   = @{
            entity = @{
                id          = $RazorpayOrderId
                amount      = $AmountInCents
                amount_paid = $AmountInCents
                currency    = $Currency
                notes       = @{
                    order_id = $OrderId
                }
            }
        }
    }
}

$payloadJson = $payloadObject | ConvertTo-Json -Depth 10 -Compress

$hmac = [System.Security.Cryptography.HMACSHA256]::new([System.Text.Encoding]::UTF8.GetBytes($secret))
try {
    $hashBytes = $hmac.ComputeHash([System.Text.Encoding]::UTF8.GetBytes($payloadJson))
    $signature = ([System.BitConverter]::ToString($hashBytes)).Replace("-", "").ToLowerInvariant()
} finally {
    $hmac.Dispose()
}

$url = $BaseUrl.TrimEnd("/") + "/api/v1/webhooks/razorpay"
$response = Invoke-WebRequest -Uri $url -Method Post -ContentType "application/json" `
    -Headers @{ "X-Razorpay-Signature" = $signature } -Body $payloadJson -UseBasicParsing

Write-Output ("HTTP {0}: {1} (paymentId={2})" -f $response.StatusCode, $response.Content, $PaymentId)
