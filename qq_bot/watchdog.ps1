#Requires -Version 5.1
<#
.SYNOPSIS
  NapCat/Bot watchdog: local auto-wake + poll cloud Ops APK one-click wake jobs.
#>
param(
  [int]$IntervalSec = 25,
  [int]$CooldownSec = 180
)

$ErrorActionPreference = "Continue"
$BotDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$Wake = Join-Path $BotDir "wake-all.ps1"
$LogFile = Join-Path $BotDir "watchdog.log"
$CfgFile = Join-Path $BotDir "config.json"
$script:lastWakeAt = [datetime]::MinValue
$HostName = $env:COMPUTERNAME

function Log([string]$m) {
  $line = "[{0}] {1}" -f (Get-Date -Format "yyyy-MM-dd HH:mm:ss"), $m
  Write-Host $line
  Add-Content -LiteralPath $LogFile -Value $line -Encoding UTF8
}

function Get-OpsConfig {
  if (-not (Test-Path -LiteralPath $CfgFile)) { return $null }
  try {
    return Get-Content -LiteralPath $CfgFile -Raw -Encoding UTF8 | ConvertFrom-Json
  } catch {
    return $null
  }
}

function Invoke-OpsJson {
  param(
    [string]$Method,
    [string]$Path,
    [hashtable]$Body = $null
  )
  $cfg = Get-OpsConfig
  if (-not $cfg) { throw "missing config.json" }
  $base = ([string]$cfg.api_base).TrimEnd('/')
  $secret = [string]$cfg.bot_secret
  if (-not $base -or -not $secret) { throw "api_base/bot_secret empty" }
  $url = "$base$Path"
  $headers = @{
    "X-Ops-Secret" = $secret
    "Content-Type" = "application/json"
    "User-Agent"   = "ibox-qq-watchdog"
  }
  if ($null -eq $Body) {
    return Invoke-RestMethod -Uri $url -Method $Method -Headers $headers -TimeoutSec 25
  }
  $json = ($Body | ConvertTo-Json -Compress -Depth 6)
  return Invoke-RestMethod -Uri $url -Method $Method -Headers $headers -Body $json -TimeoutSec 25
}

function Test-Healthy {
  $bot = Get-CimInstance Win32_Process -Filter "Name='python.exe'" -ErrorAction SilentlyContinue |
    Where-Object { $_.CommandLine -match 'bot\.py' } |
    Select-Object -First 1
  if (-not $bot) { return @{ ok = $false; why = "bot_missing" } }

  $py = @"
import json, time, threading, sys
try:
    import websocket
except Exception:
    print('import_fail'); sys.exit(2)
r={}
def on_msg(ws,m):
    try: ev=json.loads(m)
    except Exception: return
    if ev.get('echo')=='st': r['st']=ev
def on_err(ws,e): r['err']=str(e)
ws=websocket.WebSocketApp('ws://127.0.0.1:3001',
  on_open=lambda w: w.send(json.dumps({'action':'get_status','params':{},'echo':'st'})),
  on_message=on_msg, on_error=on_err)
t=threading.Thread(target=lambda: ws.run_forever(ping_interval=None), daemon=True); t.start()
time.sleep(3.2)
try: ws.close()
except Exception: pass
if 'st' not in r:
    print('no_ws'); sys.exit(1)
online=bool(((r.get('st') or {}).get('data') or {}).get('online'))
print('online' if online else 'offline')
sys.exit(0 if online else 3)
"@
  $tmp = Join-Path $env:TEMP ("ibox_wd_{0}.py" -f $PID)
  Set-Content -LiteralPath $tmp -Value $py -Encoding UTF8
  $out = & python -u $tmp 2>&1 | Out-String
  Remove-Item $tmp -Force -ErrorAction SilentlyContinue
  if ($out -match "online") { return @{ ok = $true; why = "ok" } }
  if ($out -match "offline") { return @{ ok = $false; why = "napcat_offline" } }
  return @{ ok = $false; why = ("probe:" + $out.Trim()) }
}

function Invoke-WakeAll {
  Log "calling wake-all.ps1 ..."
  powershell -NoProfile -ExecutionPolicy Bypass -File $Wake
  $code = $LASTEXITCODE
  $script:lastWakeAt = Get-Date
  Log ("wake-all exit={0}" -f $code)
  return $code
}

function Send-HeartbeatAndMaybeClaim([bool]$Online, [string]$Detail) {
  try {
    $resp = Invoke-OpsJson -Method "POST" -Path "/api/ops/bot/agent/heartbeat" -Body @{
      online = $Online
      detail = $Detail
      host   = $HostName
    }
    return $resp
  } catch {
    Log ("heartbeat fail: {0}" -f $_.Exception.Message)
    return $null
  }
}

