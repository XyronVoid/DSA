using System;
using System.Collections.Generic;
using System.Diagnostics;

namespace NotchIsland.Services
{
    public sealed class AppWindow
    {
        public IntPtr Handle;
        public string ExePath;
        public string AppId;
        public string Title;
    }

    /// <summary>Lists the app windows a taskbar would show (visible, not tool windows, not hidden Store frames).</summary>
    public static class AppWindows
    {
        private static readonly Dictionary<uint, string> ExeByProcess = new Dictionary<uint, string>();
        private static readonly Dictionary<IntPtr, string> AppIdByWindow = new Dictionary<IntPtr, string>();
        private static readonly uint OwnProcess = (uint)Environment.ProcessId;

        public static List<AppWindow> List()
        {
            var result = new List<AppWindow>();
            var seen = new HashSet<IntPtr>();

            Native.EnumWindows((hwnd, lParam) =>
            {
                try
                {
                    if (!Native.IsWindowVisible(hwnd)) return true;
                    if (Native.GetWindow(hwnd, Native.GW_OWNER) != IntPtr.Zero) return true;
                    int ex = Native.GetWindowLong(hwnd, Native.GWL_EXSTYLE);
                    if ((ex & Native.WS_EX_TOOLWINDOW) != 0) return true;
                    if (Native.GetWindowTextLength(hwnd) == 0) return true;
                    if (Native.DwmGetWindowAttribute(hwnd, Native.DWMWA_CLOAKED, out int cloaked, 4) == 0 && cloaked != 0) return true;

                    string cls = Native.ClassOf(hwnd);
                    if (cls == "Progman" || cls == "WorkerW" || cls == "Shell_TrayWnd" || cls == "Shell_SecondaryTrayWnd" ||
                        cls == "Windows.UI.Core.CoreWindow") return true;

                    Native.GetWindowThreadProcessId(hwnd, out uint pid);
                    if (pid == OwnProcess) return true;

                    if (!ExeByProcess.TryGetValue(pid, out string exe))
                    {
                        exe = Shell.ProcessPathOf(hwnd, out _);
                        ExeByProcess[pid] = exe;
                    }
                    if (!AppIdByWindow.TryGetValue(hwnd, out string appId))
                    {
                        appId = Shell.GetWindowAppId(hwnd);
                        AppIdByWindow[hwnd] = appId;
                    }

                    seen.Add(hwnd);
                    result.Add(new AppWindow { Handle = hwnd, ExePath = exe, AppId = appId, Title = Native.TitleOf(hwnd) });
                }
                catch (Exception ex)
                {
                    Debug.WriteLine(ex);
                }
                return true;
            }, IntPtr.Zero);

            // Forget windows that closed.
            if (AppIdByWindow.Count > 400)
            {
                var stale = new List<IntPtr>();
                foreach (IntPtr h in AppIdByWindow.Keys) if (!seen.Contains(h)) stale.Add(h);
                foreach (IntPtr h in stale) AppIdByWindow.Remove(h);
            }
            if (ExeByProcess.Count > 400) ExeByProcess.Clear();

            return result;
        }

        public static bool IsStoreAppFrame(AppWindow window) =>
            window.ExePath != null && window.ExePath.EndsWith("ApplicationFrameHost.exe", StringComparison.OrdinalIgnoreCase);
    }
}
