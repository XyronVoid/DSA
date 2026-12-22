using System;
using System.Collections.Generic;
using System.IO;
using System.Runtime.InteropServices;
using System.Text;
using System.Text.Json;
using Microsoft.Win32;

namespace NotchIsland
{
    /// <summary>Win32 calls used by the island and the dock.</summary>
    internal static class Native
    {
        public const int GWL_EXSTYLE = -20;
        public const int WS_EX_TRANSPARENT = 0x00000020;
        public const int WS_EX_TOOLWINDOW = 0x00000080;
        public const int WS_EX_NOACTIVATE = 0x08000000;

        public static readonly IntPtr HWND_TOPMOST = new IntPtr(-1);
        public const uint SWP_NOSIZE = 0x0001;
        public const uint SWP_NOMOVE = 0x0002;
        public const uint SWP_NOACTIVATE = 0x0010;
        public const uint SWP_NOOWNERZORDER = 0x0200;

        public const int QUNS_BUSY = 2;
        public const int QUNS_RUNNING_D3D_FULL_SCREEN = 3;
        public const int QUNS_PRESENTATION_MODE = 4;

        public const int SW_MINIMIZE = 6;
        public const int SW_RESTORE = 9;
        public const int WM_CLOSE = 0x0010;
        public const int WM_HOTKEY = 0x0312;
        public const int WM_CLIPBOARDUPDATE = 0x031D;
        public const int DWMWA_EXTENDED_FRAME_BOUNDS = 9;
        public const int DWMWA_CLOAKED = 14;
        public const uint GW_OWNER = 4;
        public const uint MOD_ALT = 0x0001;
        public const uint MOD_CONTROL = 0x0002;
        public const uint MOD_SHIFT = 0x0004;
        public const uint MOD_NOREPEAT = 0x4000;
        public const byte VK_LWIN = 0x5B;
        public const uint KEYEVENTF_KEYUP = 0x0002;
        public const uint PROCESS_QUERY_LIMITED_INFORMATION = 0x1000;

        [StructLayout(LayoutKind.Sequential)]
        public struct POINT { public int X; public int Y; }

        [StructLayout(LayoutKind.Sequential)]
        public struct RECT { public int Left; public int Top; public int Right; public int Bottom; }

        public delegate bool EnumWindowsProc(IntPtr hWnd, IntPtr lParam);

        [DllImport("user32.dll", EntryPoint = "GetWindowLongW")]
        public static extern int GetWindowLong(IntPtr hWnd, int nIndex);

        [DllImport("user32.dll", EntryPoint = "SetWindowLongW")]
        public static extern int SetWindowLong(IntPtr hWnd, int nIndex, int dwNewLong);

        [DllImport("user32.dll")]
        [return: MarshalAs(UnmanagedType.Bool)]
        public static extern bool SetWindowPos(IntPtr hWnd, IntPtr hWndInsertAfter, int x, int y, int cx, int cy, uint flags);

        [DllImport("shell32.dll")]
        public static extern int SHQueryUserNotificationState(out int state);

        [DllImport("user32.dll")]
        [return: MarshalAs(UnmanagedType.Bool)]
        public static extern bool GetCursorPos(out POINT point);

        [DllImport("user32.dll")]
        public static extern IntPtr GetForegroundWindow();

        [DllImport("user32.dll")]
        [return: MarshalAs(UnmanagedType.Bool)]
        public static extern bool SetForegroundWindow(IntPtr hWnd);

        [DllImport("user32.dll")]
        [return: MarshalAs(UnmanagedType.Bool)]
        public static extern bool BringWindowToTop(IntPtr hWnd);

        [DllImport("user32.dll")]
        [return: MarshalAs(UnmanagedType.Bool)]
        public static extern bool ShowWindow(IntPtr hWnd, int nCmdShow);

        [DllImport("user32.dll")]
        [return: MarshalAs(UnmanagedType.Bool)]
        public static extern bool IsIconic(IntPtr hWnd);

        [DllImport("user32.dll")]
        [return: MarshalAs(UnmanagedType.Bool)]
        public static extern bool IsZoomed(IntPtr hWnd);

