<#
.SYNOPSIS
    Coolest_Madona_Dongle Bluetooth Classic SPP Simulator for Windows (Milestone 5.6).

.DESCRIPTION
    Emulates the Coolest_Madona_Dongle ASCII line protocol over a Windows Incoming
    Bluetooth COM Port (standard SPP UUID 00001101-0000-1000-8000-00805F9B34FB).
    Zero external dependencies - uses built-in .NET System.IO.Ports.SerialPort.

.EXAMPLE
    .\dongle_spp_simulator.ps1 -Port COM6
#>
param(
    [string]$Port = "",
    [switch]$Silent
)

$ErrorActionPreference = "Stop"

function Show-AvailablePorts {
    $ports = [System.IO.Ports.SerialPort]::GetPortNames() | Sort-Object
    Write-Host ""
    Write-Host "=== Coolest_Madona_Dongle SPP Simulator ===" -ForegroundColor Yellow
    if ($ports.Count -eq 0) {
        Write-Host "No COM ports detected yet." -ForegroundColor Red
    } else {
        Write-Host "Available COM ports on this PC:" -ForegroundColor Cyan
        foreach ($p in $ports) {
            Write-Host "  - $p" -ForegroundColor White
        }
    }
    Write-Host ""
    Write-Host "How to create a Windows Incoming Bluetooth SPP COM Port (one-time setup):" -ForegroundColor Green
    Write-Host "  1. Pair your Android phone with this Windows PC in Windows Bluetooth Settings."
    Write-Host "  2. Open: Settings -> Bluetooth & devices -> Devices -> More Bluetooth settings"
    Write-Host "     (or press Win+R and run: fsquirt / bthprops.cpl -> COM Ports tab)."
    Write-Host "  3. Click 'Add...' -> select 'Incoming (device initiates the connection)' -> OK."
    Write-Host "  4. Note the assigned COM port (e.g. COM5) and run:"
    Write-Host "     .\dongle_spp_simulator.ps1 -Port COM5" -ForegroundColor Yellow
    Write-Host ""
}

if ([string]::IsNullOrWhiteSpace($Port)) {
    Show-AvailablePorts
    exit 0
}

function Play-Tone([int]$freq, [int]$ms) {
    if (-not $Silent) {
        try { [Console]::Beep($freq, $ms) } catch { }
    }
}

$script:fwStage = "SIM-v0.2.0"
$script:pttActive = $false
$script:activeHeadsetMac = $null
$script:savedBondMac = $null
$script:handshakeDone = $false
$script:pendingScanEvents = New-Object System.Collections.Queue
$script:nextScanEmitAt = [DateTime]::MinValue

function Write-WireLine([System.IO.Ports.SerialPort]$sp, [string]$line, [bool]$quiet = $false) {
    if (-not $sp.IsOpen) { return $false }
    try {
        $bytes = [System.Text.Encoding]::UTF8.GetBytes("$line`n")
        $sp.Write($bytes, 0, $bytes.Length)
        if (-not $quiet) {
            $ts = (Get-Date).ToString("HH:mm:ss.fff")
            Write-Host "[$ts] TX -> $line" -ForegroundColor Green
        }
        return $true
    } catch {
        return $false
    }
}

function Get-StatusLine {
    $pttVal = if ($script:pttActive) { "1" } else { "0" }
    if ($script:activeHeadsetMac) {
        return "STATUS:PTT=$pttVal,FW=$($script:fwStage),HEADSET=$($script:activeHeadsetMac)"
    }
    return "STATUS:PTT=$pttVal,FW=$($script:fwStage)"
}

function Handle-Command([System.IO.Ports.SerialPort]$sp, [string]$rawLine) {
    $cmd = $rawLine.Trim()
    if ([string]::IsNullOrEmpty($cmd)) { return }

    $ts = (Get-Date).ToString("HH:mm:ss.fff")
    Write-Host "[$ts] RX <- $cmd" -ForegroundColor Cyan

    if (-not $script:handshakeDone -and $cmd -eq "STATUS?") {
        $script:handshakeDone = $true
        Write-Host "[$ts] SYS * Android app handshake confirmed!" -ForegroundColor Yellow
    }

    switch -Regex ($cmd) {
        '^STATUS\?$' {
            Write-WireLine $sp (Get-StatusLine) | Out-Null
        }
        '^PTT:1$' {
            $script:pttActive = $true
            Write-WireLine $sp "ACK:PTT:1" | Out-Null
            Write-WireLine $sp "EVENT:PTT=1" | Out-Null
            Play-Tone 880 65
        }
        '^PTT:0$' {
            $script:pttActive = $false
            Write-WireLine $sp "ACK:PTT:0" | Out-Null
            Write-WireLine $sp "EVENT:PTT=0" | Out-Null
            Play-Tone 520 65
        }
        '^SCAN:START$' {
            Write-WireLine $sp "ACK:SCAN:START" | Out-Null
            $script:pendingScanEvents.Clear()
            $script:pendingScanEvents.Enqueue("SCAN:12:34:56:AA:BB:01,Field Comms Headset Pro")
            $script:pendingScanEvents.Enqueue("SCAN:12:34:56:AA:BB:02,Airsoft Earpiece Mini")
            $script:pendingScanEvents.Enqueue("SCAN:AA:BB:CC:DD:EE:03,Multipoint BT Headset")
            $script:nextScanEmitAt = (Get-Date).AddMilliseconds(700)
        }
        '^PAIR:([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$' {
            $mac = $cmd.Substring(5).ToUpper()
            $script:activeHeadsetMac = $mac
            Write-WireLine $sp "ACK:PAIR:$mac" | Out-Null
        }
        '^PAIR:' {
            Write-WireLine $sp "ERR:INVALID_MAC" | Out-Null
        }
        '^BOND:SAVE$' {
            if ($script:activeHeadsetMac) {
                $script:savedBondMac = $script:activeHeadsetMac
                Write-WireLine $sp "ACK:BOND:SAVE" | Out-Null
            } else {
                Write-WireLine $sp "ERR:NO_ACTIVE_HEADSET" | Out-Null
            }
        }
        '^BOND:CLEAR$' {
            $script:savedBondMac = $null
            $script:activeHeadsetMac = $null
            Write-WireLine $sp "ACK:BOND:CLEAR" | Out-Null
        }
        default {
            Write-WireLine $sp "ERR:UNKNOWN_CMD" | Out-Null
        }
    }
}

