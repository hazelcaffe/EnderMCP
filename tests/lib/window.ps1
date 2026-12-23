# Sends real window messages to one game window, found by process ID. It doesn't move the mouse or need focus,
# and Minecraft sees them exactly like a person's input. Usage: window.ps1 <pid> <action> [args]
param([int]$GamePid, [string]$Action, [int]$A = 0, [int]$B = 0)
$ErrorActionPreference = 'Stop'
Add-Type -TypeDefinition @'
using System; using System.Runtime.InteropServices;
public static class W {
  public delegate bool EnumProc(IntPtr h, IntPtr l);
  [StructLayout(LayoutKind.Sequential)] public struct RECT { public int L, T, R, B; }
  [DllImport("user32.dll")] static extern bool EnumWindows(EnumProc p, IntPtr l);
  [DllImport("user32.dll")] static extern uint GetWindowThreadProcessId(IntPtr h, out uint pid);
  [DllImport("user32.dll", CharSet = CharSet.Unicode)] static extern int GetClassName(IntPtr h, System.Text.StringBuilder s, int n);
  [DllImport("user32.dll")] static extern bool IsWindowVisible(IntPtr h);
  [DllImport("user32.dll")] public static extern bool PostMessage(IntPtr h, uint m, IntPtr w, IntPtr l);
  [DllImport("user32.dll")] public static extern bool GetClientRect(IntPtr h, out RECT r);
  [DllImport("user32.dll")] public static extern bool ShowWindow(IntPtr h, int c);
  [DllImport("user32.dll")] public static extern bool SetWindowPos(IntPtr h, IntPtr a, int x, int y, int w, int t, uint f);
  [DllImport("user32.dll")] public static extern IntPtr GetForegroundWindow();
  public static IntPtr Find(int pid) {
    IntPtr found = IntPtr.Zero;
    EnumWindows((h, l) => { uint p; GetWindowThreadProcessId(h, out p); var s = new System.Text.StringBuilder(64); GetClassName(h, s, 64);
      if (p == pid && s.ToString().StartsWith("GLFW") && IsWindowVisible(h)) { found = h; return false; } return true; }, IntPtr.Zero);
    return found;
  }
}
'@
$h = [W]::Find($GamePid)
if ($h -eq [IntPtr]::Zero) { throw "No game window for process $GamePid" }
function Pos([int]$x, [int]$y) { [IntPtr](($y -shl 16) -bor ($x -band 0xFFFF)) }
switch ($Action) {
  # A = virtual key, B = scan code including 0x100 for extended keys
  'key' {
    [void][W]::PostMessage($h, 0x100, [IntPtr]$A, [IntPtr](($B -shl 16) -bor 1)); Start-Sleep -Milliseconds 40
    [void][W]::PostMessage($h, 0x101, [IntPtr]$A, [IntPtr]([int64](($B -shl 16) -bor 1) -bor 0xC0000000L))
  }
  'click' {
    [void][W]::PostMessage($h, 0x200, [IntPtr]0, (Pos $A $B)); Start-Sleep -Milliseconds 40
    [void][W]::PostMessage($h, 0x201, [IntPtr]1, (Pos $A $B)); Start-Sleep -Milliseconds 40
    [void][W]::PostMessage($h, 0x202, [IntPtr]0, (Pos $A $B))
  }
  'move' { [void][W]::PostMessage($h, 0x200, [IntPtr]0, (Pos $A $B)) }
  # The button alone, without moving the pointer first
  'button' {
    [void][W]::PostMessage($h, 0x201, [IntPtr]1, (Pos 0 0)); Start-Sleep -Milliseconds 40
    [void][W]::PostMessage($h, 0x202, [IntPtr]0, (Pos 0 0))
  }
  'back' { [void][W]::ShowWindow($h, 6); Start-Sleep -Milliseconds 300; [void][W]::ShowWindow($h, 4); [void][W]::SetWindowPos($h, [IntPtr]1, 0, 0, 0, 0, 0x13) }
  'minimize' { [void][W]::ShowWindow($h, 7) }
  'restore' { [void][W]::ShowWindow($h, 4) }
  'resize' { [void][W]::SetWindowPos($h, [IntPtr]1, 0, 0, $A, $B, 0x12) }
  'info' { }
}
$r = New-Object W+RECT; [void][W]::GetClientRect($h, [ref]$r)
@{ width = $r.R; height = $r.B; focused = ([W]::GetForegroundWindow() -eq $h) } | ConvertTo-Json -Compress
