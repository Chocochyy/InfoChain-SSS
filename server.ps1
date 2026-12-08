# InfoChain Next.js Development Server Launcher (LAN + Localhost)
$port = 3000
$scriptDir = if ($PSScriptRoot) { $PSScriptRoot } else { (Get-Location).Path }
Set-Location $scriptDir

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

    return $results | Sort-Object Priority, IP
}

if (-not (Get-Command npm -ErrorAction SilentlyContinue)) {
    Write-Host "ERROR: Node.js / npm tidak ditemukan. Silakan install Node.js 18+ terlebih dahulu." -ForegroundColor Red
    exit 1
}

if (-not (Test-Path (Join-Path $scriptDir "node_modules"))) {
    Write-Host "Dependencies belum terinstall. Menjalankan npm install..." -ForegroundColor Yellow
    npm install
    if ($LASTEXITCODE -ne 0) {
        Write-Host "ERROR: npm install gagal." -ForegroundColor Red
        exit 1
    }
}

$lanIps = @(Get-LocalLanIPv4Addresses)
$primaryIp = if ($lanIps.Count -gt 0) { $lanIps[0].IP } else { "localhost" }

try { Clear-Host } catch { }
Write-Host "==================================================================" -ForegroundColor Cyan
Write-Host "   INFOCHAIN - NEXT.JS DEVELOPMENT SERVER (PORT $port)             " -ForegroundColor Yellow
Write-Host "==================================================================" -ForegroundColor Cyan
Write-Host ""
Write-Host "   Local:   http://localhost:$port" -ForegroundColor Green
if ($primaryIp -ne "localhost") {
    Write-Host "   Network: http://${primaryIp}:$port" -ForegroundColor Yellow
}
Write-Host ""
if (-not (Test-Path (Join-Path $scriptDir ".env.local"))) {
    Write-Host "   [INFO] File .env.local belum ditemukan. Salin .env.example ke .env.local" -ForegroundColor DarkYellow
    Write-Host "          dan isi kredensial Firebase Anda untuk mengaktifkan cloud sync." -ForegroundColor DarkYellow
    Write-Host ""
}
Write-Host "   Tekan Ctrl + C di jendela ini untuk menghentikan server." -ForegroundColor DarkGray
Write-Host "==================================================================" -ForegroundColor Cyan
Write-Host ""

npm run dev:lan
