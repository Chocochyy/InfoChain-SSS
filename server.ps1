# InfoChain Local Mobile Server (HTTP :8080 + HTTPS :8443, binds 0.0.0.0 without Admin)
$httpPort = 8080
$httpsPort = 8443
$scriptDir = if ($PSScriptRoot) { $PSScriptRoot } else { (Get-Location).Path }
$baseFolder = [System.IO.Path]::GetFullPath($scriptDir)
$certsDir = Join-Path $env:LOCALAPPDATA "InfoChain\certs"
if ([string]::IsNullOrWhiteSpace($env:LOCALAPPDATA)) {
    $certsDir = Join-Path ([System.IO.Path]::GetTempPath()) "InfoChain\certs"
}
$pfxPath = Join-Path $certsDir "infochain-cert.pfx"
$crtPath = Join-Path $certsDir "infochain-cert.crt"
$sanMetaPath = Join-Path $certsDir "san-ips.txt"
$pfxPassword = "infochain-local-dev"
$script:certPemBytes = $null

function Get-LocalLanIPv4Addresses {
    $results = @()
    try {
        $interfaces = [System.Net.NetworkInformation.NetworkInterface]::GetAllNetworkInterfaces() |
            Where-Object {
                $_.OperationalStatus -eq [System.Net.NetworkInformation.OperationalStatus]::Up -and
                $_.NetworkInterfaceType -ne [System.Net.NetworkInformation.NetworkInterfaceType]::Loopback -and
                $_.Name -notmatch 'vEthernet|WSL|Hyper-V|VirtualBox|VMware|Loopback|Bluetooth' -and
                $_.Description -notmatch 'Virtual|Hyper-V|VMware|TAP-Windows|Loopback'
            }

        foreach ($nic in $interfaces) {
            $props = $nic.GetIPProperties()
            foreach ($ua in $props.UnicastAddresses) {
                if ($ua.Address.AddressFamily -eq [System.Net.Sockets.AddressFamily]::InterNetwork) {
                    $addr = $ua.Address.IPAddressToString
                    if ($addr -notlike "169.254.*" -and $addr -ne "127.0.0.1") {
                        $priority = 2
                        if ($nic.NetworkInterfaceType -eq [System.Net.NetworkInformation.NetworkInterfaceType]::Wireless80211) {
                            $priority = 0
                        } elseif ($nic.NetworkInterfaceType -eq [System.Net.NetworkInformation.NetworkInterfaceType]::Ethernet) {
                            $priority = 1
                        }
                        $results += [PSCustomObject]@{
                            Name     = $nic.Name
                            IP       = $addr
                            Priority = $priority
                        }
                    }
                }
            }
        }
    } catch { }

    if ($results.Count -eq 0) {
        try {
            $addrs = [System.Net.Dns]::GetHostAddresses([System.Net.Dns]::GetHostName()) |
                Where-Object {
                    $_.AddressFamily -eq [System.Net.Sockets.AddressFamily]::InterNetwork -and
                    $_.IPAddressToString -notlike "169.254.*" -and
                    $_.IPAddressToString -ne "127.0.0.1"
                }
            foreach ($a in $addrs) {
                $results += [PSCustomObject]@{ Name = "LAN"; IP = $a.IPAddressToString; Priority = 3 }
            }
        } catch { }
    }

    return $results | Sort-Object Priority, IP
}

