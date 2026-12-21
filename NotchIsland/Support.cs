using System;
using System.IO;
using System.Runtime.InteropServices;
using Microsoft.Win32;

namespace NotchIsland
{
    /// <summary>Win32 calls the island needs.</summary>
    internal static class Native
    {
        public const int GWL_EXSTYLE = -20;
        public const int WS_EX_TOOLWINDOW = 0x00000080;
        public const int WS_EX_NOACTIVATE = 0x08000000;

        public static readonly IntPtr HWND_TOPMOST = new IntPtr(-1);
        public const uint SWP_NOSIZE = 0x0001;
        public const uint SWP_NOMOVE = 0x0002;
        public const uint SWP_NOACTIVATE = 0x0010;
        public const uint SWP_NOOWNERZORDER = 0x0200;

        // SHQueryUserNotificationState results
        public const int QUNS_BUSY = 2;                    // a full-screen app is in front
        public const int QUNS_RUNNING_D3D_FULL_SCREEN = 3; // a full-screen game
        public const int QUNS_PRESENTATION_MODE = 4;

        [DllImport("user32.dll", EntryPoint = "GetWindowLongW")]
        public static extern int GetWindowLong(IntPtr hWnd, int nIndex);

        [DllImport("user32.dll", EntryPoint = "SetWindowLongW")]
        public static extern int SetWindowLong(IntPtr hWnd, int nIndex, int dwNewLong);

        [DllImport("user32.dll")]
        [return: MarshalAs(UnmanagedType.Bool)]
        public static extern bool SetWindowPos(IntPtr hWnd, IntPtr hWndInsertAfter, int x, int y, int cx, int cy, uint flags);

        [DllImport("shell32.dll")]
        public static extern int SHQueryUserNotificationState(out int state);
    }

    /// <summary>Very small settings file in %AppData%\NotchIsland.</summary>
    public sealed class Settings
    {
        public bool NotchStyle { get; set; }

        public static string Folder =>
            Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "NotchIsland");

        private static string FilePath => Path.Combine(Folder, "settings.txt");

        public static Settings Load()
        {
            var settings = new Settings();
            try
            {
                if (File.Exists(FilePath))
                {
                    foreach (string line in File.ReadAllLines(FilePath))
                    {
                        string[] parts = line.Split('=', 2);
                        if (parts.Length != 2) continue;
                        if (parts[0].Trim() == "style") settings.NotchStyle = parts[1].Trim() == "notch";
                    }
                }
            }
            catch { }
            return settings;
        }

        public void Save()
        {
            try
            {
                Directory.CreateDirectory(Folder);
                File.WriteAllText(FilePath, "style=" + (NotchStyle ? "notch" : "island") + Environment.NewLine);
            }
            catch { }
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
        private double _stiffness;
        private double _friction;

        public Spring(double start, double response = 0.46, double dampingRatio = 0.7)
        {
            Value = Target = start;
            double omega = 2 * Math.PI / response;
            _stiffness = omega * omega;
            _friction = 2 * dampingRatio * omega;
        }

        public bool IsResting => Value == Target && Velocity == 0;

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
