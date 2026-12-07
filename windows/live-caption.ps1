# LiveCap Windows receiver - no install needed, just PowerShell 5+ or 7.
# Usage:  powershell -ExecutionPolicy Bypass -File .\live-caption.ps1 -PhoneIp 192.168.1.42
param(
    [Parameter(Mandatory=$true)][string]$PhoneIp,
    [int]$Port = 8765
)

Write-Host "Connecting to LiveCap on $PhoneIp`:$Port ..." -ForegroundColor Cyan
$client = New-Object System.Net.Sockets.TcpClient
try { $client.Connect($PhoneIp, $Port) }
catch { Write-Error "Could not connect. Check same Wi-Fi, phone IP and that recording is active."; exit 1 }

$stream = $client.GetStream()
$reader = New-Object System.IO.StreamReader($stream, [System.Text.Encoding]::UTF8)
Write-Host "Connected. Live captions:" -ForegroundColor Green

while ($true) {
    try { $line = $reader.ReadLine() } catch { break }
    if ($null -eq $line) { break }
    try {
        $event = $line | ConvertFrom-Json
        switch ($event.kind) {
            'partial' { Write-Host ("... " + $event.text) -ForegroundColor DarkGray }
            default    { Write-Host ("[" + $event.ts + "] " + $event.text) -ForegroundColor White }
        }
    } catch {
        Write-Host $line
    }
}
$client.Close()
