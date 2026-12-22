using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Windows.Threading;
using WF = System.Windows.Forms;
using SD = System.Drawing;

namespace NotchIsland
{
    /// <summary>The wallpapers to pick from: two that come with the app, plus every file the user added.</summary>
    internal static class WallpaperLibrary
    {
        public static readonly string[] VideoTypes = { ".mp4", ".m4v", ".mov", ".wmv", ".avi", ".mkv", ".webm", ".mpg", ".mpeg" };
        public static readonly string[] PictureTypes = { ".jpg", ".jpeg", ".png", ".bmp", ".webp" };
        private static readonly string[] BuiltInNames = { "Aurora", "Silk" };

        public static string OpenFilter
        {
            get
            {
                string all = string.Join(";", VideoTypes.Concat(PictureTypes).Append(".gif").Select(t => "*" + t));
                return "Videos, GIFs and pictures|" + all + "|All files|*.*";
            }
        }

        private static string Folder => System.IO.Path.Combine(Settings.Folder, "wallpapers");

        public static bool IsVideo(string path) => VideoTypes.Contains(System.IO.Path.GetExtension(path), StringComparer.OrdinalIgnoreCase);
        public static bool IsGif(string path) => string.Equals(System.IO.Path.GetExtension(path), ".gif", StringComparison.OrdinalIgnoreCase);
        public static bool IsSupported(string path) => IsVideo(path) || IsGif(path) || PictureTypes.Contains(System.IO.Path.GetExtension(path), StringComparer.OrdinalIgnoreCase);
        public static bool IsBuiltIn(string path) => BuiltIns().Contains(path, StringComparer.OrdinalIgnoreCase);

        /// <summary>The preview picture of a built-in wallpaper; null for the user's own files.</summary>
        public static ImageSource Poster(string path)
        {
            if (!IsBuiltIn(path)) return null;
            using Stream resource = Assembly.GetExecutingAssembly().GetManifestResourceStream("NotchIsland.Wallpapers." + System.IO.Path.GetFileNameWithoutExtension(path) + ".jpg");
            if (resource == null) return null;
            return BitmapFrame.Create(resource, BitmapCreateOptions.None, BitmapCacheOption.OnLoad);
        }

        /// <summary>The wallpapers inside the exe, copied to the settings folder the first time they are needed.</summary>
        public static List<string> BuiltIns()
        {
            var files = new List<string>();
            foreach (string name in BuiltInNames)
            {
                string path = System.IO.Path.Combine(Folder, name + ".mp4");
                try
                {
                    using Stream resource = Assembly.GetExecutingAssembly().GetManifestResourceStream("NotchIsland.Wallpapers." + name + ".mp4");
                    if (resource == null) continue;
                    if (!File.Exists(path) || new FileInfo(path).Length != resource.Length)
                    {
                        Directory.CreateDirectory(Folder);
                        using FileStream file = File.Create(path);
                        resource.CopyTo(file);
                    }
                    files.Add(path);
                }
                catch (Exception ex)
                {
                    Log.Write(ex);
                    if (File.Exists(path)) files.Add(path);
                }
            }
            return files;
        }
    }

    /// <summary>
    /// A video, GIF or picture playing behind the desktop icons. It lives in a plain window that is placed inside
    /// Explorer's desktop, between the wallpaper and the icons, and it stops while you can't see it.
    /// </summary>
    public sealed class LiveWallpaper : IDisposable
    {
        /// <summary>The window handed to Explorer. It is "layered" where the newer Windows 11 desktop needs that.</summary>
        private sealed class HostWindow : WF.NativeWindow
        {
            public HostWindow(bool layered, int width, int height)
            {
                CreateHandle(new WF.CreateParams
                {
                    Caption = "Notch Island Wallpaper",
                    Style = unchecked((int)0x80000000) | 0x02000000,                // WS_POPUP | WS_CLIPCHILDREN
                    ExStyle = 0x08000000 | 0x80 | 0x20 | (layered ? 0x00080000 : 0), // no activate, tool window, click-through
                    X = 0, Y = 0, Width = width, Height = height
                });
                if (layered) SetLayeredWindowAttributes(Handle, 0, 255, 2);
            }
        }

