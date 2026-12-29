# נכתב: 2026-12-29 23:00 (שעון ישראל)
# מתקין את שרת הבית למזגנים: מעתיק ל-Program Files, פותח את פורט 8080 בחומת האש,
# ויוצר משימה שמפעילה את השרת אוטומטית בכל הדלקה של המחשב (גם לפני שנכנסים ל-Windows).
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Windows.Forms
function Msg($t, $icon = 'Information') {
    [System.Windows.Forms.MessageBox]::Show($t, 'שרת הבית למזגנים', 'OK', $icon,
        'Button1', [System.Windows.Forms.MessageBoxOptions]::RtlReading -bor [System.Windows.Forms.MessageBoxOptions]::RightAlign) | Out-Null
}
try {
    $src = Join-Path $PSScriptRoot 'ACHomeServer'
    $dst = Join-Path $env:ProgramFiles 'ACHomeServer'
    $data = Join-Path $env:ProgramData 'ACHomeServer'
    $exe = Join-Path $dst 'ACHomeServer.exe'
    $task = 'ACHomeServer'

    Write-Host '>> עוצר גרסה קודמת (אם יש)...'
    if (Get-ScheduledTask -TaskName $task -ErrorAction SilentlyContinue) {
        Stop-ScheduledTask -TaskName $task -ErrorAction SilentlyContinue
        Unregister-ScheduledTask -TaskName $task -Confirm:$false
    }
    Get-Process ACHomeServer -ErrorAction SilentlyContinue | Stop-Process -Force
    Start-Sleep 2

    Write-Host '>> מעתיק קבצים...'
    if (Test-Path $dst) { Remove-Item $dst -Recurse -Force }
    Copy-Item $src $dst -Recurse
    New-Item -ItemType Directory -Force -Path $data | Out-Null

    Write-Host '>> חומת אש...'
    Get-NetFirewallRule -DisplayName 'ACHomeServer*' -ErrorAction SilentlyContinue | Remove-NetFirewallRule
    New-NetFirewallRule -DisplayName 'ACHomeServer web' -Direction Inbound -Protocol TCP -LocalPort 8080 -Action Allow -Profile Any | Out-Null
    New-NetFirewallRule -DisplayName 'ACHomeServer app' -Direction Inbound -Program $exe -Action Allow -Profile Any | Out-Null

    Write-Host '>> הפעלה אוטומטית בכל הדלקה...'
    $act = New-ScheduledTaskAction -Execute $exe -Argument ('"' + $data + '" 8080') -WorkingDirectory $dst
    $trg = New-ScheduledTaskTrigger -AtStartup
    $pri = New-ScheduledTaskPrincipal -UserId 'SYSTEM' -LogonType ServiceAccount -RunLevel Highest
    $set = New-ScheduledTaskSettingsSet -ExecutionTimeLimit ([TimeSpan]::Zero) -RestartCount 999 `
        -RestartInterval (New-TimeSpan -Minutes 1) -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries -StartWhenAvailable
    Register-ScheduledTask -TaskName $task -Action $act -Trigger $trg -Principal $pri -Settings $set | Out-Null
    Start-ScheduledTask -TaskName $task

    Write-Host '>> בודק שהשרת עלה...'
    $ok = $false
    for ($i = 0; $i -lt 20; $i++) {
        Start-Sleep 1
        try { Invoke-WebRequest 'http://localhost:8080/api/data' -UseBasicParsing -TimeoutSec 2 | Out-Null; $ok = $true; break } catch {}
    }
    if (-not $ok) { throw 'השרת לא עלה. נסה להפעיל מחדש את המחשב ולפתוח http://localhost:8080' }
    Start-Process 'http://localhost:8080'
    Msg ("✓ שרת הבית מותקן ופועל!`n`nעכשיו באפליקציה בטלפון:`nהגדרות ← 🖥️ שרת הבית ← 📤 שלח את כל ההגדרות למחשב`nואז הפעל את המתג ""התזמונים רצים במחשב"".`n`nדף הניהול:`nבבית ובחוץ (עם Tailscale): http://100.108.23.92:8080`nבמחשב הזה: http://localhost:8080")
} catch {
    Msg ("ההתקנה נעצרה:`n" + $_.Exception.Message) 'Error'
    exit 1
}
