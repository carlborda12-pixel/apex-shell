//! Scripts de PowerShell fijos. La interfaz solo elige uno por nombre y le pasa
//! argumentos, que llegan como variables de entorno (APX_ARG0, APX_ARG1…): nunca
//! se arma código con texto que venga de afuera.

use base64::Engine;
use std::process::Command;

#[cfg(windows)]
use std::os::windows::process::CommandExt;

const PRELUDE: &str = "$ProgressPreference='SilentlyContinue';$ErrorActionPreference='Stop';[Console]::OutputEncoding=[System.Text.Encoding]::UTF8;\n";

/// Estado de seguridad del PC (todo lo que se puede leer sin ser administrador).
const SHIELD: &str = r#"
$r = [ordered]@{}
function T($n, [scriptblock]$b) { try { $r[$n] = & $b } catch { $r[$n] = $null } }
$procs = @{}; Get-Process | ForEach-Object { $procs[[int]$_.Id] = $_.ProcessName }
T 'os' { $o = Get-CimInstance Win32_OperatingSystem; @{ caption = $o.Caption; version = $o.Version; build = $o.BuildNumber; boot = $o.LastBootUpTime.ToString('o') } }
T 'defender' { $m = Get-MpComputerStatus; @{ av = $m.AntivirusEnabled; rt = $m.RealTimeProtectionEnabled; age = $m.AntivirusSignatureAge; tamper = $m.IsTamperProtected; scan = $m.QuickScanAge } }
T 'av' { ,@(Get-CimInstance -Namespace root/SecurityCenter2 -ClassName AntiVirusProduct | ForEach-Object { @{ name = $_.displayName; state = $_.productState } }) }
T 'firewall' { ,@(Get-NetFirewallProfile | ForEach-Object { @{ name = [string]$_.Name; on = [bool]$_.Enabled } }) }
T 'hotfix' { $h = Get-HotFix | Where-Object { $_.InstalledOn } | Sort-Object InstalledOn -Descending | Select-Object -First 1; if ($h) { @{ id = $h.HotFixID; date = $h.InstalledOn.ToString('yyyy-MM-dd') } } }
T 'uac' { $k = Get-ItemProperty 'HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\Policies\System'; @{ lua = $k.EnableLUA; prompt = $k.ConsentPromptBehaviorAdmin; secure = $k.PromptOnSecureDesktop } }
T 'rdp' { (Get-ItemProperty 'HKLM:\SYSTEM\CurrentControlSet\Control\Terminal Server').fDenyTSConnections }
T 'smb1' { [bool](Get-Service -Name mrxsmb10 -ErrorAction SilentlyContinue) }
T 'secureboot' { (Get-ItemProperty 'HKLM:\SYSTEM\CurrentControlSet\Control\SecureBoot\State').UEFISecureBootEnabled }
T 'bitlocker' { (New-Object -ComObject Shell.Application).NameSpace("$env:SystemDrive\").Self.ExtendedProperty('System.Volume.BitLockerProtection') }
T 'admins' { ,@(Get-LocalGroupMember -SID 'S-1-5-32-544' | ForEach-Object { [string]$_.Name }) }
T 'isAdmin' { ([Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator) }
T 'user' { [Environment]::UserName }
T 'guest' { [bool](Get-LocalUser | Where-Object { $_.SID -like '*-501' -and $_.Enabled }) }
T 'autologon' { [string](Get-ItemProperty 'HKLM:\SOFTWARE\Microsoft\Windows NT\CurrentVersion\Winlogon').AutoAdminLogon }
T 'proxy' { $p = Get-ItemProperty 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Internet Settings'; @{ on = $p.ProxyEnable; server = $p.ProxyServer; pac = $p.AutoConfigURL } }
T 'hosts' { ,@(Get-Content "$env:SystemRoot\System32\drivers\etc\hosts" | Where-Object { $_ -match '^\s*[0-9a-fA-F:.]+\s+\S' } | ForEach-Object { $_.Trim() }) }
T 'dns' { ,@(Get-DnsClientServerAddress -AddressFamily IPv4 | Where-Object { $_.ServerAddresses } | ForEach-Object { @{ ifc = $_.InterfaceAlias; srv = @($_.ServerAddresses) } }) }
T 'rootca' {
  $own = @(Get-ChildItem 'HKCU:\Software\Microsoft\SystemCertificates\Root\Certificates' -ErrorAction SilentlyContinue | ForEach-Object { $_.PSChildName })
  ,@(Get-ChildItem Cert:\CurrentUser\Root | Where-Object { $own -contains $_.Thumbprint } | ForEach-Object { @{ s = $_.Subject; exp = $_.NotAfter.ToString('yyyy-MM-dd') } })
}
$keys = 'HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall\*','HKLM:\SOFTWARE\WOW6432Node\Microsoft\Windows\CurrentVersion\Uninstall\*','HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\*'
T 'programs' { ,@(Get-ItemProperty $keys -ErrorAction SilentlyContinue | Where-Object { $_.DisplayName -and -not $_.SystemComponent } | ForEach-Object { @{ n = [string]$_.DisplayName; v = [string]$_.DisplayVersion; p = [string]$_.Publisher } } | Sort-Object { $_.n } -Unique) }
T 'listen' { ,@(Get-NetTCPConnection -State Listen | Sort-Object LocalPort -Unique | ForEach-Object { @{ addr = [string]$_.LocalAddress; port = [int]$_.LocalPort; pid = [int]$_.OwningProcess; name = [string]$procs[[int]$_.OwningProcess] } }) }
T 'startup' { ,@(Get-CimInstance Win32_StartupCommand | ForEach-Object { @{ name = [string]$_.Name; cmd = [string]$_.Command; loc = [string]$_.Location } }) }
T 'tasks' { ,@(Get-ScheduledTask | Where-Object { $_.TaskPath -notlike '\Microsoft\*' -and [string]$_.State -ne 'Disabled' } | ForEach-Object { @{ name = $_.TaskName; path = $_.TaskPath; exec = ((@($_.Actions) | ForEach-Object { ("$($_.Execute) $($_.Arguments)").Trim() }) -join ' ; ') } }) }
$r | ConvertTo-Json -Depth 5 -Compress
"#;

/// Conexiones TCP establecidas, con el programa dueño de cada una.
const CONNS: &str = r#"
$p = @{}; Get-Process | ForEach-Object { $p[[int]$_.Id] = $_ }
$out = @(Get-NetTCPConnection -State Established -ErrorAction SilentlyContinue | Where-Object { $_.RemoteAddress -notmatch '^(127\.|::1$|0\.0\.0\.0|::$)' } | ForEach-Object {
  $pr = $p[[int]$_.OwningProcess]
  $path = $null; $desc = ''
  if ($pr) { try { $path = $pr.Path; $desc = [string]$pr.Description } catch { } }
  @{ ra = [string]$_.RemoteAddress; rp = [int]$_.RemotePort; pid = [int]$_.OwningProcess; name = $(if ($pr) { $pr.ProcessName } else { '?' }); path = $path; desc = $desc }
})
ConvertTo-Json -InputObject $out -Depth 3 -Compress
"#;

/// Apps del menú inicio (escritorio y tienda) para el lanzador.
const APPS: &str = r#"
ConvertTo-Json -InputObject @(Get-StartApps | ForEach-Object { @{ n = $_.Name; id = $_.AppID } }) -Compress
"#;

/// Certificado TLS de un sitio y su cadena.
const TLS: &str = r#"
$h = $env:APX_ARG0; $port = [int]$env:APX_ARG1
$script:errs = 'None'
$cb = [System.Net.Security.RemoteCertificateValidationCallback]{ param($s, $c, $ch, $e) $script:errs = [string]$e; $true }
$t = New-Object Net.Sockets.TcpClient
$ar = $t.BeginConnect($h, $port, $null, $null)
if (-not $ar.AsyncWaitHandle.WaitOne(7000)) { throw 'el sitio no responde' }
$t.EndConnect($ar)
$s = New-Object Net.Security.SslStream($t.GetStream(), $false, $cb)
$s.AuthenticateAsClient($h)
$c = New-Object Security.Cryptography.X509Certificates.X509Certificate2($s.RemoteCertificate)
$chain = New-Object Security.Cryptography.X509Certificates.X509Chain
$chain.ChainPolicy.RevocationMode = 'NoCheck'
[void]$chain.Build($c)
$sha = [Security.Cryptography.SHA256]::Create()
$list = @($chain.ChainElements | ForEach-Object {
  $x = $_.Certificate
  $bits = 0; try { $bits = $x.PublicKey.Key.KeySize } catch { }
  @{ subject = $x.GetNameInfo('SimpleName', $false); issuer = $x.GetNameInfo('SimpleName', $true); from = $x.NotBefore.ToUniversalTime().ToString('o'); to = $x.NotAfter.ToUniversalTime().ToString('o');
     alg = [string]$x.SignatureAlgorithm.FriendlyName; key = [string]$x.PublicKey.Oid.FriendlyName; bits = $bits;
     sha256 = (($sha.ComputeHash($x.RawData) | ForEach-Object { $_.ToString('X2') }) -join ':');
     sans = @($x.Extensions | Where-Object { $_.Oid.Value -eq '2.5.29.17' } | ForEach-Object { $_.Format($false) }) }
})
@{ host = $h; errs = $script:errs; protocol = [string]$s.SslProtocol; cipher = [string]$s.CipherAlgorithm; chain = $list } | ConvertTo-Json -Depth 5 -Compress
$s.Dispose(); $t.Close()
"#;

const PING: &str = r#"
ConvertTo-Json -InputObject @(Test-Connection -ComputerName $env:APX_ARG0 -Count 4 -ErrorAction SilentlyContinue | ForEach-Object { @{ ip = [string]$_.IPV4Address; ms = [int]$_.ResponseTime; ttl = [int]$_.ResponseTimeToLive } }) -Compress
"#;

const TRACE: &str = r#"
$o = & tracert.exe -d -h 24 -w 800 $env:APX_ARG0 2>&1 | ForEach-Object { [string]$_ }
ConvertTo-Json -InputObject @($o) -Compress
"#;

/// Puertos abiertos de un equipo (la interfaz solo permite ips privadas).
const PORTS: &str = r#"
$h = $env:APX_ARG0
$jobs = @()
foreach ($p in ($env:APX_ARG1 -split ',')) { $c = New-Object Net.Sockets.TcpClient; $jobs += ,@([int]$p, $c, $c.ConnectAsync($h, [int]$p)) }
Start-Sleep -Milliseconds 1200
$open = @(foreach ($j in $jobs) { $t = $j[2]; if ($t.IsCompleted -and -not $t.IsFaulted -and $j[1].Connected) { $j[0] }; try { $j[1].Close() } catch { } })
ConvertTo-Json -InputObject $open -Compress
"#;

/// Resuelve nombres con el dns del sistema (para detectar dns manipulado).
const RESOLVE: &str = r#"
$r = [ordered]@{}
foreach ($n in ($env:APX_ARG0 -split ',')) { try { $r[$n] = @([System.Net.Dns]::GetHostAddresses($n) | Where-Object { $_.AddressFamily -eq 'InterNetwork' } | ForEach-Object { $_.IPAddressToString }) } catch { $r[$n] = @() } }
$srv = @(Get-DnsClientServerAddress -AddressFamily IPv4 | Where-Object { $_.ServerAddresses } | ForEach-Object { $_.ServerAddresses } | Select-Object -Unique)
@{ answers = $r; servers = $srv } | ConvertTo-Json -Depth 4 -Compress
"#;

/// Firma digital, hash y datos de un ejecutable.
const FILEINFO: &str = r#"
$f = $env:APX_ARG0
$sig = Get-AuthenticodeSignature -FilePath $f
$i = Get-Item -LiteralPath $f
$v = $i.VersionInfo
@{ name = $i.Name; size = $i.Length; sha256 = (Get-FileHash -LiteralPath $f -Algorithm SHA256).Hash.ToLower(); md5 = (Get-FileHash -LiteralPath $f -Algorithm MD5).Hash.ToLower();
   status = [string]$sig.Status; signer = $(if ($sig.SignerCertificate) { $sig.SignerCertificate.GetNameInfo('SimpleName', $false) } else { '' });
   company = [string]$v.CompanyName; product = [string]$v.ProductName; desc = [string]$v.FileDescription; version = [string]$v.FileVersion;
   created = $i.CreationTime.ToString('yyyy-MM-dd'); path = $i.FullName } | ConvertTo-Json -Compress
"#;

/// Firma de varios ejecutables (programas que arrancan solos).
const SIGS: &str = r#"
$r = [ordered]@{}
foreach ($f in ($env:APX_ARG0 -split '\|')) { if ($f -and (Test-Path -LiteralPath $f)) { try { $s = Get-AuthenticodeSignature -FilePath $f; $r[$f] = @{ status = [string]$s.Status; signer = $(if ($s.SignerCertificate) { $s.SignerCertificate.GetNameInfo('SimpleName', $false) } else { '' }) } } catch { } } }
$r | ConvertTo-Json -Depth 3 -Compress
"#;

/// Corta internet a un programa con una regla del firewall de Windows (pide permiso de administrador).
const BLOCK: &str = r#"
$path = $env:APX_ARG0 -replace "'", "''"
$name = ($env:APX_ARG1 -replace '[^\w .-]', '').Trim()
$rule = "ApexDeck: bloquear $name"
$cmd = "New-NetFirewallRule -DisplayName '$rule' -Direction Outbound -Program '$path' -Action Block -Profile Any | Out-Null; New-NetFirewallRule -DisplayName '$rule' -Direction Inbound -Program '$path' -Action Block -Profile Any | Out-Null"
$enc = [Convert]::ToBase64String([Text.Encoding]::Unicode.GetBytes($cmd))
try { Start-Process powershell.exe -Verb RunAs -WindowStyle Hidden -Wait -ArgumentList '-NoProfile', '-EncodedCommand', $enc } catch { 'cancelado'; return }
[bool](Get-NetFirewallRule -DisplayName $rule -ErrorAction SilentlyContinue) | ConvertTo-Json -Compress
"#;

const UNBLOCK: &str = r#"
$rule = $env:APX_ARG0 -replace "'", "''"
if ($rule -notlike 'ApexDeck: *') { throw 'regla inválida' }
$enc = [Convert]::ToBase64String([Text.Encoding]::Unicode.GetBytes("Remove-NetFirewallRule -DisplayName '$rule'"))
try { Start-Process powershell.exe -Verb RunAs -WindowStyle Hidden -Wait -ArgumentList '-NoProfile', '-EncodedCommand', $enc } catch { 'cancelado'; return }
(-not [bool](Get-NetFirewallRule -DisplayName $env:APX_ARG0 -ErrorAction SilentlyContinue)) | ConvertTo-Json -Compress
"#;

const RULES: &str = r#"
ConvertTo-Json -InputObject @(Get-NetFirewallRule -DisplayName 'ApexDeck: *' -ErrorAction SilentlyContinue | Where-Object { $_.Direction -eq 'Outbound' } | ForEach-Object { @{ rule = $_.DisplayName; path = [string](($_ | Get-NetFirewallApplicationFilter).Program) } }) -Compress
"#;

/// Arranque con Windows (en segundo plano, en la bandeja).
const AUTOSTART: &str = r#"
$k = 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Run'
if ($env:APX_ARG1 -eq 'on') { Set-ItemProperty -Path $k -Name 'ApexDeck' -Value ('"' + $env:APX_ARG0 + '" --hidden') }
elseif ($env:APX_ARG1 -eq 'off') { Remove-ItemProperty -Path $k -Name 'ApexDeck' -ErrorAction SilentlyContinue }
[bool](Get-ItemProperty -Path $k -Name 'ApexDeck' -ErrorAction SilentlyContinue) | ConvertTo-Json -Compress
"#;

const LOCK: &str = "rundll32.exe user32.dll,LockWorkStation; 'true'";

fn script(name: &str) -> Option<&'static str> {
    Some(match name {
        "shield" => SHIELD,
        "conns" => CONNS,
        "apps" => APPS,
        "tls" => TLS,
        "ping" => PING,
        "trace" => TRACE,
        "ports" => PORTS,
        "resolve" => RESOLVE,
        "fileinfo" => FILEINFO,
        "sigs" => SIGS,
        "block" => BLOCK,
        "unblock" => UNBLOCK,
        "rules" => RULES,
        "autostart" => AUTOSTART,
        "lock" => LOCK,
        _ => return None,
    })
}

/// Ejecuta un script por nombre y devuelve lo que imprime (JSON en casi todos).
pub fn run(name: &str, args: &[String]) -> Result<String, String> {
    let body = script(name).ok_or_else(|| format!("script desconocido: {name}"))?;
    let full = format!("{PRELUDE}{body}");
    let utf16: Vec<u8> = full.encode_utf16().flat_map(|u| u.to_le_bytes()).collect();
    let enc = base64::engine::general_purpose::STANDARD.encode(utf16);
    let mut cmd = Command::new("powershell.exe");
    cmd.args(["-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-EncodedCommand", &enc]);
    for (i, a) in args.iter().enumerate().take(8) {
        cmd.env(format!("APX_ARG{i}"), a);
    }
    #[cfg(windows)]
    cmd.creation_flags(0x0800_0000); // sin ventana de consola
    let out = cmd.output().map_err(|e| format!("no se pudo ejecutar powershell: {e}"))?;
    let stdout = String::from_utf8_lossy(&out.stdout).trim().to_string();
    if !out.status.success() && stdout.is_empty() {
        let err = String::from_utf8_lossy(&out.stderr);
        let first = err.lines().find(|l| !l.trim().is_empty()).unwrap_or("error de powershell");
        return Err(first.trim().chars().take(240).collect());
    }
    Ok(stdout)
}

#[cfg(test)]
mod tests {
    #[test]
    fn known_scripts() {
        for n in ["shield", "conns", "apps", "tls", "ping", "trace", "ports", "resolve", "fileinfo", "sigs", "block", "unblock", "rules", "autostart", "lock"] {
            assert!(super::script(n).is_some(), "{n}");
        }
        assert!(super::script("rm").is_none());
    }
}