        [DllImport("user32.dll", CharSet = CharSet.Unicode)] private static extern IntPtr FindWindowEx(IntPtr parent, IntPtr after, string cls, string title);
        [DllImport("user32.dll")] private static extern IntPtr SendMessageTimeout(IntPtr hwnd, uint msg, IntPtr wParam, IntPtr lParam, uint flags, uint timeout, out IntPtr result);
        [DllImport("user32.dll", SetLastError = true)] private static extern IntPtr SetParent(IntPtr child, IntPtr parent);
        [DllImport("user32.dll")] private static extern bool SetLayeredWindowAttributes(IntPtr hwnd, uint key, byte alpha, uint flags);
        [DllImport("user32.dll", CharSet = CharSet.Unicode)] private static extern bool SystemParametersInfo(uint action, uint param, string value, uint flags);
        [DllImport("user32.dll")] private static extern int GetSystemMetrics(int index);

        private const int GWL_STYLE = -16;
        private const int WS_CHILD = 0x40000000, WS_VISIBLE = 0x10000000;
        private const int WS_EX_NOREDIRECTIONBITMAP = 0x00200000;
        internal static int TestVariant;
        [DllImport("user32.dll")] private static extern IntPtr SetThreadDpiAwarenessContext(IntPtr c);
        [DllImport("user32.dll", SetLastError = true, CharSet = CharSet.Unicode)] private static extern IntPtr CreateWindowEx(int ex, string cls, string name, int style, int x, int y, int w, int h, IntPtr parent, IntPtr menu, IntPtr inst, IntPtr p);
        [DllImport("user32.dll")] private static extern bool DestroyWindow(IntPtr h);
        [DllImport("user32.dll")] private static extern bool GetLayeredWindowAttributes(IntPtr h, out uint k, out byte a, out uint f);
        internal static async System.Threading.Tasks.Task Probe(Action<string> save)
        {
            IntPtr progman = Native.FindWindow("Progman", null), icons = FindWindowEx(progman, IntPtr.Zero, "SHELLDLL_DefView", null), worker = FindWindowEx(progman, IntPtr.Zero, "WorkerW", null);
            void Red(IntPtr h) { using SD.Graphics g = SD.Graphics.FromHwnd(h); g.FillRectangle(SD.Brushes.Red, 0, 0, 2000, 2000); }
            App.Instance.SetWallpaper(false);
            var tops = new System.Text.StringBuilder();
            Native.EnumWindows((h, l) => { string c = Native.ClassOf(h); if (c == "WorkerW" || c == "Progman") tops.Append($"{c} {h} visible {Native.IsWindowVisible(h)}; "); return true; }, IntPtr.Zero);
            Log.Write("Top: " + tops);
            // "Static" white boxes (class paints itself), different styles and parents
            (string n, int ex, IntPtr parent, IntPtr after, bool late, bool hideWorker)[] cases =
            {
                ("0-plain-progman", 0, progman, icons, false, false),
                ("1-layered-progman", 0x80000, progman, icons, false, false),
                ("2-layered-progman-late", 0x80000, progman, icons, true, false),
                ("3-plain-worker", 0, worker, IntPtr.Zero, false, false),
                ("4-layered-progman-top", 0x80000, progman, IntPtr.Zero, false, false),
                ("5-layered-progman-noworker", 0x80000, progman, icons, false, true),
                ("6-plain-progman-noworker", 0, progman, icons, false, true),
                ("7-plain-defview", 0, icons, new IntPtr(1), false, false),
            };
            foreach (var c in cases)
            {
                IntPtr h = CreateWindowEx(c.ex, "Static", "HELLO", (c.late ? unchecked((int)0x80000000) : WS_CHILD) | WS_VISIBLE | 6, 0, 0, 600, 500, c.late ? IntPtr.Zero : c.parent, IntPtr.Zero, IntPtr.Zero, IntPtr.Zero);
                int err = Marshal.GetLastWin32Error();
                bool lay = (c.ex & 0x80000) != 0 && SetLayeredWindowAttributes(h, 0, 255, 2);
                if (c.late)
                {
                    SetParent(h, c.parent);
                    Native.SetWindowLong(h, GWL_STYLE, (Native.GetWindowLong(h, GWL_STYLE) & 0x7FFFFFFF) | WS_CHILD);
                }
                Native.SetWindowPos(h, c.after, 0, 0, 600, 500, 0x50);
                if (c.hideWorker) Native.ShowWindow(worker, 0);
                await System.Threading.Tasks.Task.Delay(700);
                GetLayeredWindowAttributes(h, out _, out byte al, out uint fl);
                Log.Write($"Probe {c.n}: hwnd {h} error {err} layered {lay} alpha {al} flags {fl} visible {Native.IsWindowVisible(h)}");
                save("8" + c.n);
                DestroyWindow(h);
                if (c.hideWorker) Native.ShowWindow(worker, 4);
                await System.Threading.Tasks.Task.Delay(200);
            }
            App.Instance.SetWallpaper(true);
        }
        internal IntPtr TestHost => _host?.Handle ?? IntPtr.Zero;
        private static readonly IntPtr HWND_BOTTOM = new IntPtr(1);