        [DllImport("user32.dll")]
        [return: MarshalAs(UnmanagedType.Bool)]
        public static extern bool IsWindowVisible(IntPtr hWnd);

        [DllImport("user32.dll")]
        [return: MarshalAs(UnmanagedType.Bool)]
        public static extern bool IsWindow(IntPtr hWnd);

        [DllImport("user32.dll")]
        [return: MarshalAs(UnmanagedType.Bool)]
        public static extern bool GetWindowRect(IntPtr hWnd, out RECT rect);

        [DllImport("user32.dll")]
        public static extern IntPtr GetWindow(IntPtr hWnd, uint cmd);

        [DllImport("user32.dll")]
        [return: MarshalAs(UnmanagedType.Bool)]
        public static extern bool EnumWindows(EnumWindowsProc proc, IntPtr lParam);

        [DllImport("user32.dll", CharSet = CharSet.Unicode)]
        public static extern int GetWindowTextLength(IntPtr hWnd);

        [DllImport("user32.dll", CharSet = CharSet.Unicode)]
        public static extern int GetWindowText(IntPtr hWnd, StringBuilder text, int maxCount);

        [DllImport("user32.dll", CharSet = CharSet.Unicode)]
        public static extern int GetClassName(IntPtr hWnd, StringBuilder text, int maxCount);

        [DllImport("user32.dll")]
        public static extern uint GetWindowThreadProcessId(IntPtr hWnd, out uint processId);

        [DllImport("user32.dll")]
        [return: MarshalAs(UnmanagedType.Bool)]
        public static extern bool AttachThreadInput(uint idAttach, uint idAttachTo, [MarshalAs(UnmanagedType.Bool)] bool attach);

        [DllImport("kernel32.dll")]
        public static extern uint GetCurrentThreadId();

        [DllImport("user32.dll")]
        [return: MarshalAs(UnmanagedType.Bool)]
        public static extern bool PostMessage(IntPtr hWnd, int msg, IntPtr wParam, IntPtr lParam);

        [DllImport("user32.dll")]
        [return: MarshalAs(UnmanagedType.Bool)]
        public static extern bool RegisterHotKey(IntPtr hWnd, int id, uint modifiers, uint vk);

        [DllImport("user32.dll")]
        [return: MarshalAs(UnmanagedType.Bool)]
        public static extern bool UnregisterHotKey(IntPtr hWnd, int id);

        [DllImport("user32.dll")]
        [return: MarshalAs(UnmanagedType.Bool)]
        public static extern bool AddClipboardFormatListener(IntPtr hWnd);

        [DllImport("user32.dll")]
        public static extern void keybd_event(byte vk, byte scan, uint flags, UIntPtr extraInfo);

        [DllImport("user32.dll", CharSet = CharSet.Unicode)]
        public static extern IntPtr FindWindow(string className, string windowName);

        [DllImport("dwmapi.dll")]
        public static extern int DwmGetWindowAttribute(IntPtr hWnd, int attribute, out RECT value, int size);

        [DllImport("dwmapi.dll")]
        public static extern int DwmGetWindowAttribute(IntPtr hWnd, int attribute, out int value, int size);

        [DllImport("kernel32.dll")]
        public static extern IntPtr OpenProcess(uint access, [MarshalAs(UnmanagedType.Bool)] bool inherit, uint processId);

        [DllImport("kernel32.dll", CharSet = CharSet.Unicode)]
        [return: MarshalAs(UnmanagedType.Bool)]
        public static extern bool QueryFullProcessImageName(IntPtr process, uint flags, StringBuilder name, ref int size);

        [DllImport("kernel32.dll")]
        [return: MarshalAs(UnmanagedType.Bool)]
        public static extern bool CloseHandle(IntPtr handle);

        // ------------------------------------------------------------------ helpers

        public static void ChangeExStyle(IntPtr hwnd, int add, int remove)
        {
            if (hwnd == IntPtr.Zero) return;
            int style = GetWindowLong(hwnd, GWL_EXSTYLE);
            int updated = (style | add) & ~remove;
            if (updated != style) SetWindowLong(hwnd, GWL_EXSTYLE, updated);
        }