function Ensure-HttpsCertificate([string[]]$ipList) {
    $canPersist = $true
    try {
        if (-not (Test-Path $certsDir)) {
            New-Item -ItemType Directory -Path $certsDir -Force -ErrorAction Stop | Out-Null
        }
    } catch {
        $canPersist = $false
    }

    $sortedIps = ($ipList | Where-Object { $_ -and $_ -notmatch '<' } | Sort-Object -Unique) -join ","

    if ($canPersist -and (Test-Path $pfxPath) -and (Test-Path $crtPath) -and (Test-Path $sanMetaPath)) {
        try {
            $savedIps = (Get-Content $sanMetaPath -Raw).Trim()
            if ($savedIps -eq $sortedIps) {
                $existing = New-Object System.Security.Cryptography.X509Certificates.X509Certificate2(
                    $pfxPath,
                    $pfxPassword,
                    ([System.Security.Cryptography.X509Certificates.X509KeyStorageFlags]::UserKeySet -bor [System.Security.Cryptography.X509Certificates.X509KeyStorageFlags]::Exportable)
                )
                if ($existing.HasPrivateKey -and $existing.NotAfter -gt (Get-Date).AddDays(7)) {
                    $script:certPemBytes = [System.IO.File]::ReadAllBytes($crtPath)
                    return $existing
                }
            }
        } catch { }
    }

    [System.Reflection.Assembly]::LoadWithPartialName("System.Core") | Out-Null
    $rsa = [System.Security.Cryptography.RSA]::Create(2048)
    $req = [System.Security.Cryptography.X509Certificates.CertificateRequest]::new(
        "CN=InfoChain Local Dev",
        $rsa,
        [System.Security.Cryptography.HashAlgorithmName]::SHA256,
        [System.Security.Cryptography.RSASignaturePadding]::Pkcs1
    )

    $san = [System.Security.Cryptography.X509Certificates.SubjectAlternativeNameBuilder]::new()
    $san.AddDnsName("localhost")
    $san.AddIpAddress([System.Net.IPAddress]::Parse("127.0.0.1"))
    foreach ($ipStr in ($ipList | Where-Object { $_ -and $_ -notmatch '<' } | Sort-Object -Unique)) {
        try {
            $parsed = [System.Net.IPAddress]::Parse($ipStr)
            $san.AddIpAddress($parsed)
        } catch { }
    }
    $req.CertificateExtensions.Add($san.Build())

    # Allow cert to serve TLS and optionally be imported as a trusted root/CA on Android
    $req.CertificateExtensions.Add(
        [System.Security.Cryptography.X509Certificates.X509BasicConstraintsExtension]::new($true, $false, 0, $true)
    )
    $keyUsage = [System.Security.Cryptography.X509Certificates.X509KeyUsageFlags]::DigitalSignature -bor
                [System.Security.Cryptography.X509Certificates.X509KeyUsageFlags]::KeyEncipherment -bor
                [System.Security.Cryptography.X509Certificates.X509KeyUsageFlags]::KeyCertSign
    $req.CertificateExtensions.Add(
        [System.Security.Cryptography.X509Certificates.X509KeyUsageExtension]::new($keyUsage, $true)
    )
    $eku = [System.Security.Cryptography.OidCollection]::new()
    $eku.Add([System.Security.Cryptography.Oid]::new("1.3.6.1.5.5.7.3.1")) | Out-Null # Server Authentication
    $req.CertificateExtensions.Add(
        [System.Security.Cryptography.X509Certificates.X509EnhancedKeyUsageExtension]::new($eku, $false)
    )

    $cert = $req.CreateSelfSigned([DateTimeOffset]::UtcNow.AddDays(-1), [DateTimeOffset]::UtcNow.AddDays(825))
    $pfxBytes = $cert.Export([System.Security.Cryptography.X509Certificates.X509ContentType]::Pfx, $pfxPassword)

    $derBytes = $cert.Export([System.Security.Cryptography.X509Certificates.X509ContentType]::Cert)
    $b64 = [Convert]::ToBase64String($derBytes, [System.Base64FormattingOptions]::InsertLineBreaks)
    $pem = "-----BEGIN CERTIFICATE-----`r`n$b64`r`n-----END CERTIFICATE-----`r`n"
    $script:certPemBytes = [System.Text.Encoding]::ASCII.GetBytes($pem)

    if ($canPersist) {
        try {
            [System.IO.File]::WriteAllBytes($pfxPath, $pfxBytes)
            [System.IO.File]::WriteAllBytes($crtPath, $script:certPemBytes)
            [System.IO.File]::WriteAllText($sanMetaPath, $sortedIps, [System.Text.Encoding]::UTF8)
        } catch { }
    }

    try {
        return New-Object System.Security.Cryptography.X509Certificates.X509Certificate2(
            $pfxBytes,
            $pfxPassword,
            ([System.Security.Cryptography.X509Certificates.X509KeyStorageFlags]::UserKeySet -bor [System.Security.Cryptography.X509Certificates.X509KeyStorageFlags]::Exportable)
        )
    } catch {
        return New-Object System.Security.Cryptography.X509Certificates.X509Certificate2(
            $pfxBytes,
            $pfxPassword,
            [System.Security.Cryptography.X509Certificates.X509KeyStorageFlags]::Exportable
        )
    }
}