        private readonly Settings _settings;
        private readonly DispatcherTimer _watch;
        private HostWindow _host;
        private HwndSource _source;
        private Grid _root;
        private MediaElement _video;
        private Image _picture;

        private SD.Bitmap _gif;
        private WriteableBitmap _gifFrame;
        private DispatcherTimer _gifTimer;
        private int[] _gifDelays;
        private int _gifIndex;

        private bool _paused;
        private int _screenWidth, _screenHeight;
        private DateTime _retryAt;

        /// <summary>What went wrong with the current file, in words for the settings page. Null when it plays.</summary>
        public string Problem { get; private set; }
        public event Action StatusChanged;

        /// <summary>True while something on the wallpaper is moving (the glass then refreshes more often).</summary>
        public bool IsMoving => !_paused && Problem == null && (_video != null || _gifTimer != null);

        public LiveWallpaper(Settings settings)
        {
            _settings = settings;
            _watch = new DispatcherTimer { Interval = TimeSpan.FromSeconds(1) };
            _watch.Tick += (s, e) => { try { Watch(); } catch (Exception ex) { Log.Write(ex); } };
        }

        public void Start()
        {
            try
            {
                Attach();
                Load();
            }
            catch (Exception ex)
            {
                // At sign-in Explorer may still be starting: Watch tries again every few seconds.
                Log.Write(ex);
                SetProblem("The desktop isn't ready yet. Trying again in a moment.");
                _retryAt = DateTime.Now.AddSeconds(5);
            }
            _watch.Start();
        }

        // ================================================================= the window behind the icons