function Complete-WakeClaim($Claim, [int]$ExitCode, [bool]$OnlineNow) {
  if (-not $Claim -or -not $Claim.id) { return }
  $status = "fail"
  $msg = "wake-all exit=$ExitCode"
  if ($ExitCode -eq 0 -and $OnlineNow) {
    $status = "ok"
    $msg = "QuickLogin OK, bot online"
  } elseif ($ExitCode -eq 0 -and -not $OnlineNow) {
    $status = "need_qr"
    $msg = "restarted but still offline; scan QR once"
  } else {
    $qr = Join-Path $BotDir "qrcode.png"
    if (Test-Path -LiteralPath $qr) {
      $status = "need_qr"
      $msg = "wake failed; QR ready, scan once then one-click"
    } else {
      $msg = "wake failed exit=$ExitCode"
    }
  }
  if ($status -eq "need_qr") {
    [void](Upload-AgentQr)
  }
  try {
    Invoke-OpsJson -Method "POST" -Path "/api/ops/bot/agent/result" -Body @{
      id      = [string]$Claim.id
      status  = $status
      message = $msg
      online  = $OnlineNow
    } | Out-Null
    Log ("wake result id={0} status={1}" -f $Claim.id, $status)
  } catch {
    Log ("wake result fail: {0}" -f $_.Exception.Message)
  }
}

function Upload-AgentQr {
  $qr = Join-Path $BotDir "qrcode.png"
  if (-not (Test-Path -LiteralPath $qr)) {
    Log "qr upload skip: missing qrcode.png"
    return $false
  }
  $len = (Get-Item -LiteralPath $qr).Length
  if ($len -lt 64) {
    Log "qr upload skip: too small"
    return $false
  }
  try {
    $cfg = Get-OpsConfig
    if (-not $cfg) { throw "missing config.json" }
    $base = ([string]$cfg.api_base).TrimEnd('/')
    $secret = [string]$cfg.bot_secret
    if (-not $base -or -not $secret) { throw "api_base/bot_secret empty" }
    $bytes = [System.IO.File]::ReadAllBytes($qr)
    $url = "$base/api/ops/bot/agent/qr"
    Invoke-RestMethod -Uri $url -Method Post -Headers @{
      "X-Ops-Secret" = $secret
      "Content-Type" = "application/octet-stream"
      "User-Agent"   = "ibox-qq-watchdog"
    } -Body $bytes -TimeoutSec 25 | Out-Null
    Log ("qr uploaded bytes={0}" -f $bytes.Length)
    return $true
  } catch {
    Log ("qr upload fail: {0}" -f $_.Exception.Message)
    return $false
  }
}

Log "watchdog start interval=${IntervalSec}s cooldown=${CooldownSec}s host=$HostName"
Log "wake script: $Wake"
Log "cloud wake poll via config.json api_base + bot_secret"

while ($true) {
  try {
    $h = Test-Healthy
    $online = [bool]$h.ok
    $detail = if ($online) { "healthy" } else { [string]$h.why }

    $hb = Send-HeartbeatAndMaybeClaim -Online $online -Detail $detail
    $claim = $null
    if ($hb -and $hb.claim) { $claim = $hb.claim }

    if ($claim) {
      Log ("cloud WAKE claimed id={0}" -f $claim.id)
      $code = Invoke-WakeAll
      $h2 = Test-Healthy
      Complete-WakeClaim -Claim $claim -ExitCode $code -OnlineNow ([bool]$h2.ok)
      continue
    }

    if ($online) {
      Log "healthy + heartbeat ok"
    } else {
      Log ("UNHEALTHY: {0}" -f $detail)
      $since = ((Get-Date) - $script:lastWakeAt).TotalSeconds
      if ($since -lt $CooldownSec) {
        Log ("skip local wake, cooldown {0:N0}s left" -f ($CooldownSec - $since))
      } else {
        $code = Invoke-WakeAll
        $afterOk = [bool]((Test-Healthy).ok)
        if (-not $afterOk) {
          $qrLocal = Join-Path $BotDir "qrcode.png"
          if (Test-Path -LiteralPath $qrLocal) {
            [void](Upload-AgentQr)
          }
        }
        $null = Send-HeartbeatAndMaybeClaim -Online $afterOk -Detail ("after_local_wake exit=$code")
      }
    }
  } catch {
    Log ("watchdog error: {0}" -f $_.Exception.Message)
  }
  Start-Sleep -Seconds ([Math]::Max(15, $IntervalSec))
}