        public static void KeepOnTop(IntPtr hwnd)
        {
            if (hwnd == IntPtr.Zero) return;
            SetWindowPos(hwnd, HWND_TOPMOST, 0, 0, 0, 0, SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE | SWP_NOOWNERZORDER);
        }

        public static string ClassOf(IntPtr hwnd)
        {
            var sb = new StringBuilder(256);
            GetClassName(hwnd, sb, sb.Capacity);
            return sb.ToString();
        }

        public static string TitleOf(IntPtr hwnd)
        {
            int length = GetWindowTextLength(hwnd);
            if (length <= 0) return "";
            var sb = new StringBuilder(length + 1);
            GetWindowText(hwnd, sb, sb.Capacity);
            return sb.ToString();
        }

        /// <summary>Desktop, wallpaper and taskbar windows: these never count as "an app on top".</summary>
        public static bool IsShellWindow(IntPtr hwnd)
        {
            string cls = ClassOf(hwnd);
            return cls == "Progman" || cls == "WorkerW" || cls == "Shell_TrayWnd" || cls == "Shell_SecondaryTrayWnd";
        }

        /// <summary>The visible frame of a window in screen pixels (without the invisible resize border).</summary>
        public static bool TryGetFrame(IntPtr hwnd, out RECT rect)
        {
            if (DwmGetWindowAttribute(hwnd, DWMWA_EXTENDED_FRAME_BOUNDS, out rect, Marshal.SizeOf<RECT>()) == 0) return true;
            return GetWindowRect(hwnd, out rect);
        }

        public static bool IsFullscreenAppRunning()
        {
            try
            {
                if (SHQueryUserNotificationState(out int state) == 0)
                    return state == QUNS_BUSY || state == QUNS_RUNNING_D3D_FULL_SCREEN || state == QUNS_PRESENTATION_MODE;
            }
            catch { }
            return false;
        }

        /// <summary>Brings a window to the front, even when Windows is strict about focus.</summary>
        public static void BringToFront(IntPtr hwnd)
        {
            if (IsIconic(hwnd)) ShowWindow(hwnd, SW_RESTORE);
            if (SetForegroundWindow(hwnd)) return;

            IntPtr foreground = GetForegroundWindow();
            uint foregroundThread = GetWindowThreadProcessId(foreground, out _);
            uint thisThread = GetCurrentThreadId();
            if (foregroundThread != thisThread)
            {
                AttachThreadInput(thisThread, foregroundThread, true);
                SetForegroundWindow(hwnd);
                BringWindowToTop(hwnd);
                AttachThreadInput(thisThread, foregroundThread, false);
            }
        }

        [DllImport("user32.dll")]
        [return: MarshalAs(UnmanagedType.Bool)]
        private static extern bool SetWindowDisplayAffinity(IntPtr hWnd, uint affinity);

        /// <summary>
        /// Leaves a window out of screen copies (Windows 10 2004 and later), so the glass sees what's behind the
        /// window instead of itself. Returns false when Windows can't do that.
        /// </summary>
        public static bool HideFromCapture(IntPtr hwnd, bool hide)
        {
            if (hwnd == IntPtr.Zero) return false;
            if (hide && Environment.OSVersion.Version.Build < 19041) return false; // older versions would paint it black
            return SetWindowDisplayAffinity(hwnd, hide ? 0x11u : 0u);
        }

        [DllImport("user32.dll")]
        public static extern IntPtr GetKeyboardLayout(uint thread);

        /// <summary>Presses keys together, like Win + Shift + S.</summary>
        public static void Press(params byte[] keys)
        {
            foreach (byte key in keys) keybd_event(key, 0, 0, UIntPtr.Zero);
            for (int i = keys.Length - 1; i >= 0; i--) keybd_event(keys[i], 0, KEYEVENTF_KEYUP, UIntPtr.Zero);
        }

        public static void PressWindowsKey()
        {
            keybd_event(VK_LWIN, 0, 0, UIntPtr.Zero);
            keybd_event(VK_LWIN, 0, KEYEVENTF_KEYUP, UIntPtr.Zero);
        }
    }