        private void Attach()
        {
            Detach();
            _screenWidth = GetSystemMetrics(0);
            _screenHeight = GetSystemMetrics(1);

            IntPtr progman = Native.FindWindow("Progman", null);
            if (progman == IntPtr.Zero) throw new InvalidOperationException("The desktop isn't ready yet.");

            // Ask Explorer to split the desktop, so there is room between the wallpaper and the icons.
            SendMessageTimeout(progman, 0x052C, new IntPtr(0xD), IntPtr.Zero, 0, 1000, out _);
            SendMessageTimeout(progman, 0x052C, new IntPtr(0xD), new IntPtr(1), 0, 1000, out _);

            // Newer Windows 11 (24H2 and later) keeps the icons and the wallpaper inside Progman; older ones use a separate WorkerW.
            bool raised = (Native.GetWindowLong(progman, Native.GWL_EXSTYLE) & WS_EX_NOREDIRECTIONBITMAP) != 0;
            IntPtr icons = FindWindowEx(progman, IntPtr.Zero, "SHELLDLL_DefView", null);
            IntPtr parent = IntPtr.Zero;
            if (raised) parent = progman;
            else
            {
                Native.EnumWindows((hwnd, l) =>
                {
                    if (FindWindowEx(hwnd, IntPtr.Zero, "SHELLDLL_DefView", null) != IntPtr.Zero)
                    {
                        IntPtr worker = FindWindowEx(IntPtr.Zero, hwnd, "WorkerW", null);
                        if (worker != IntPtr.Zero) parent = worker;
                    }
                    return true;
                }, IntPtr.Zero);
                if (parent == IntPtr.Zero) parent = progman;
            }

            if (raised && (TestVariant == 1 || TestVariant == 2))
            {
                IntPtr inner = FindWindowEx(progman, IntPtr.Zero, "WorkerW", null);
                if (inner != IntPtr.Zero) parent = inner;
                if (TestVariant == 1) raised = false;
            }
            _host = new HostWindow(raised, _screenWidth, _screenHeight);
            int style = Native.GetWindowLong(_host.Handle, GWL_STYLE);
            Native.SetWindowLong(_host.Handle, GWL_STYLE, (style & ~unchecked((int)0x80000000)) | WS_CHILD);
            if (SetParent(_host.Handle, parent) == IntPtr.Zero)
            {
                int error = Marshal.GetLastWin32Error();
                Detach();
                throw new InvalidOperationException("Windows didn't let the wallpaper into the desktop (" + error + ").");
            }

            if (raised)
            {
                // Moving a window into the desktop can drop its see-through setup; without it Windows draws nothing there.
                Native.ChangeExStyle(_host.Handle, 0x00080000, 0);
                SetLayeredWindowAttributes(_host.Handle, 0, 255, 2);
            }

            // The desktop starts at the top-left of all screens together; the main screen may sit further in.
            int x = -GetSystemMetrics(76), y = -GetSystemMetrics(77);
            IntPtr after = parent == progman && icons != IntPtr.Zero ? icons : IntPtr.Zero; // right under the icons
            Native.SetWindowPos(_host.Handle, after, x, y, _screenWidth, _screenHeight, Native.SWP_NOACTIVATE | 0x0040);
            if (raised)
            {
                IntPtr worker = FindWindowEx(progman, IntPtr.Zero, "WorkerW", null);
                if (worker != IntPtr.Zero)
                    Native.SetWindowPos(worker, HWND_BOTTOM, 0, 0, 0, 0, Native.SWP_NOMOVE | Native.SWP_NOSIZE | Native.SWP_NOACTIVATE);
            }

            _root = new Grid { Background = Brushes.Black };
            _source = new HwndSource(new HwndSourceParameters("Notch Island Wallpaper View")
            {
                ParentWindow = _host.Handle,
                WindowStyle = WS_CHILD | WS_VISIBLE,
                PositionX = 0,
                PositionY = 0,
                Width = _screenWidth,
                Height = _screenHeight
            });
            _source.CompositionTarget.BackgroundColor = Colors.Black;
            _source.RootVisual = _root;
        }

        private void Detach()
        {
            Unload();
            try { _source?.Dispose(); } catch { }
            _source = null;
            _root = null;
            if (_host != null)
            {
                try { if (_host.Handle != IntPtr.Zero && Native.IsWindow(_host.Handle)) _host.DestroyHandle(); } catch { }
                _host = null;
            }
        }

        // ================================================================= what plays

        public void Load()
        {
            Unload();
            SetProblem(null);
            if (_root == null) return;
            string path = _settings.WallpaperPath;
            if (string.IsNullOrEmpty(path))
            {
                path = WallpaperLibrary.BuiltIns().FirstOrDefault();
                _settings.WallpaperPath = path;
                _settings.Save();
            }
            if (path == null || !File.Exists(path))
            {
                SetProblem("This file isn't there any more. Add it again or pick another one.");
                return;
            }
            try
            {
                if (WallpaperLibrary.IsGif(path)) LoadGif(path);
                else if (WallpaperLibrary.IsVideo(path)) LoadVideo(path);
                else LoadPicture(path);
            }
            catch (Exception ex)
            {
                Log.Write(ex);
                SetProblem("This file couldn't be opened.");
            }
            ApplyOptions();
        }