$lanIps = @(Get-LocalLanIPv4Addresses)
$ipStrings = @($lanIps | ForEach-Object { $_.IP })
$primaryIp = if ($lanIps.Count -gt 0) { $lanIps[0].IP } else { "<LAPTOP-IPv4>" }

$httpsCert = $null
$httpsEnabled = $false
try {
    $httpsCert = Ensure-HttpsCertificate $ipStrings
    if ($httpsCert -and $httpsCert.HasPrivateKey) {
        $httpsEnabled = $true
    }
} catch {
    Write-Host "WARNING: Could not initialize HTTPS certificate: $($_.Exception.Message)" -ForegroundColor Yellow
    Write-Host "Server will still run on HTTP port $httpPort." -ForegroundColor Yellow
}

$httpListener = New-Object System.Net.Sockets.TcpListener([System.Net.IPAddress]::Any, $httpPort)
try {
    $httpListener.Start()
} catch {
    Write-Host "ERROR: Gagal menjalankan HTTP server pada port $httpPort." -ForegroundColor Red
    Write-Host $_.Exception.Message -ForegroundColor Red
    Write-Host "Pastikan tidak ada aplikasi lain yang memakai port $httpPort." -ForegroundColor Yellow
    exit 1
}

$httpsListener = $null
if ($httpsEnabled) {
    $httpsListener = New-Object System.Net.Sockets.TcpListener([System.Net.IPAddress]::Any, $httpsPort)
    try {
        $httpsListener.Start()
    } catch {
        Write-Host "WARNING: Gagal menjalankan HTTPS server pada port ${httpsPort}: $($_.Exception.Message)" -ForegroundColor Yellow
        $httpsEnabled = $false
        $httpsListener = $null
    }
}

# Build TLS protocol flags compatible with PowerShell 5.1 (.NET 4.x)
$sslProtocols = [System.Security.Authentication.SslProtocols]::Tls12
try {
    $tls13 = [Enum]::Parse([System.Security.Authentication.SslProtocols], "Tls13")
    $sslProtocols = $sslProtocols -bor $tls13
} catch { }