    public sealed class TodoItem
    {
        public string Text { get; set; } = "";
        public bool Done { get; set; }
    }

    public sealed class ReminderItem
    {
        public string Text { get; set; } = "";
        public DateTime Due { get; set; }
    }

    /// <summary>A website on the island's Web tab.</summary>
    public sealed class SiteItem
    {
        public string Name { get; set; } = "";
        public string Url { get; set; } = "";

        /// <summary>Turns what someone typed ("github.com") into a site, or null when it isn't a web address.</summary>
        public static SiteItem FromText(string text)
        {
            text = (text ?? "").Trim();
            if (text.Length == 0 || text.Contains(' ')) return null;
            if (text.IndexOf("://", StringComparison.Ordinal) < 0) text = "https://" + text;
            if (!Uri.TryCreate(text, UriKind.Absolute, out Uri uri)) return null;
            if ((uri.Scheme != Uri.UriSchemeHttp && uri.Scheme != Uri.UriSchemeHttps) || !uri.Host.Contains('.')) return null;
            string[] parts = uri.Host.Split('.');
            string name = parts[Math.Max(0, parts.Length - 2)];
            if (name.Length <= 3 && parts.Length > 2 && parts[parts.Length - 3] != "www") name = parts[parts.Length - 3]; // bbc.co.uk
            return new SiteItem { Name = char.ToUpperInvariant(name[0]) + name.Substring(1), Url = uri.AbsoluteUri };
        }

        public static List<SiteItem> Defaults() => new List<SiteItem>
        {
            new SiteItem { Name = "YT Music", Url = "https://music.youtube.com/" },
            new SiteItem { Name = "YouTube", Url = "https://www.youtube.com/" },
            new SiteItem { Name = "Spotify", Url = "https://open.spotify.com/" }
        };
    }

    /// <summary>Settings saved as JSON in %AppData%\NotchIsland.</summary>
    public sealed class Settings
    {
        public bool NotchStyle { get; set; }
        public string Theme { get; set; } = "Clear glass";
        public bool OpenOnHover { get; set; }
        public bool AutoHide { get; set; } = true;
        public bool DockEnabled { get; set; } = true;
        public bool HideTaskbar { get; set; }
        public int SettingsVersion { get; set; }
        public bool DayClockEnabled { get; set; }
        public double? DayClockLeft { get; set; }
        public double? DayClockTop { get; set; }
        public double DayClockScale { get; set; } = 1.0;
        public string DayClockStyle { get; set; } = "Futuristic";
        public string DayClockColor { get; set; } = "#FFFFFF";
        public double DayClockSpacing { get; set; } = 1.0;
        public double DayClockOpacity { get; set; } = 1.0;
        public string DayClockAlign { get; set; } = "Center";
        public bool DayClockShowDate { get; set; } = true;
        public bool DayClockShowTime { get; set; } = true;
        public bool DayClock24h { get; set; }
        public bool DayClockUppercase { get; set; } = true;
        public bool DayClockShadow { get; set; } = true;
        public string Visualizer { get; set; } = "Pixels";
        public double Corners { get; set; } = 1.0;
        public bool TaskbarAutoHide { get; set; } = true;
        public bool MediaOverApps { get; set; } = true;
        public bool HideInFullscreen { get; set; }
        /// <summary>Draw with the processor instead of the graphics chip. Null: not measured yet.</summary>
        public bool? SoftwareDrawing { get; set; }
        /// <summary>How Windows' taskbar was before we hid it. Kept on disk so it survives the app being force-closed.</summary>
        public bool? TaskbarWasAutoHide { get; set; }
        public List<string> DockPins { get; set; }
        /// <summary>"Floating": a rounded bar a little above the edge. "Notch": hangs from the bottom edge.</summary>
        /// <summary>On: the glass is plain see-through. Off: it blurs what's behind it, which leaves it out of screen copies.</summary>
        public bool ShowInCaptures { get; set; }
        public string TaskbarShape { get; set; } = "Floating";
        public List<SiteItem> Sites { get; set; }
        public List<string> AppShortcuts { get; set; }