        private void LoadVideo(string path)
        {
            var video = new MediaElement
            {
                LoadedBehavior = MediaState.Manual,
                UnloadedBehavior = MediaState.Manual,
                ScrubbingEnabled = false,
                Source = new Uri(path)
            };
            video.MediaEnded += (s, e) =>
            {
                video.Position = TimeSpan.Zero;
                video.Play();
            };
            video.MediaFailed += (s, e) =>
            {
                Log.Write("Wallpaper " + path + ": " + e.ErrorException);
                SetProblem("Windows can't play this video. MP4 (H.264) always works.");
            };
            _video = video;
            _root.Children.Add(video);
            _paused = false;
            video.Play();
        }

        private void LoadPicture(string path)
        {
            var image = new BitmapImage();
            image.BeginInit();
            image.CacheOption = BitmapCacheOption.OnLoad;
            image.DecodePixelWidth = _screenWidth;
            image.UriSource = new Uri(path);
            image.EndInit();
            image.Freeze();
            _picture = new Image { Source = image };
            RenderOptions.SetBitmapScalingMode(_picture, BitmapScalingMode.HighQuality);
            _root.Children.Add(_picture);
        }

        private void LoadGif(string path)
        {
            _gif = new SD.Bitmap(new MemoryStream(File.ReadAllBytes(path)));
            _gifFrame = new WriteableBitmap(_gif.Width, _gif.Height, 96, 96, PixelFormats.Bgr32, null);
            _picture = new Image { Source = _gifFrame };
            _root.Children.Add(_picture);

            int frames = _gif.GetFrameCount(SD.Imaging.FrameDimension.Time);
            _gifDelays = new int[Math.Max(1, frames)];
            byte[] delays = null;
            try { delays = _gif.GetPropertyItem(0x5100)?.Value; } catch { } // hundredths of a second per frame
            for (int i = 0; i < _gifDelays.Length; i++)
            {
                int ms = delays != null && delays.Length >= (i + 1) * 4 ? BitConverter.ToInt32(delays, i * 4) * 10 : 100;
                _gifDelays[i] = ms < 20 ? 100 : ms;
            }
            _gifIndex = 0;
            _paused = false;
            DrawGif();
            if (frames < 2) return;
            _gifTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(_gifDelays[0]) };
            _gifTimer.Tick += (s, e) =>
            {
                _gifIndex = (_gifIndex + 1) % _gifDelays.Length;
                _gifTimer.Interval = TimeSpan.FromMilliseconds(_gifDelays[_gifIndex]);
                DrawGif();
            };
            _gifTimer.Start();
        }

        private void DrawGif()
        {
            try
            {
                _gif.SelectActiveFrame(SD.Imaging.FrameDimension.Time, _gifIndex);
                SD.Imaging.BitmapData data = _gif.LockBits(new SD.Rectangle(0, 0, _gif.Width, _gif.Height),
                    SD.Imaging.ImageLockMode.ReadOnly, SD.Imaging.PixelFormat.Format32bppRgb);
                try { _gifFrame.WritePixels(new Int32Rect(0, 0, _gif.Width, _gif.Height), data.Scan0, data.Stride * data.Height, data.Stride); }
                finally { _gif.UnlockBits(data); }
            }
            catch (Exception ex)
            {
                Log.Write(ex);
                _gifTimer?.Stop();
            }
        }

        private void Unload()
        {
            _gifTimer?.Stop();
            _gifTimer = null;
            if (_video != null)
            {
                try { _video.Stop(); _video.Close(); } catch { }
                _video = null;
            }
            _picture = null;
            _gifFrame = null;
            _gif?.Dispose();
            _gif = null;
            _root?.Children.Clear();
        }