# Shared request handler scriptblock for multi-threaded RunspacePool
$handleClientScript = {
    param(
        [System.Net.Sockets.TcpClient]$client,
        [bool]$useTls,
        [System.Security.Cryptography.X509Certificates.X509Certificate2]$cert,
        $sslProtocols,
        [string]$baseFolder,
        [byte[]]$certPemBytes,
        [int]$httpsPort
    )

    function Get-MimeType([string]$ext) {
        switch ($ext.ToLower()) {
            ".html" { return "text/html; charset=utf-8" }
            ".htm"  { return "text/html; charset=utf-8" }
            ".js"   { return "application/javascript; charset=utf-8" }
            ".jsx"  { return "text/plain; charset=utf-8" }
            ".css"  { return "text/css; charset=utf-8" }
            ".json" { return "application/json; charset=utf-8" }
            ".png"  { return "image/png" }
            ".jpg"  { return "image/jpeg" }
            ".jpeg" { return "image/jpeg" }
            ".svg"  { return "image/svg+xml" }
            ".ico"  { return "image/x-icon" }
            ".webp" { return "image/webp" }
            ".webm" { return "video/webm" }
            ".mp4"  { return "video/mp4" }
            ".ogg"  { return "audio/ogg" }
            ".mp3"  { return "audio/mpeg" }
            ".wav"  { return "audio/wav" }
            ".m4a"  { return "audio/mp4" }
            ".crt"  { return "application/x-x509-ca-cert" }
            ".cer"  { return "application/x-x509-ca-cert" }
            ".pem"  { return "application/x-pem-file" }
            default { return "application/octet-stream" }
        }
    }

    $stream = $null
    try {
        $client.ReceiveTimeout = 8000
        $client.SendTimeout = 15000
        $netStream = $client.GetStream()

        if ($useTls) {
            $sslStream = New-Object System.Net.Security.SslStream($netStream, $false)
            $sslStream.AuthenticateAsServer($cert, $false, $sslProtocols, $false)
            $stream = $sslStream
        } else {
            $stream = $netStream
        }

        $reader = New-Object System.IO.StreamReader($stream, [System.Text.Encoding]::ASCII, $false, 2048, $true)
        $requestLine = $reader.ReadLine()
        if ([string]::IsNullOrWhiteSpace($requestLine)) {
            return
        }

        $hostHeader = ""
        while ($true) {
            $headerLine = $reader.ReadLine()
            if ([string]::IsNullOrEmpty($headerLine)) { break }
            if ($headerLine -match '^Host:\s*(.+)$') {
                $hostHeader = $matches[1].Trim()
            }
        }

        $parts = $requestLine.Split(' ')
        $method = if ($parts.Length -ge 1) { $parts[0].ToUpper() } else { "GET" }
        $rawTarget = if ($parts.Length -ge 2) { $parts[1] } else { "/" }

        $qIndex = $rawTarget.IndexOf('?')
        $pathOnly = if ($qIndex -ge 0) { $rawTarget.Substring(0, $qIndex) } else { $rawTarget }
        $decodedPath = [System.Uri]::UnescapeDataString($pathOnly).TrimStart('/')
        if ([string]::IsNullOrWhiteSpace($decodedPath)) {
            $decodedPath = "index.html"
        }

        $statusLine = "HTTP/1.1 200 OK"
        $contentType = "text/plain; charset=utf-8"
        [byte[]]$bodyBytes = [System.Text.Encoding]::UTF8.GetBytes("")
        $extraHeaders = @()

        # Convenience endpoints for cert download & HTTPS config discovery
        if ($decodedPath -eq "infochain-cert.crt" -and $certPemBytes -and $certPemBytes.Length -gt 0) {
            $bodyBytes = $certPemBytes
            $contentType = "application/x-x509-ca-cert"
            $extraHeaders += 'Content-Disposition: attachment; filename="infochain-cert.crt"'
        } elseif ($decodedPath -eq "server-info.json") {
            $infoJson = "{`"httpsPort`":$httpsPort,`"isTls`":$($useTls.ToString().ToLower())}"
            $bodyBytes = [System.Text.Encoding]::UTF8.GetBytes($infoJson)
            $contentType = "application/json; charset=utf-8"
        } else {
            $relativePath = $decodedPath.Replace('/', [System.IO.Path]::DirectorySeparatorChar)
            $candidatePath = [System.IO.Path]::GetFullPath((Join-Path $baseFolder $relativePath))

            if (-not $candidatePath.StartsWith($baseFolder, [System.StringComparison]::OrdinalIgnoreCase)) {
                $statusLine = "HTTP/1.1 403 Forbidden"
                $bodyBytes = [System.Text.Encoding]::UTF8.GetBytes("403 Forbidden")
            } elseif (Test-Path $candidatePath -PathType Leaf) {
                $bodyBytes = [System.IO.File]::ReadAllBytes($candidatePath)
                $ext = [System.IO.Path]::GetExtension($candidatePath)
                $contentType = Get-MimeType $ext
            } else {
                $statusLine = "HTTP/1.1 404 Not Found"
                $bodyBytes = [System.Text.Encoding]::UTF8.GetBytes("404 Not Found")
            }
        }

        $headerLines = @(
            $statusLine,
            "Content-Type: $contentType",
            "Content-Length: $($bodyBytes.Length)",
            "Cache-Control: no-store, no-cache, must-revalidate",
            "Connection: close"
        ) + $extraHeaders + @("", "")

        $headerText = $headerLines -join "`r`n"
        $headerBytes = [System.Text.Encoding]::ASCII.GetBytes($headerText)
        $stream.Write($headerBytes, 0, $headerBytes.Length)
        if ($method -ne "HEAD" -and $bodyBytes.Length -gt 0) {
            $stream.Write($bodyBytes, 0, $bodyBytes.Length)
        }
        $stream.Flush()
    } catch {
        # Ignore per-connection socket/TLS handshake errors (e.g. client closed unverified cert prompt)
    } finally {
        try { if ($stream) { $stream.Dispose() } } catch { }
        try { $client.Close() } catch { }
    }
}

$pool = [System.Management.Automation.Runspaces.RunspaceFactory]::CreateRunspacePool(1, 24)
$pool.Open()
$activeJobs = New-Object System.Collections.ArrayList

