# Runs a program on a Windows desktop of its own, so that the games it starts neither show up nor take the focus.
# headless.mjs uses it. The command line comes in ENDERMCP_HEADLESS. Everything that was started ends with this script or its parent.
param([int]$ParentPid)
$ErrorActionPreference = 'Stop'
Add-Type -TypeDefinition @'
using System; using System.ComponentModel; using System.Runtime.InteropServices;
public static class Headless {
  [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)] struct STARTUPINFO {
    public int cb; public string reserved, desktop, title; public int x, y, w, h, cw, ch, fill, flags; public short show, cbReserved; public IntPtr reserved2, stdin, stdout, stderr; }
  [StructLayout(LayoutKind.Sequential)] struct PROCESS_INFORMATION { public IntPtr process, thread; public int pid, tid; }
  [StructLayout(LayoutKind.Sequential)] struct LIMITS {
    public long processTime, jobTime; public uint flags; public UIntPtr min, max; public uint active; public UIntPtr affinity; public uint priority, scheduling;
    public ulong a, b, c, d, e, f; public UIntPtr processMemory, jobMemory, peakProcess, peakJob; }
  [DllImport("user32.dll", SetLastError = true, CharSet = CharSet.Unicode)] static extern IntPtr CreateDesktop(string name, IntPtr device, IntPtr mode, int flags, uint access, IntPtr security);
  [DllImport("kernel32.dll", SetLastError = true, CharSet = CharSet.Unicode)] static extern bool CreateProcess(string app, System.Text.StringBuilder line, IntPtr pa, IntPtr ta, bool inherit, uint flags,
    IntPtr env, string dir, ref STARTUPINFO si, out PROCESS_INFORMATION pi);
  [DllImport("kernel32.dll")] static extern IntPtr GetStdHandle(int n);
  [DllImport("kernel32.dll")] static extern bool SetHandleInformation(IntPtr h, int mask, int flags);
  [DllImport("kernel32.dll")] static extern IntPtr CreateJobObject(IntPtr security, string name);
  [DllImport("kernel32.dll", SetLastError = true)] static extern bool SetInformationJobObject(IntPtr job, int kind, ref LIMITS info, int size);
  [DllImport("kernel32.dll", SetLastError = true)] static extern bool AssignProcessToJobObject(IntPtr job, IntPtr process);
  [DllImport("kernel32.dll")] static extern uint ResumeThread(IntPtr thread);
  [DllImport("kernel32.dll")] static extern uint WaitForSingleObject(IntPtr h, uint ms);
  [DllImport("kernel32.dll")] static extern bool GetExitCodeProcess(IntPtr h, out int code);
  static void Check(bool ok) { if (!ok) throw new Win32Exception(Marshal.GetLastWin32Error()); }
  static IntPtr Std(int n) { IntPtr h = GetStdHandle(n); SetHandleInformation(h, 1, 1); return h; }
  public static int Run(string line, int parent) {
    Check(CreateDesktop("endermcp-tests", IntPtr.Zero, IntPtr.Zero, 0, 0x01FF, IntPtr.Zero) != IntPtr.Zero);
    IntPtr job = CreateJobObject(IntPtr.Zero, null);
    var limits = new LIMITS { flags = 0x2000 }; // kill on close
    Check(SetInformationJobObject(job, 9, ref limits, Marshal.SizeOf(typeof(LIMITS))));
    var si = new STARTUPINFO { desktop = "winsta0\\endermcp-tests", flags = 0x100, stdin = Std(-10), stdout = Std(-11), stderr = Std(-12) };
    si.cb = Marshal.SizeOf(typeof(STARTUPINFO));
    PROCESS_INFORMATION pi;
    Check(CreateProcess(null, new System.Text.StringBuilder(line), IntPtr.Zero, IntPtr.Zero, true, 4 /* suspended */, IntPtr.Zero, null, ref si, out pi));
    Check(AssignProcessToJobObject(job, pi.process));
    ResumeThread(pi.thread);
    var owner = System.Diagnostics.Process.GetProcessById(parent);
    while (WaitForSingleObject(pi.process, 1000) == 0x102) if (owner.HasExited) return 1;
    int code; GetExitCodeProcess(pi.process, out code);
    return code;
  }
}
'@
exit [Headless]::Run($env:ENDERMCP_HEADLESS, $ParentPid)