        /// <summary>Fill / Fit / Stretch and the sound, without reloading the file.</summary>
        public void ApplyOptions()
        {
            Stretch stretch = _settings.WallpaperFit switch
            {
                "Fit" => Stretch.Uniform,
                "Stretch" => Stretch.Fill,
                _ => Stretch.UniformToFill
            };
            foreach (FrameworkElement element in new FrameworkElement[] { _video, _picture })
            {
                if (element == null) continue;
                element.HorizontalAlignment = HorizontalAlignment.Center;
                element.VerticalAlignment = VerticalAlignment.Center;
            }
            if (_video != null)
            {
                _video.Stretch = stretch;
                _video.IsMuted = !_settings.WallpaperSound;
                _video.Volume = _settings.WallpaperSound ? 0.6 : 0;
            }
            if (_picture != null) _picture.Stretch = stretch;
            Watch();
        }

        private void SetProblem(string problem)
        {
            if (Problem == problem) return;
            Problem = problem;
            StatusChanged?.Invoke();
        }

        // ================================================================= once a second: still there? visible?

        private void Watch()
        {
            // Explorer restarted (our window went with it) or the screen size changed: build it again.
            bool gone = _host == null || !Native.IsWindow(_host.Handle);
            if (gone || GetSystemMetrics(0) != _screenWidth || GetSystemMetrics(1) != _screenHeight)
            {
                if (!_watch.IsEnabled || DateTime.Now < _retryAt) return;
                _retryAt = DateTime.Now.AddSeconds(5);
                Attach();
                Load();
                return;
            }

            bool pause = (_settings.WallpaperPauseCovered && DesktopCovered()) ||
                         (_settings.WallpaperPauseOnBattery && OnBattery());
            if (pause == _paused) return;
            _paused = pause;
            if (_video != null)
            {
                if (pause) _video.Pause();
                else _video.Play();
            }
            if (_gifTimer != null) _gifTimer.IsEnabled = !pause;
        }

        private static bool OnBattery()
        {
            try { return WF.SystemInformation.PowerStatus.PowerLineStatus == WF.PowerLineStatus.Offline; }
            catch { return false; }
        }

        /// <summary>A maximised or full-screen window hides the whole desktop: no reason to keep decoding video.</summary>
        private static bool DesktopCovered()
        {
            if (Native.IsFullscreenAppRunning()) return true;
            bool covered = false;
            Native.EnumWindows((hwnd, l) =>
            {
                if (!Native.IsZoomed(hwnd) || !Native.IsWindowVisible(hwnd) || Native.IsIconic(hwnd)) return true;
                if (Native.DwmGetWindowAttribute(hwnd, Native.DWMWA_CLOAKED, out int cloaked, 4) == 0 && cloaked != 0) return true;
                if (!Native.GetWindowRect(hwnd, out Native.RECT r) || r.Left > 0 || r.Top > 0 || r.Right <= 0 || r.Bottom <= 0) return true; // on another screen
                covered = true;
                return false;
            }, IntPtr.Zero);
            return covered;
        }

        /// <summary>Where the wallpaper ended up on the desktop, for the self test's log.</summary>
        internal string Describe()
        {
            var text = new System.Text.StringBuilder();
            void Walk(IntPtr parent, int depth)
            {
                IntPtr child = IntPtr.Zero;
                while ((child = FindWindowEx(parent, child, null, null)) != IntPtr.Zero && text.Length < 6000)
                {
                    Native.GetWindowRect(child, out Native.RECT r);
                    text.Append('\n').Append(' ', depth * 2).Append($"{Native.ClassOf(child)} '{Native.TitleOf(child)}' visible {Native.IsWindowVisible(child)} " +
                        $"style {Native.GetWindowLong(child, GWL_STYLE):X} ex {Native.GetWindowLong(child, Native.GWL_EXSTYLE):X} [{r.Left},{r.Top},{r.Right},{r.Bottom}]");
                    Walk(child, depth + 1);
                }
            }
            IntPtr progman = Native.FindWindow("Progman", null);
            text.Append($"Progman ex {Native.GetWindowLong(progman, Native.GWL_EXSTYLE):X}");
            Walk(progman, 1);
            return text.ToString();
        }

        public void Dispose()
        {
            _watch.Stop();
            Detach();
            // The normal wallpaper has to be painted again where the video was.
            try { SystemParametersInfo(0x0014, 0, null, 0); } catch { }
        }
    }
}