function Dispatch-Client($client, [bool]$useTls) {
    $ps = [PowerShell]::Create()
    $ps.RunspacePool = $pool
    [void]$ps.AddScript($handleClientScript).
        AddArgument($client).
        AddArgument($useTls).
        AddArgument($httpsCert).
        AddArgument($sslProtocols).
        AddArgument($baseFolder).
        AddArgument($script:certPemBytes).
        AddArgument($httpsPort)
    $handle = $ps.BeginInvoke()
    [void]$activeJobs.Add([PSCustomObject]@{ PS = $ps; Handle = $handle })

    # Clean up completed background jobs
    for ($idx = $activeJobs.Count - 1; $idx -ge 0; $idx--) {
        if ($activeJobs[$idx].Handle.IsCompleted) {
            try { $activeJobs[$idx].PS.EndInvoke($activeJobs[$idx].Handle) } catch { }
            try { $activeJobs[$idx].PS.Dispose() } catch { }
            $activeJobs.RemoveAt($idx)
        }
    }
}

try { Clear-Host } catch { }
Write-Host "==================================================================" -ForegroundColor Cyan
Write-Host "   INFOCHAIN - MOBILE LAN SERVER (HTTP :$httpPort & HTTPS :$httpsPort)  " -ForegroundColor Yellow
Write-Host "==================================================================" -ForegroundColor Cyan
Write-Host ""
if ($httpsEnabled) {
    Write-Host " [HTTPS AKTIF - WAJIB UNTUK KAMERA & MIKROFON DI ANDROID CHROME]" -ForegroundColor Green
    Write-Host ""
    Write-Host "   https://${primaryIp}:$httpsPort" -ForegroundColor Yellow -BackgroundColor Black
    Write-Host ""
    Write-Host "   Catatan Android Chrome:" -ForegroundColor Cyan
    Write-Host "   - Saat membuka URL HTTPS di HP, muncul peringatan sertifikat self-signed." -ForegroundColor Gray
    Write-Host "   - Tekan 'Lanjutan / Advanced' -> 'Lanjutkan ke ${primaryIp} (tidak aman)'." -ForegroundColor Gray
    Write-Host "   - (Opsional) Download sertifikat CA lokal: http://${primaryIp}:$httpPort/infochain-cert.crt" -ForegroundColor Gray
} else {
    Write-Host " [HTTPS TIDAK AKTIF - Hanya HTTP]" -ForegroundColor Red
}
Write-Host ""
Write-Host " [HTTP Fallback]" -ForegroundColor Gray
Write-Host "   http://${primaryIp}:$httpPort  (Laptop: http://localhost:$httpPort)" -ForegroundColor Gray
if ($lanIps.Count -gt 1) {
    Write-Host ""
    Write-Host "   Alamat IPv4 terdeteksi lainnya:" -ForegroundColor Gray
    foreach ($item in $lanIps) {
        if ($httpsEnabled) {
            Write-Host "   - $($item.Name): https://$($item.IP):$httpsPort  |  http://$($item.IP):$httpPort" -ForegroundColor Gray
        } else {
            Write-Host "   - $($item.Name): http://$($item.IP):$httpPort" -ForegroundColor Gray
        }
    }
}
Write-Host ""
Write-Host "   Jika HP tidak bisa konek, izinkan port $httpPort & $httpsPort di Windows Firewall." -ForegroundColor DarkYellow
Write-Host "   Tekan Ctrl + C di jendela ini untuk menghentikan server." -ForegroundColor DarkGray
Write-Host "==================================================================" -ForegroundColor Cyan

try {
    while ($true) {
        $didAccept = $false
        if ($httpListener.Pending()) {
            $c = $httpListener.AcceptTcpClient()
            Dispatch-Client $c $false
            $didAccept = $true
        }
        if ($httpsEnabled -and $httpsListener -and $httpsListener.Pending()) {
            $c = $httpsListener.AcceptTcpClient()
            Dispatch-Client $c $true
            $didAccept = $true
        }
        if (-not $didAccept) {
            Start-Sleep -Milliseconds 15
        }
    }
} finally {
    try { $httpListener.Stop() } catch { }
    if ($httpsListener) { try { $httpsListener.Stop() } catch { } }
    foreach ($j in $activeJobs) {
        try { $j.PS.Stop(); $j.PS.Dispose() } catch { }
    }
    try { $pool.Close(); $pool.Dispose() } catch { }
}
