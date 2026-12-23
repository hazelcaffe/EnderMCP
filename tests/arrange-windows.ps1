# Puts the windows of running test games into the corners of the screen, so that up to four can be watched at once:
#   powershell -ExecutionPolicy Bypass -File tests/arrange-windows.ps1 [-Minutes 240]
# It only moves games started from .mc-test, never takes the focus, and stops by itself.
param([int]$Minutes = 240)
Add-Type -AssemblyName System.Windows.Forms
Add-Type @'
using System; using System.Runtime.InteropServices;
public static class Win {
  [DllImport("user32.dll")] public static extern bool SetProcessDPIAware();
  [DllImport("user32.dll")] public static extern bool SetWindowPos(IntPtr w, IntPtr after, int x, int y, int cx, int cy, uint flags);
  [DllImport("user32.dll")] public static extern bool IsIconic(IntPtr w);
  [DllImport("user32.dll")] public static extern bool ShowWindow(IntPtr w, int how);
}
'@
[void][Win]::SetProcessDPIAware()
$area = [System.Windows.Forms.Screen]::PrimaryScreen.WorkingArea
$w = [int]($area.Width / 2); $h = [int]($area.Height / 2)
$names = 'top left', 'top right', 'bottom left', 'bottom right'
$corner = @{}   # process ID -> corner
$windows = @{}
$until = (Get-Date).AddMinutes($Minutes)
"Screen $($area.Width)x$($area.Height), each window ${w}x$h"
while ((Get-Date) -lt $until) {
  $games = @{}
  foreach ($p in Get-CimInstance Win32_Process -Filter "Name='java.exe' or Name='javaw.exe'" -Property ProcessId, CommandLine) {
    if ($p.CommandLine -match '\.mc-test[\\/]+instances[\\/]+([\w.-]+)') { $games[[int]$p.ProcessId] = $Matches[1] }
  }
  foreach ($id in @($corner.Keys)) { if (-not $games.ContainsKey($id)) { $corner.Remove($id) } }
  foreach ($id in $games.Keys) {
    if ($corner.ContainsKey($id) -and $windows.ContainsKey($id)) {
      # They are there to be watched.
      if ([Win]::IsIconic($windows[$id])) { [void][Win]::ShowWindow($windows[$id], 4) }
      continue
    }
    $process = Get-Process -Id $id -ErrorAction SilentlyContinue
    if (-not $process -or $process.MainWindowHandle -eq 0) { continue }
    $free = 0..3 | Where-Object { $corner.Values -notcontains $_ } | Select-Object -First 1
    if ($null -eq $free) { continue }   # a fifth game waits for a free corner
    $corner[$id] = $free
    $window = $windows[$id] = $process.MainWindowHandle
    if ([Win]::IsIconic($window)) { [void][Win]::ShowWindow($window, 4) }   # show without focus
    # 0x0010 = don't activate, 0x0040 = show. It goes to the top, but keyboard input stays where it was.
    foreach ($z in -1, -2) { [void][Win]::SetWindowPos($window, [IntPtr]$z, $area.X + ($free % 2) * $w, $area.Y + [Math]::Floor($free / 2) * $h, $w, $h, 0x0050) }
    "$(Get-Date -Format HH:mm:ss) $($games[$id]) -> $($names[$free])"
  }
  Start-Sleep -Seconds 3
}