        public bool WallpaperEnabled { get; set; }
        public string WallpaperPath { get; set; }
        public List<string> Wallpapers { get; set; }
        public string WallpaperFit { get; set; } = "Fill";
        public bool WallpaperSound { get; set; }
        public bool WallpaperPauseCovered { get; set; } = true;
        public bool WallpaperPauseOnBattery { get; set; }
        public List<TodoItem> Todos { get; set; } = new List<TodoItem>();
        public List<ReminderItem> Reminders { get; set; } = new List<ReminderItem>();

        public static string Folder =>
            Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "NotchIsland");

        private static string FilePath => Path.Combine(Folder, "settings.json");

        public static Settings Load()
        {
            try
            {
                if (File.Exists(FilePath))
                {
                    var loaded = JsonSerializer.Deserialize<Settings>(File.ReadAllText(FilePath));
                    if (loaded != null)
                    {
                        loaded.Todos ??= new List<TodoItem>();
                        loaded.Reminders ??= new List<ReminderItem>();
                        if (loaded.SettingsVersion < 4)
                        {
                            // Version 4: NotchPixel-style taskbar notch replaces Windows' taskbar, and the day clock is on.
                            loaded.HideTaskbar = true;
                            loaded.DockEnabled = true;
                            loaded.DayClockEnabled = true;
                            loaded.SettingsVersion = 4;
                            loaded.Save();
                        }
                        if (loaded.SettingsVersion < 5)
                        {
                            // Version 5: settings window; the notch taskbar auto-hides so apps get the full screen.
                            loaded.Theme = IslandTheme.Find(loaded.Theme).Name;
                            loaded.TaskbarAutoHide = true;
                            loaded.SettingsVersion = 5;
                            loaded.Save();
                        }
                        if (loaded.SettingsVersion < 6)
                        {
                            // Version 6: clear glass notch and floating glass taskbar.
                            loaded.Theme = "Clear glass";
                            loaded.NotchStyle = true;
                            loaded.TaskbarShape = "Floating";
                            loaded.SettingsVersion = 6;
                            loaded.Save();
                        }
                        loaded.FillGaps();
                        return loaded;
                    }
                }
            }
            catch (Exception ex) { Log.Write(ex); }
            var fresh = new Settings { HideTaskbar = true, DayClockEnabled = true, NotchStyle = true, SettingsVersion = 6 };
            fresh.FillGaps();
            return fresh;
        }

        private void FillGaps()
        {
            Sites ??= SiteItem.Defaults();
            AppShortcuts ??= new List<string>();
            Wallpapers ??= new List<string>();
        }