function Open-SimPort([string]$portName) {
    $sp = [System.IO.Ports.SerialPort]::new($portName, 115200, [System.IO.Ports.Parity]::None, 8, [System.IO.Ports.StopBits]::One)
    $sp.ReadTimeout = 50
    $sp.WriteTimeout = 300
    $sp.NewLine = "`n"
    $sp.Open()
    return $sp
}

Write-Host ""
Write-Host "=========================================================" -ForegroundColor Yellow
Write-Host "  Coolest_Madona_Dongle - Bluetooth Classic SPP Simulator" -ForegroundColor Yellow
Write-Host "=========================================================" -ForegroundColor Yellow
Write-Host "Port: $Port" -ForegroundColor White
Write-Host "Keys: [H] Send HELLO  |  [T] Toggle Remote PTT Event  |  [P] Simulate Power Cycle  |  [Q] Quit" -ForegroundColor Gray
Write-Host ""

$serial = $null
$rxBuffer = ""
$lastHelloAttempt = [DateTime]::MinValue
$running = $true

try {
    $serial = Open-SimPort $Port
    Write-Host "Listening on $Port. Open Coolest Madona app on Android, select this PC, and tap Connect!" -ForegroundColor Green

    while ($running) {
        # 1. Auto-send HELLO every 1s until the Android app replies with STATUS?
        if (-not $script:handshakeDone -and ((Get-Date) - $lastHelloAttempt).TotalMilliseconds -ge 1000) {
            $lastHelloAttempt = Get-Date
            $sent = Write-WireLine $serial "HELLO:COOLEST_MADONA_DONGLE" $true
            if ($sent) {
                $ts = (Get-Date).ToString("HH:mm:ss.fff")
                Write-Host "[$ts] TX -> HELLO:COOLEST_MADONA_DONGLE (awaiting STATUS?)" -ForegroundColor DarkGreen
            }
        }

        # 2. Emit queued simulated SCAN results gradually
        if ($script:pendingScanEvents.Count -gt 0 -and (Get-Date) -ge $script:nextScanEmitAt) {
            $scanLine = [string]$script:pendingScanEvents.Dequeue()
            Write-WireLine $serial $scanLine | Out-Null
            $script:nextScanEmitAt = (Get-Date).AddMilliseconds(800)
        }

        # 3. Read incoming bytes from Android app
        try {
            if ($serial.IsOpen -and $serial.BytesToRead -gt 0) {
                $chunk = $serial.ReadExisting()
                $rxBuffer += $chunk
                while ($rxBuffer.Contains("`n")) {
                    $idx = $rxBuffer.IndexOf("`n")
                    $line = $rxBuffer.Substring(0, $idx).TrimEnd("`r")
                    $rxBuffer = $rxBuffer.Substring($idx + 1)
                    Handle-Command $serial $line
                }
            }
        } catch [System.TimeoutException] {
            # Normal polling timeout
        } catch {
            $ts = (Get-Date).ToString("HH:mm:ss.fff")
            Write-Host "[$ts] SYS * Port read error: $($_.Exception.Message)" -ForegroundColor Red
            $script:handshakeDone = $false
        }

        # 4. Handle interactive simulator hotkeys
        if ([Console]::KeyAvailable) {
            $keyInfo = [Console]::ReadKey($true)
            switch ($keyInfo.Key) {
                "H" {
                    Write-WireLine $serial "HELLO:COOLEST_MADONA_DONGLE" | Out-Null
                }
                "T" {
                    $script:pttActive = -not $script:pttActive
                    $val = if ($script:pttActive) { "1" } else { "0" }
                    Write-WireLine $serial "EVENT:PTT=$val" | Out-Null
                    if ($script:pttActive) { Play-Tone 880 65 } else { Play-Tone 520 65 }
                }
                "P" {
                    $ts = (Get-Date).ToString("HH:mm:ss.fff")
                    Write-Host "[$ts] SYS * Simulating dongle power-off (closing $Port for 3s)..." -ForegroundColor Magenta
                    $script:handshakeDone = $false
                    $script:pttActive = $false
                    $script:pendingScanEvents.Clear()
                    $rxBuffer = ""
                    try { $serial.Close(); $serial.Dispose() } catch { }
                    Start-Sleep -Seconds 3
                    $serial = Open-SimPort $Port
                    # Restore persistent saved bond on simulated reboot (just like dongle NVS!)
                    $script:activeHeadsetMac = $script:savedBondMac
                    $ts2 = (Get-Date).ToString("HH:mm:ss.fff")
                    Write-Host "[$ts2] SYS * Dongle powered back on ($Port reopened). Saved bond: $($script:savedBondMac)" -ForegroundColor Magenta
                }
                "Q" {
                    $running = $false
                }
            }
        }

        Start-Sleep -Milliseconds 30
    }
} finally {
    if ($null -ne $serial) {
        try {
            if ($serial.IsOpen) { $serial.Close() }
            $serial.Dispose()
        } catch { }
    }
    Write-Host "Simulator stopped." -ForegroundColor Yellow
}
