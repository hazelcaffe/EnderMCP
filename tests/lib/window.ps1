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
  [DllImport("user32.dll")] static extern IntPtr GetWindow(IntPtr h, uint c);
  [DllImport("user32.dll")] static extern bool IsIconic(IntPtr h);
  [DllImport("user32.dll")] static extern int GetWindowTextLength(IntPtr h);
  [DllImport("user32.dll")] static extern bool SetForegroundWindow(IntPtr h);
  [DllImport("user32.dll")] static extern bool AttachThreadInput(uint a, uint b, bool on);
  [DllImport("kernel32.dll")] static extern uint GetCurrentThreadId();
  // Since 26.3 the window comes from SDL. Other programs use SDL too, so the process has to be Java.
  static bool IsGame(IntPtr h) {
    var s = new System.Text.StringBuilder(64); GetClassName(h, s, 64);
    if (s.ToString().StartsWith("GLFW")) return true;
    if (!s.ToString().StartsWith("SDL")) return false;
    uint pid; GetWindowThreadProcessId(h, out pid);
    try { return System.Diagnostics.Process.GetProcessById((int) pid).ProcessName.StartsWith("java"); } catch (ArgumentException) { return false; }
  }
  /** Gives the keyboard back to the window that had it before a game opened. The game stays visible. */
  public static void GiveBackFocus() {
    IntPtr now = GetForegroundWindow();
    if (now == IntPtr.Zero || !IsGame(now)) return;
    IntPtr next = now;
    while ((next = GetWindow(next, 2)) != IntPtr.Zero) if (IsWindowVisible(next) && !IsIconic(next) && GetWindowTextLength(next) > 0 && !IsGame(next)) break;
    if (next == IntPtr.Zero) return;
    uint pid, owner = GetWindowThreadProcessId(now, out pid), me = GetCurrentThreadId();
    AttachThreadInput(me, owner, true);
    SetForegroundWindow(next);
    AttachThreadInput(me, owner, false);
  }
  public static IntPtr Find(int pid) {
    IntPtr found = IntPtr.Zero;
    EnumWindows((h, l) => { uint p; GetWindowThreadProcessId(h, out p); 
      if (p == pid && IsWindowVisible(h) && IsGame(h)) { found = h; return false; } return true; }, IntPtr.Zero);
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
  # The person can go on working, and still watch: above other windows, but without the keyboard
  'aside' { [W]::GiveBackFocus(); foreach ($z in -1, -2) { [void][W]::SetWindowPos($h, [IntPtr]$z, 0, 0, 0, 0, 0x13) } }
  'resize' { [void][W]::SetWindowPos($h, [IntPtr]1, 0, 0, $A, $B, 0x12) }
  # What the X in the title bar sends
  'close' { [void][W]::PostMessage($h, 0x10, [IntPtr]0, [IntPtr]0) }
  'info' { }
}
$r = New-Object W+RECT; [void][W]::GetClientRect($h, [ref]$r)
@{ width = $r.R; height = $r.B; focused = ([W]::GetForegroundWindow() -eq $h) } | ConvertTo-Json -Compress