        public void Save()
        {
            try
            {
                Directory.CreateDirectory(Folder);
                File.WriteAllText(FilePath, JsonSerializer.Serialize(this, new JsonSerializerOptions { WriteIndented = true }));
            }
            catch (Exception ex) { Log.Write(ex); }
        }
    }

    /// <summary>Start with Windows, through the current user's Run key.</summary>
    internal static class AutoStart
    {
        private const string RunKey = @"Software\Microsoft\Windows\CurrentVersion\Run";
        private const string ValueName = "NotchIsland";

        public static bool IsEnabled
        {
            get
            {
                try
                {
                    using RegistryKey key = Registry.CurrentUser.OpenSubKey(RunKey, false);
                    return key?.GetValue(ValueName) != null;
                }
                catch { return false; }
            }
        }

        public static void Set(bool enabled)
        {
            try
            {
                using RegistryKey key = Registry.CurrentUser.OpenSubKey(RunKey, true) ?? Registry.CurrentUser.CreateSubKey(RunKey);
                if (enabled) key.SetValue(ValueName, "\"" + Environment.ProcessPath + "\"");
                else key.DeleteValue(ValueName, false);
            }
            catch (Exception ex) { Log.Write(ex); }
        }
    }

    /// <summary>
    /// Makes Windows' own taskbar disappear completely so only the dock shows: auto-hide gives the screen space back,
    /// and the taskbar window itself is hidden so it can't pop up at the bottom edge. Everything is restored on exit.
    /// </summary>
    internal static class TaskbarService
    {
        [StructLayout(LayoutKind.Sequential)]
        private struct APPBARDATA
        {
            public int cbSize;
            public IntPtr hWnd;
            public uint uCallbackMessage;
            public uint uEdge;
            public Native.RECT rc;
            public IntPtr lParam;
        }

        [DllImport("shell32.dll")]
        private static extern UIntPtr SHAppBarMessage(uint message, ref APPBARDATA data);

        private const uint ABM_GETSTATE = 4;
        private const uint ABM_SETSTATE = 10;
        private const int ABS_AUTOHIDE = 1;
        private const int ABS_ALWAYSONTOP = 2;
        private const int SW_HIDE = 0;
        private const int SW_SHOWNOACTIVATE = 4;

        private static bool? _originalAutoHide;
        private static bool _hidden;

        public static bool IsHidden => _hidden;

        private static DateTime _peekUntil;

        /// <summary>
        /// Opens Windows' own list of hidden icons. It belongs to the Windows taskbar, so that one is allowed
        /// back for a few seconds; <see cref="Enforce"/> puts it away again once the list closes.
        /// </summary>
        public static async void ShowHiddenIcons()
        {
            try
            {
                if (_hidden)
                {
                    _peekUntil = DateTime.Now.AddSeconds(4);
                    ShowTaskbars(true);
                    await System.Threading.Tasks.Task.Delay(250);
                }
                Native.Press(Native.VK_LWIN, 0x42);  // Win + B: the "^" button
                await System.Threading.Tasks.Task.Delay(200);
                Native.Press(0x0D);
            }
            catch (Exception ex) { Log.Write(ex); }
        }

        public static bool IsAutoHide
        {
            get
            {
                try
                {
                    var data = new APPBARDATA { cbSize = Marshal.SizeOf<APPBARDATA>(), hWnd = Native.FindWindow("Shell_TrayWnd", null) };
                    return (SHAppBarMessage(ABM_GETSTATE, ref data).ToUInt64() & ABS_AUTOHIDE) != 0;
                }
                catch { return false; }
            }
        }

        private static void SetAutoHide(bool autoHide)
        {
            try
            {
                var data = new APPBARDATA
                {
                    cbSize = Marshal.SizeOf<APPBARDATA>(),
                    hWnd = Native.FindWindow("Shell_TrayWnd", null),
                    lParam = new IntPtr(autoHide ? ABS_AUTOHIDE : ABS_ALWAYSONTOP)
                };
                SHAppBarMessage(ABM_SETSTATE, ref data);
            }
            catch (Exception ex) { Log.Write(ex); }
        }

        public static void SetHidden(bool hidden)
        {
            if (hidden == _hidden) return;
            if (hidden)
            {
                // A saved value means the last run was force-closed and left the taskbar hidden: today's state is ours, not the user's.
                Settings settings = App.Instance.Settings;
                if (_originalAutoHide == null) _originalAutoHide = settings.TaskbarWasAutoHide ?? IsAutoHide;
                settings.TaskbarWasAutoHide = _originalAutoHide;
                settings.Save();
                _hidden = true;
                SetAutoHide(true);
                ShowTaskbars(false);
            }
            else
            {
                _hidden = false;
                ShowTaskbars(true);
                SetAutoHide(_originalAutoHide ?? false);
                Forget();
            }
        }

        /// <summary>Called often while hidden: Windows likes to bring the taskbar back (after Start, display changes...).</summary>
        public static void Enforce()
        {
            if (!_hidden || DateTime.Now < _peekUntil || ShellFlyoutOpen()) return;
            ShowTaskbars(false);
        }

        /// <summary>Puts the taskbar back exactly as it was before Notch Island changed it.</summary>
        public static void Restore()
        {
            if (!_hidden && _originalAutoHide == null) return;
            _hidden = false;
            ShowTaskbars(true);
            if (_originalAutoHide.HasValue) SetAutoHide(_originalAutoHide.Value);
            Forget();
        }

        /// <summary>At start, when we are not going to hide the taskbar: undo what a force-closed run left behind.</summary>
        public static void RepairAfterCrash(Settings settings)
        {
            if (_hidden || !settings.TaskbarWasAutoHide.HasValue) return;
            ShowTaskbars(true);
            SetAutoHide(settings.TaskbarWasAutoHide.Value);
            settings.TaskbarWasAutoHide = null;
            settings.Save();
        }

        private static void Forget()
        {
            _originalAutoHide = null;
            Settings settings = App.Instance?.Settings;
            if (settings?.TaskbarWasAutoHide == null) return;
            settings.TaskbarWasAutoHide = null;
            settings.Save();
        }

        private static void ShowTaskbars(bool show)
        {
            try
            {
                var bars = new List<IntPtr>();
                Native.EnumWindows((hwnd, lParam) =>
                {
                    string cls = Native.ClassOf(hwnd);
                    if (cls == "Shell_TrayWnd" || cls == "Shell_SecondaryTrayWnd") bars.Add(hwnd);
                    return true;
                }, IntPtr.Zero);

                foreach (IntPtr bar in bars)
                {
                    bool visible = Native.IsWindowVisible(bar);
                    if (show && !visible) Native.ShowWindow(bar, SW_SHOWNOACTIVATE);
                    else if (!show && visible) Native.ShowWindow(bar, SW_HIDE);
                }
            }
            catch (Exception ex) { Log.Write(ex); }
        }

        /// <summary>Start menu, search, quick settings or notifications are open: leave the shell alone for now.</summary>
        private static bool ShellFlyoutOpen()
        {
            try
            {
                IntPtr fg = Native.GetForegroundWindow();
                if (fg == IntPtr.Zero) return false;
                string cls = Native.ClassOf(fg);
                // Not the taskbar itself: it also gets the focus when the last window is minimised, and must stay hidden then.
                if (cls == "Windows.UI.Core.CoreWindow" ||
                    cls == "XamlExplorerHostIslandWindow" || cls == "TopLevelWindowForOverflowXamlIsland" || cls == "NotifyIconOverflowWindow")
                    return true;
                string exe = Shell.ProcessPathOf(fg, out _) ?? "";
                string name = System.IO.Path.GetFileNameWithoutExtension(exe);
                return name.Equals("StartMenuExperienceHost", StringComparison.OrdinalIgnoreCase) ||
                       name.Equals("SearchHost", StringComparison.OrdinalIgnoreCase) ||
                       name.Equals("SearchApp", StringComparison.OrdinalIgnoreCase) ||
                       name.Equals("ShellExperienceHost", StringComparison.OrdinalIgnoreCase) ||
                       name.Equals("ShellHost", StringComparison.OrdinalIgnoreCase);
            }
            catch { return false; }
        }
    }

    internal static class Log
    {
        public static void Write(object message)
        {
            try
            {
                Directory.CreateDirectory(Settings.Folder);
                File.AppendAllText(Path.Combine(Settings.Folder, "error.log"),
                    DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss") + "  " + message + Environment.NewLine);
            }
            catch { }
        }
    }

    /// <summary>
    /// A real spring (like Apple's): stiffness from the response time, friction from the damping ratio.
    /// It keeps its speed when the target changes mid-way, so animations can be interrupted smoothly.
    /// </summary>
    internal sealed class Spring
    {
        public double Value;
        public double Velocity;
        public double Target;
        private readonly double _stiffness;
        private readonly double _friction;

        public Spring(double start, double response = 0.46, double dampingRatio = 0.7)
        {
            Value = Target = start;
            double omega = 2 * Math.PI / response;
            _stiffness = omega * omega;
            _friction = 2 * dampingRatio * omega;
        }

        public bool IsResting => Value == Target && Velocity == 0;

        public void Snap(double value)
        {
            Value = Target = value;
            Velocity = 0;
        }

        /// <summary>Advances the spring; returns false once it has settled.</summary>
        public bool Step(double dt)
        {
            if (IsResting) return false;
            double force = -_stiffness * (Value - Target) - _friction * Velocity;
            Velocity += force * dt;
            Value += Velocity * dt;
            if (Math.Abs(Value - Target) < 0.05 && Math.Abs(Velocity) < 1.0)
            {
                Value = Target;
                Velocity = 0;
                return false;
            }
            return true;
        }
    }
}
