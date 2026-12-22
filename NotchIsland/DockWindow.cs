using System;
using System.Collections.Generic;
using System.Linq;
using System.Runtime.InteropServices;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Input;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Windows.Media.Effects;
using System.Windows.Shapes;
using System.Windows.Threading;
using NotchIsland.Services;
using WF = System.Windows.Forms;

namespace NotchIsland
{
    /// <summary>
    /// The taskbar, NotchPixel style: a slim dark notch hanging from the bottom edge with flared corners.
    /// Start, pinned and open apps (white line under the active one), the song playing, Wi-Fi / sound / battery,
    /// the clock and notifications. It reserves its space like a real taskbar, so maximised windows stop above it.
    /// </summary>
    public sealed class DockWindow : Window
    {
        private sealed class AppItem
        {
            public string LaunchPath;
            public string ExePath;
            public string AppId;
            public string Name;
            public bool Pinned;
            public readonly List<IntPtr> Windows = new List<IntPtr>();
            public Grid View;
            public Image Icon;
            public Border Indicator;
            public TranslateTransform Bounce;

            public bool Matches(string exe, string appId)
            {
                if (!string.IsNullOrEmpty(AppId) && !string.IsNullOrEmpty(appId))
                    return string.Equals(AppId, appId, StringComparison.OrdinalIgnoreCase);
                if (!string.IsNullOrEmpty(ExePath) && !string.IsNullOrEmpty(exe))
                    return string.Equals(ExePath, exe, StringComparison.OrdinalIgnoreCase);
                return false;
            }
        }

        private const double BarHeight = 48;
        private const double Corner = 16;
        private const double Ear = 12;
        private const double WindowHeight = 100;
        private const double FloatGap = 8; // space under the floating bar
        private const double SideRoom = 90; // room beside the bar for name labels
        private const double Slot = 44;
        private const double IconSize = 26;
        private const double BarPadding = 10;

        // ---- taskbar (AppBar) registration so Windows keeps maximised windows above us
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

        [DllImport("user32.dll", CharSet = CharSet.Unicode)]
        private static extern uint RegisterWindowMessage(string name);

        private const uint ABM_NEW = 0, ABM_REMOVE = 1, ABM_QUERYPOS = 2, ABM_SETPOS = 3;
        private const uint ABE_BOTTOM = 3;
        private const int ABN_POSCHANGED = 1, ABN_FULLSCREENAPP = 2;

        private static readonly Brush SoftRim = new LinearGradientBrush(Color.FromArgb(0x38, 0xFF, 0xFF, 0xFF), Color.FromArgb(0x14, 0xFF, 0xFF, 0xFF), 90);
        private static readonly Brush BrightRim = new LinearGradientBrush(Color.FromArgb(0xB0, 0xFF, 0xFF, 0xFF), Color.FromArgb(0x78, 0xFF, 0xFF, 0xFF), 90);
        private static readonly Brush HoverBrush = Frozen(Color.FromArgb(0x1E, 0xFF, 0xFF, 0xFF));
        private static readonly Brush RunningBrush = Frozen(Color.FromRgb(0x9A, 0x9A, 0xA2));
        private static readonly Brush GrayText = Frozen(Color.FromRgb(0xA8, 0xA8, 0xB0));
        private static readonly Brush GreenBrush = Frozen(Color.FromRgb(0x30, 0xD1, 0x58));
        private static readonly Brush RedBrush = Frozen(Color.FromRgb(0xFF, 0x45, 0x3A));

        private readonly Settings _settings;
        private readonly MainWindow _island;
        private readonly MediaService _media;

        private readonly Grid _root = new Grid();
        private readonly Grid _glassHost = new Grid { Background = Brushes.Black, IsHitTestVisible = false, Visibility = Visibility.Collapsed };
        private readonly Image _glassImage = new Image { Stretch = Stretch.Fill, HorizontalAlignment = HorizontalAlignment.Left, VerticalAlignment = VerticalAlignment.Top };
        private readonly Path _shape = new Path();
        private readonly Path _rim = new Path { IsHitTestVisible = false, StrokeThickness = 1 };
        private readonly StackPanel _items = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Bottom, Height = BarHeight };
        private readonly StackPanel _appsPanel = new StackPanel { Orientation = Orientation.Horizontal };
        private readonly Canvas _overlay = new Canvas { IsHitTestVisible = false };
        private readonly Border _label;
        private readonly TextBlock _labelText = new TextBlock { FontSize = 12, FontWeight = FontWeights.SemiBold, Foreground = Brushes.White };

        private readonly Grid _musicView;
        private readonly Border _musicArt;
        private readonly Path _musicPlay, _musicPause;
        private readonly ContentControl _netIcon = new ContentControl { VerticalAlignment = VerticalAlignment.Center };
        private readonly ContentControl _volIcon = new ContentControl { VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(10, 0, 0, 0) };
        private readonly StackPanel _battery = new StackPanel { Orientation = Orientation.Horizontal, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(10, 0, 0, 0) };
        private readonly Border _batteryFill = new Border { HorizontalAlignment = HorizontalAlignment.Left, CornerRadius = new CornerRadius(1.4), Width = 10 };
        private readonly TextBlock _clockTime = new TextBlock { FontSize = 12.5, FontWeight = FontWeights.SemiBold, HorizontalAlignment = HorizontalAlignment.Right };
        private readonly TextBlock _clockDate = new TextBlock { FontSize = 11, HorizontalAlignment = HorizontalAlignment.Right };

        private readonly TextBlock _languageName = new TextBlock { FontSize = 11.5, FontWeight = FontWeights.SemiBold, HorizontalAlignment = HorizontalAlignment.Center };
        private readonly TextBlock _languageRegion = new TextBlock { FontSize = 10.5, HorizontalAlignment = HorizontalAlignment.Center };
        private int _languageId = -1;

        private readonly List<AppItem> _apps = new List<AppItem>();
        private readonly ScreenSampler _sampler = new ScreenSampler();
        private readonly DispatcherTimer _refreshTimer, _activeTimer, _slowTimer, _glassTimer;

        // auto-hide: the bar slides below the screen edge and comes back when the pointer touches the bottom
        private const double HiddenOffset = BarHeight + FloatGap + 8;
        private readonly TranslateTransform _slide = new TranslateTransform();
        private readonly DispatcherTimer _edgeTimer;
        private bool _autoHide;
        private bool Floating => _settings.TaskbarShape != "Notch";
        private double Gap => Floating ? FloatGap : 0;
        private double BarTop => WindowHeight - BarHeight - Gap;
        private bool _shown = true;
        private bool _menuOpen;
        private bool _fullscreenApp;
        private DateTime _leftAt = DateTime.MaxValue;
        private DateTime _holdUntil;
        private double _glassBlurDip = 18;

        private IntPtr _hwnd;
        private uint _appBarMessage;
        private bool _appBarRegistered;
        private bool _fullscreen;
        private bool _glass;

        public DockWindow(Settings settings, MainWindow island)
        {
            _settings = settings;
            _island = island;
            _media = island.Media;

            Title = "Notch Island Taskbar";
            WindowStyle = WindowStyle.None;
            AllowsTransparency = true;
            Background = Brushes.Transparent;
            Topmost = true;
            ShowInTaskbar = false;
            ShowActivated = false;
            ResizeMode = ResizeMode.NoResize;
            FontFamily = new FontFamily("Segoe UI");
            Foreground = Brushes.White;
            TextOptions.SetTextRenderingMode(this, TextRenderingMode.Grayscale);
            Width = SystemParameters.PrimaryScreenWidth;
            Height = WindowHeight;
            Left = 0;
            Top = SystemParameters.PrimaryScreenHeight - WindowHeight;

            // ---- the notch shape
            RenderOptions.SetBitmapScalingMode(_glassImage, BitmapScalingMode.Linear);
            _glassHost.Children.Add(_glassImage);
            _shape.MouseRightButtonUp += (s, e) => { ShowBarMenu(); e.Handled = true; };

            _labelText.Margin = new Thickness(0);
            _label = new Border
            {
                Background = new SolidColorBrush(Color.FromArgb(0xF0, 0x1E, 0x1E, 0x22)),
                BorderBrush = new SolidColorBrush(Color.FromArgb(0x30, 0xFF, 0xFF, 0xFF)),
                BorderThickness = new Thickness(0.8),
                CornerRadius = new CornerRadius(8),
                Padding = new Thickness(10, 4, 10, 5),
                Child = _labelText,
                Visibility = Visibility.Collapsed
            };
            _overlay.Children.Add(_label);

            // ---- Start
            var logo = new UniformGrid { Rows = 2, Columns = 2, Width = 18, Height = 18 };
            for (int i = 0; i < 4; i++)
                logo.Children.Add(new Rectangle { Margin = new Thickness(0.9), RadiusX = 1.4, RadiusY = 1.4, Fill = new SolidColorBrush(Color.FromRgb(0xEC, 0xEC, 0xF2)) });
            Grid start = MakeButton(logo, Slot, "Start", Native.PressWindowsKey);
            start.MouseRightButtonUp += (s, e) => { ShowStartMenu(); e.Handled = true; };

            // ---- hidden icons and keyboard language, like Windows' own tray
            Grid hiddenIcons = MakeButton(Glyphs.Icon(Glyphs.ChevronUp, null, Brushes.White, 14, 1.5), 32, "Show hidden icons", TaskbarService.ShowHiddenIcons);
            hiddenIcons.MouseRightButtonUp += (s, e) => { ShowBarMenu(); e.Handled = true; };
            var language = new StackPanel();
            language.Children.Add(_languageName);
            language.Children.Add(_languageRegion);
            Grid languageView = MakeButton(language, double.NaN, "Keyboard language", () => Native.Press(Native.VK_LWIN, 0x20));
            ((Border)languageView.Children[0]).Padding = new Thickness(7, 0, 7, 0);

            // ---- music (art + play/pause)
            _musicArt = new Border { Width = 28, Height = 28, CornerRadius = new CornerRadius(7), Background = new SolidColorBrush(Color.FromRgb(0x2C, 0x2C, 0x2E)), VerticalAlignment = VerticalAlignment.Center };
            _musicPlay = new Path { Data = Geometry.Parse("M1,0 L1,13 L11,6.5 Z"), Fill = Brushes.White, Stroke = Brushes.White, StrokeThickness = 1.2, StrokeLineJoin = PenLineJoin.Round, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
            _musicPause = new Path { Data = Geometry.Parse("M0,0 H3.6 V13 H0 Z M7.4,0 H11 V13 H7.4 Z"), Fill = Brushes.White, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
            var playHost = new Grid { Width = 26, Height = 30 };
            playHost.Children.Add(_musicPlay);
            playHost.Children.Add(_musicPause);
            var musicRow = new StackPanel { Orientation = Orientation.Horizontal, VerticalAlignment = VerticalAlignment.Center };
            musicRow.Children.Add(_musicArt);
            musicRow.Children.Add(playHost);
            _musicView = MakeButton(musicRow, 66, null, () => _media.TogglePlayPause());
            _musicView.MouseEnter += (s, e) => ShowLabel(_media.Title + (string.IsNullOrEmpty(_media.Artist) ? "" : "  ·  " + _media.Artist), _musicView);

            // ---- Wi-Fi, sound, battery (opens Windows quick settings)
            var batteryShell = new Border
            {
                Width = 21,
                Height = 11,
                CornerRadius = new CornerRadius(3),
                BorderThickness = new Thickness(1.1),
                BorderBrush = new SolidColorBrush(Color.FromArgb(0xC0, 0xFF, 0xFF, 0xFF)),
                Padding = new Thickness(1.3),
                Child = _batteryFill,
                VerticalAlignment = VerticalAlignment.Center
            };
            _battery.Children.Add(batteryShell);
            _battery.Children.Add(new Border { Width = 1.6, Height = 4, CornerRadius = new CornerRadius(0, 1, 1, 0), Background = new SolidColorBrush(Color.FromArgb(0xC0, 0xFF, 0xFF, 0xFF)), VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(0.8, 0, 0, 0) });
            var tray = new StackPanel { Orientation = Orientation.Horizontal, VerticalAlignment = VerticalAlignment.Center };
            tray.Children.Add(_netIcon);
            tray.Children.Add(_volIcon);
            tray.Children.Add(_battery);
            Grid trayView = MakeButton(tray, double.NaN, "Wi-Fi, sound and battery", () => PressWinPlus(0x41));
            ((Border)trayView.Children[0]).Padding = new Thickness(10, 0, 10, 0);
            trayView.MouseWheel += (s, e) =>
            {
                _island.Volume.SetLevel(_island.Volume.Level + 0.02f * (e.Delta / 120f));
                e.Handled = true;
            };

            // ---- clock and notifications
            _clockDate.Foreground = GrayText;
            var clock = new StackPanel { VerticalAlignment = VerticalAlignment.Center };
            clock.Children.Add(_clockTime);
            clock.Children.Add(_clockDate);
            Grid clockView = MakeButton(clock, double.NaN, null, () => PressWinPlus(0x4E));
            ((Border)clockView.Children[0]).Padding = new Thickness(10, 0, 10, 0);
            Grid bell = MakeButton(Glyphs.Icon(Glyphs.Bell, null, Brushes.White, 16, 1.5), 40, "Notifications", () => PressWinPlus(0x4E));

            _items.Children.Add(start);
            _items.Children.Add(_appsPanel);
            _items.Children.Add(new Rectangle { Width = 1, Height = 22, Fill = new SolidColorBrush(Color.FromArgb(0x38, 0xFF, 0xFF, 0xFF)), Margin = new Thickness(8, 0, 8, 0), VerticalAlignment = VerticalAlignment.Center });
            _items.Children.Add(_musicView);
            _items.Children.Add(hiddenIcons);
            _items.Children.Add(languageView);
            _items.Children.Add(trayView);
            _items.Children.Add(clockView);
            _items.Children.Add(bell);
            _items.SizeChanged += (s, e) => FitWindow();

            _root.Children.Add(_glassHost);
            _root.Children.Add(_shape);
            _root.Children.Add(_rim);
            _root.Children.Add(_items);
            _root.Children.Add(_overlay);
            _root.RenderTransform = _slide;
            Content = _root;
            _autoHide = _settings.TaskbarAutoHide;

            // ---- pinned apps
            if (_settings.DockPins == null)
            {
                _settings.DockPins = ImportTaskbarPins();
                _settings.Save();
            }
            foreach (string pin in _settings.DockPins)
            {
                AppItem item = FromPin(pin);
                if (item != null) _apps.Add(item);
            }

            _refreshTimer = MakeTimer(1500, () => { if (!Smooth.Busy) RefreshWindows(); });
            _activeTimer = MakeTimer(300, () => { if (_shown && !Smooth.Busy) UpdateIndicators(); });
            _slowTimer = MakeTimer(2000, () => { if (!Smooth.Busy) OnSlowTick(); });
            _glassTimer = MakeTimer(120, () => { if (!Smooth.Busy) CaptureGlass(); });
            _edgeTimer = MakeTimer(40, CheckEdge);

            SourceInitialized += (s, e) =>
            {
                _hwnd = new WindowInteropHelper(this).Handle;
                Native.ChangeExStyle(_hwnd, Native.WS_EX_TOOLWINDOW | Native.WS_EX_NOACTIVATE, 0);
                HwndSource.FromHwnd(_hwnd)?.AddHook(WndProc);
                if (_autoHide) PlaceAppBar();
                else RegisterAppBar();
            };
            Loaded += (s, e) =>
            {
                _media.Changed += OnMediaChanged;
                _island.Volume.Changed += OnVolumeChanged;
                RefreshWindows();
                OnMediaChanged();
                OnSlowTick();
                ApplyTheme();
                UpdateShape();
                _refreshTimer.Start();
                _activeTimer.Start();
                _slowTimer.Start();
                if (_autoHide)
                {
                    _holdUntil = DateTime.Now.AddSeconds(2.5); // show it for a moment at start, then tuck it away
                    _edgeTimer.Start();
                }
            };
            Closed += (s, e) =>
            {
                _media.Changed -= OnMediaChanged;
                _island.Volume.Changed -= OnVolumeChanged;
                _refreshTimer.Stop();
                _activeTimer.Stop();
                _slowTimer.Stop();
                _glassTimer.Stop();
                _edgeTimer.Stop();
                _sampler.Dispose();
                RemoveAppBar();
            };
            Microsoft.Win32.SystemEvents.DisplaySettingsChanged += OnDisplayChanged;
            Closed += (s, e) => Microsoft.Win32.SystemEvents.DisplaySettingsChanged -= OnDisplayChanged;
        }

        // ================================================================= look

        public void ApplyTheme()
        {
            IslandTheme theme = _island.Theme;
            _glass = theme.Glass && !_settings.ShowInCaptures && Native.HideFromCapture(_hwnd, true);
            if (!_glass) Native.HideFromCapture(_hwnd, false);
            _glassHost.Background = _glass ? Brushes.Black : MainWindow.SeeThroughBrush;
            _glassImage.Visibility = _glass ? Visibility.Visible : Visibility.Collapsed;
            _shape.Fill = theme.DockFill;
            _glassBlurDip = theme.Blur + 4;
            _rim.Stroke = theme.BrightRim ? BrightRim : SoftRim;
            _rim.Visibility = theme.Rim || theme.Glass ? Visibility.Visible : Visibility.Collapsed;
            if (theme.Glass)
            {
                _glassHost.Visibility = Visibility.Visible;
                if (_glass) _glassTimer.Start();
                else _glassTimer.Stop();
                CaptureGlass();
            }
            else
            {
                _glassHost.Visibility = Visibility.Collapsed;
                _glassTimer.Stop();
            }
            UpdateShape();
        }

        /// <summary>The window is only as wide as the bar (plus room for labels): a small see-through window is much cheaper to draw.</summary>
        private void FitWindow()
        {
            double barWidth = _items.ActualWidth + 2 * BarPadding;
            double screenWidth = SystemParameters.PrimaryScreenWidth;
            double width = Math.Min(screenWidth, Math.Max(200, barWidth + 2 * (Ear + SideRoom)));
            if (Math.Abs(Width - width) > 0.5) Width = width;
            double left = (screenWidth - width) / 2;
            if (Math.Abs(Left - left) > 0.5) Left = left;
            UpdateShape();
        }

        private void UpdateShape()
        {
            double rootWidth = Width;
            double w = _items.ActualWidth + 2 * BarPadding;
            if (w <= 2 * BarPadding) return;
            double x = (rootWidth - w) / 2;
            double top = BarTop;
            _items.Margin = new Thickness(0, 0, 0, Gap);
            double scale = Math.Max(0, Math.Min(1, _settings.Corners));
            if (Floating)
            {
                double round = BarHeight / 2 * scale;
                var pill = new RectangleGeometry(new Rect(x, top, w, BarHeight), round, round);
                pill.Freeze();
                _shape.Data = pill;
                _rim.Data = pill;
                _glassHost.Clip = pill;
                return;
            }
            double corner = Math.Max(0.01, Corner * scale);
            double ear = Math.Max(0.01, Ear * scale);
            Geometry filled = NotchShape(x, top, w, WindowHeight, corner, ear, true);
            _shape.Data = filled;
            _rim.Data = NotchShape(x, top, w, WindowHeight, corner, ear, false);
            _glassHost.Clip = filled;
        }

        /// <summary>Rounded top corners, and corners that flare out into the bottom edge like a notch.</summary>
        private static Geometry NotchShape(double x, double top, double w, double bottom, double corner, double ear, bool closed)
        {
            var geometry = new StreamGeometry();
            using (StreamGeometryContext c = geometry.Open())
            {
                c.BeginFigure(new Point(x - ear, bottom), closed, closed);
                c.ArcTo(new Point(x, bottom - ear), new Size(ear, ear), 0, false, SweepDirection.Counterclockwise, true, true);
                c.LineTo(new Point(x, top + corner), true, true);
                c.ArcTo(new Point(x + corner, top), new Size(corner, corner), 0, false, SweepDirection.Clockwise, true, true);
                c.LineTo(new Point(x + w - corner, top), true, true);
                c.ArcTo(new Point(x + w, top + corner), new Size(corner, corner), 0, false, SweepDirection.Clockwise, true, true);
                c.LineTo(new Point(x + w, bottom - ear), true, true);
                c.ArcTo(new Point(x + w + ear, bottom), new Size(ear, ear), 0, false, SweepDirection.Counterclockwise, true, true);
            }
            geometry.Freeze();
            return geometry;
        }

        /// <summary>A bar button: rounded hover highlight, optional name label above it.</summary>
        private Grid MakeButton(FrameworkElement content, double width, string label, Action click)
        {
            var hover = new Border
            {
                Height = 38,
                CornerRadius = new CornerRadius(9),
                Background = Brushes.Transparent,
                VerticalAlignment = VerticalAlignment.Center,
                Margin = new Thickness(3, 0, 3, 0),
                Child = content
            };
            content.HorizontalAlignment = HorizontalAlignment.Center;
            content.VerticalAlignment = VerticalAlignment.Center;
            var view = new Grid { Height = BarHeight, Background = Brushes.Transparent, Cursor = Cursors.Hand };
            if (!double.IsNaN(width)) view.Width = width;
            view.Children.Add(hover);
            view.MouseEnter += (s, e) =>
            {
                hover.Background = HoverBrush;
                if (label != null) ShowLabel(label, view);
            };
            view.MouseLeave += (s, e) =>
            {
                hover.Background = Brushes.Transparent;
                _label.Visibility = Visibility.Collapsed;
            };
            view.MouseLeftButtonDown += (s, e) => { hover.RenderTransform = new ScaleTransform(0.92, 0.92); hover.RenderTransformOrigin = new Point(0.5, 0.5); };
            view.MouseLeftButtonUp += (s, e) =>
            {
                hover.RenderTransform = null;
                try { click?.Invoke(); } catch (Exception ex) { Log.Write(ex); }
                e.Handled = true;
            };
            return view;
        }

        private void ShowLabel(string text, FrameworkElement over)
        {
            if (string.IsNullOrWhiteSpace(text)) return;
            _labelText.Text = text.Length > 60 ? text.Substring(0, 59) + "…" : text;
            _label.Visibility = Visibility.Visible;
            _label.Measure(new Size(double.PositiveInfinity, double.PositiveInfinity));
            Point center = over.TranslatePoint(new Point(over.ActualWidth / 2, 0), _root);
            double maxLeft = (_root.ActualWidth > 0 ? _root.ActualWidth : Width) - _label.DesiredSize.Width - 4;
            double left = Math.Max(4, Math.Min(maxLeft, center.X - _label.DesiredSize.Width / 2));
            Canvas.SetLeft(_label, left);
            Canvas.SetTop(_label, BarTop - _label.DesiredSize.Height - 8);
        }

        // ================================================================= apps

        private static List<string> ImportTaskbarPins()
        {
            var pins = new List<string>();
            try
            {
                string folder = System.IO.Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData),
                    @"Microsoft\Internet Explorer\Quick Launch\User Pinned\TaskBar");
                if (System.IO.Directory.Exists(folder))
                    pins.AddRange(System.IO.Directory.GetFiles(folder, "*.lnk").OrderBy(f => f, StringComparer.OrdinalIgnoreCase));
            }
            catch (Exception ex) { Log.Write(ex); }

            if (!pins.Any(p => p.IndexOf("explorer", StringComparison.OrdinalIgnoreCase) >= 0))
                pins.Insert(0, System.IO.Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Windows), "explorer.exe"));
            return pins;
        }

        private AppItem FromPin(string path)
        {
            try
            {
                var item = new AppItem { LaunchPath = path, Pinned = true };
                const string appsFolder = "shell:AppsFolder\\";
                if (path.StartsWith(appsFolder, StringComparison.OrdinalIgnoreCase))
                {
                    item.AppId = path.Substring(appsFolder.Length);
                    item.Name = "App";
                }
                else if (path.EndsWith(".lnk", StringComparison.OrdinalIgnoreCase))
                {
                    if (!System.IO.File.Exists(path)) return null;
                    Shell.ReadShortcut(path, out string target, out string appId);
                    item.ExePath = target;
                    item.AppId = appId;
                    item.Name = System.IO.Path.GetFileNameWithoutExtension(path);
                }
                else
                {
                    if (!System.IO.File.Exists(path)) return null;
                    item.ExePath = path;
                    item.Name = path.EndsWith("explorer.exe", StringComparison.OrdinalIgnoreCase) ? "File Explorer" : Shell.FriendlyName(path);
                }
                MakeAppView(item, Shell.GetImage(path, 64, true));
                return item;
            }
            catch (Exception ex)
            {
                Log.Write(ex);
                return null;
            }
        }

        private void MakeAppView(AppItem item, ImageSource icon)
        {
            item.Bounce = new TranslateTransform();
            item.Icon = new Image
            {
                Source = icon,
                Width = IconSize,
                Height = IconSize,
                Stretch = Stretch.Uniform,
                RenderTransform = item.Bounce
            };
            RenderOptions.SetBitmapScalingMode(item.Icon, BitmapScalingMode.HighQuality);
            item.Indicator = new Border
            {
                Height = 3,
                Width = 6,
                CornerRadius = new CornerRadius(1.5),
                Background = RunningBrush,
                HorizontalAlignment = HorizontalAlignment.Center,
                VerticalAlignment = VerticalAlignment.Bottom,
                Margin = new Thickness(0, 0, 0, 3),
                Visibility = Visibility.Hidden,
                IsHitTestVisible = false
            };
            Grid view = MakeButton(item.Icon, Slot, null, () => OnAppClick(item));
            view.Children.Add(item.Indicator);
            view.MouseEnter += (s, e) =>
            {
                string name = item.Name;
                if ((string.IsNullOrEmpty(name) || name == "App") && item.Windows.Count > 0) name = Native.TitleOf(item.Windows[0]);
                ShowLabel(name, view);
            };
            view.MouseRightButtonUp += (s, e) => { ShowAppMenu(item); e.Handled = true; };
            item.View = view;
        }

        private void RefreshWindows()
        {
            List<AppWindow> windows = AppWindows.List();
            foreach (AppItem app in _apps) app.Windows.Clear();
            bool changed = false;

            foreach (AppWindow window in windows)
            {
                bool store = AppWindows.IsStoreAppFrame(window);
                string exe = store ? null : window.ExePath;
                string appId = window.AppId;
                if (exe == null && appId == null) continue;

                AppItem match = _apps.FirstOrDefault(a => a.Matches(exe, appId));
                if (match == null)
                {
                    string launch = store ? "shell:AppsFolder\\" + appId : exe;
                    match = new AppItem
                    {
                        ExePath = exe,
                        AppId = appId,
                        LaunchPath = launch,
                        Name = store || exe == null ? window.Title : Shell.FriendlyName(exe)
                    };
                    MakeAppView(match, Shell.GetImage(store ? launch : exe, 64, true));
                    _apps.Add(match);
                    changed = true;
                }
                if (match.Name == "App" && store) match.Name = window.Title;
                match.Windows.Add(window.Handle);
            }

            int before = _apps.Count;
            _apps.RemoveAll(a => !a.Pinned && a.Windows.Count == 0);
            if (_apps.Count != before) changed = true;

            if (changed || _appsPanel.Children.Count == 0) RebuildApps();
            UpdateIndicators();
        }

        private void RebuildApps()
        {
            _appsPanel.Children.Clear();
            foreach (AppItem app in _apps.Where(a => a.Pinned)) _appsPanel.Children.Add(app.View);
            foreach (AppItem app in _apps.Where(a => !a.Pinned)) _appsPanel.Children.Add(app.View);
        }

        /// <summary>Gray dot under open apps, a longer white line under the one you're using.</summary>
        private void UpdateIndicators()
        {
            IntPtr foreground = Native.GetForegroundWindow();
            UpdateLanguage(foreground);
            foreach (AppItem app in _apps)
            {
                bool active = app.Windows.Contains(foreground);
                bool running = app.Windows.Count > 0;
                app.Indicator.Visibility = running ? Visibility.Visible : Visibility.Hidden;
                double width = active ? 16 : 6;
                if (app.Indicator.Width != width) app.Indicator.Width = width;
                app.Indicator.Background = active ? Brushes.White : RunningBrush;
            }
        }

        /// <summary>"ENG / IN": the keyboard language of the app you're typing in.</summary>
        private void UpdateLanguage(IntPtr foreground)
        {
            int id = (int)(Native.GetKeyboardLayout(Native.GetWindowThreadProcessId(foreground, out _)).ToInt64() & 0xFFFF);
            if (id == 0 || id == _languageId) return;
            _languageId = id;
            try
            {
                var culture = System.Globalization.CultureInfo.GetCultureInfo(id);
                _languageName.Text = culture.ThreeLetterISOLanguageName.ToUpperInvariant();
                _languageRegion.Text = culture.IsNeutralCulture ? "" : new System.Globalization.RegionInfo(culture.Name).TwoLetterISORegionName;
            }
            catch { _languageName.Text = "KBD"; _languageRegion.Text = ""; }
        }

        private void OnAppClick(AppItem item)
        {
            if (item.Windows.Count == 0)
            {
                if (item.LaunchPath == null) return;
                Shell.Open(item.LaunchPath);
                Bounce(item);
                return;
            }
            IntPtr foreground = Native.GetForegroundWindow();
            if (item.Windows.Contains(foreground))
            {
                if (item.Windows.Count > 1)
                {
                    int index = item.Windows.IndexOf(foreground);
                    Native.BringToFront(item.Windows[(index + 1) % item.Windows.Count]);
                }
                else Native.ShowWindow(foreground, Native.SW_MINIMIZE);
            }
            else Native.BringToFront(item.Windows[0]);
            Dispatcher.BeginInvoke(new Action(UpdateIndicators), DispatcherPriority.Background);
        }

        private static void Bounce(AppItem item)
        {
            var animation = new DoubleAnimationUsingKeyFrames { Duration = TimeSpan.FromMilliseconds(700) };
            animation.KeyFrames.Add(new EasingDoubleKeyFrame(0, KeyTime.FromTimeSpan(TimeSpan.Zero)));
            animation.KeyFrames.Add(new EasingDoubleKeyFrame(-7, KeyTime.FromTimeSpan(TimeSpan.FromMilliseconds(160)), new QuadraticEase { EasingMode = EasingMode.EaseOut }));
            animation.KeyFrames.Add(new EasingDoubleKeyFrame(0, KeyTime.FromTimeSpan(TimeSpan.FromMilliseconds(320)), new QuadraticEase { EasingMode = EasingMode.EaseIn }));
            animation.KeyFrames.Add(new EasingDoubleKeyFrame(-3, KeyTime.FromTimeSpan(TimeSpan.FromMilliseconds(450)), new QuadraticEase { EasingMode = EasingMode.EaseOut }));
            animation.KeyFrames.Add(new EasingDoubleKeyFrame(0, KeyTime.FromTimeSpan(TimeSpan.FromMilliseconds(580)), new QuadraticEase { EasingMode = EasingMode.EaseIn }));
            item.Bounce.BeginAnimation(TranslateTransform.YProperty, animation);
        }

        private void TogglePin(AppItem item)
        {
            if (item.LaunchPath == null) return;
            if (item.Pinned)
            {
                item.Pinned = false;
                _settings.DockPins.RemoveAll(p => string.Equals(p, item.LaunchPath, StringComparison.OrdinalIgnoreCase));
                if (item.Windows.Count == 0) _apps.Remove(item);
            }
            else
            {
                item.Pinned = true;
                if (!_settings.DockPins.Contains(item.LaunchPath, StringComparer.OrdinalIgnoreCase)) _settings.DockPins.Add(item.LaunchPath);
            }
            _settings.Save();
            RebuildApps();
        }

        // ================================================================= menus

        private void ShowAppMenu(AppItem item)
        {
            _label.Visibility = Visibility.Collapsed;
            WF.ContextMenuStrip menu = DarkMenuColors.CreateMenu();
            menu.Items.Add(DarkMenuColors.Item(string.IsNullOrEmpty(item.Name) ? "App" : item.Name, null, false, false));
            menu.Items.Add(new WF.ToolStripSeparator());
            foreach (IntPtr window in item.Windows.Take(8))
            {
                string title = Native.TitleOf(window);
                if (title.Length > 46) title = title.Substring(0, 45) + "…";
                IntPtr captured = window;
                menu.Items.Add(DarkMenuColors.Item(title, () => Native.BringToFront(captured)));
            }
            if (item.Windows.Count > 0) menu.Items.Add(new WF.ToolStripSeparator());
            if (item.LaunchPath != null)
            {
                menu.Items.Add(DarkMenuColors.Item(item.Windows.Count > 0 ? "New window" : "Open", () =>
                {
                    Shell.Open(item.LaunchPath);
                    Bounce(item);
                }));
                menu.Items.Add(DarkMenuColors.Item(item.Pinned ? "Unpin from taskbar" : "Pin to taskbar", () => TogglePin(item)));
            }
            if (item.Windows.Count > 0)
            {
                menu.Items.Add(DarkMenuColors.Item(item.Windows.Count > 1 ? "Close all windows" : "Close window", () =>
                {
                    foreach (IntPtr window in item.Windows.ToList())
                        Native.PostMessage(window, Native.WM_CLOSE, IntPtr.Zero, IntPtr.Zero);
                }));
            }
            Popup(menu);
        }

        private void ShowStartMenu()
        {
            WF.ContextMenuStrip menu = DarkMenuColors.CreateMenu();
            menu.Items.Add(DarkMenuColors.Item("Open Start", Native.PressWindowsKey));
            menu.Items.Add(DarkMenuColors.Item("File Explorer", () => Shell.Open("explorer.exe")));
            menu.Items.Add(DarkMenuColors.Item("Settings", () => Shell.Open("ms-settings:")));
            menu.Items.Add(DarkMenuColors.Item("Quick settings", () => PressWinPlus(0x41)));
            menu.Items.Add(new WF.ToolStripSeparator());
            menu.Items.Add(DarkMenuColors.Item("Notch Island settings", () => App.Instance.ShowSettings()));
            Popup(menu);
        }

        private void ShowBarMenu()
        {
            WF.ContextMenuStrip menu = DarkMenuColors.CreateMenu();
            menu.Items.Add(DarkMenuColors.Item("Auto-hide (apps get the full screen)", () => App.Instance.SetTaskbarAutoHide(!_settings.TaskbarAutoHide), _settings.TaskbarAutoHide));
            menu.Items.Add(DarkMenuColors.Item("Hide Windows taskbar", () => App.Instance.SetTaskbarHidden(!_settings.HideTaskbar), _settings.HideTaskbar));
            menu.Items.Add(DarkMenuColors.Item("Use the Windows taskbar instead", () => App.Instance.SetDockEnabled(false)));
            menu.Items.Add(new WF.ToolStripSeparator());
            menu.Items.Add(DarkMenuColors.Item(_island.UserHidden ? "Show island" : "Hide island", () => _island.UserHidden = !_island.UserHidden));
            menu.Items.Add(DarkMenuColors.Item("Live wallpaper…", () => App.Instance.ShowSettings("Wallpaper")));
            menu.Items.Add(DarkMenuColors.Item("Taskbar settings…", () => App.Instance.ShowSettings("Taskbar")));
            menu.Items.Add(DarkMenuColors.Item("Exit Notch Island", () => App.Instance.ExitApp()));
            Popup(menu);
        }

        private static void PressWinPlus(byte key)
        {
            Native.keybd_event(Native.VK_LWIN, 0, 0, UIntPtr.Zero);
            Native.keybd_event(key, 0, 0, UIntPtr.Zero);
            Native.keybd_event(key, 0, Native.KEYEVENTF_KEYUP, UIntPtr.Zero);
            Native.keybd_event(Native.VK_LWIN, 0, Native.KEYEVENTF_KEYUP, UIntPtr.Zero);
        }

        // ================================================================= music, tray, clock

        private void OnMediaChanged()
        {
            bool has = _media.HasSession;
            _musicView.Visibility = has ? Visibility.Visible : Visibility.Collapsed;
            if (!has) return;
            _musicArt.Background = _media.Art != null
                ? new ImageBrush(_media.Art) { Stretch = Stretch.UniformToFill }
                : (Brush)new SolidColorBrush(Color.FromRgb(0x2C, 0x2C, 0x2E));
            _musicPlay.Visibility = _media.IsPlaying ? Visibility.Collapsed : Visibility.Visible;
            _musicPause.Visibility = _media.IsPlaying ? Visibility.Visible : Visibility.Collapsed;
        }

        private void OnVolumeChanged(float level, bool muted) => UpdateTray();

        private string _trayState;

        private void UpdateTray()
        {
            NetworkStatus.Get(out bool connected, out bool wifi);
            string state = $"{connected}{wifi}{_island.Volume.Muted || _island.Volume.Level <= 0.001}{_island.Power.HasBattery}{_island.Power.Percent}{_island.Power.PluggedIn}";
            if (state == _trayState) return; // nothing to redraw
            _trayState = state;
            _netIcon.Content = !connected
                ? Glyphs.Icon(Glyphs.Globe + " " + Glyphs.Slash, null, Brushes.White, 16, 1.4)
                : wifi ? Glyphs.Icon(Glyphs.Wifi, Glyphs.WifiDot, Brushes.White, 16, 1.6)
                       : Glyphs.Icon(Glyphs.Ethernet, null, Brushes.White, 16, 1.4);

            VolumeService volume = _island.Volume;
            string speaker = volume.Muted || volume.Level <= 0.001 ? Glyphs.Slash : Glyphs.SpeakerWaves;
            _volIcon.Content = Glyphs.Icon(speaker, Glyphs.Speaker, Brushes.White, 16, 1.5);

            PowerService power = _island.Power;
            _battery.Visibility = power.HasBattery ? Visibility.Visible : Visibility.Collapsed;
            _batteryFill.Width = Math.Max(1.5, 16 * power.Percent / 100.0);
            _batteryFill.Background = power.PluggedIn ? GreenBrush : power.Percent <= 20 ? RedBrush : Brushes.White;
        }

        private void OnSlowTick()
        {
            DateTime now = DateTime.Now;
            _clockTime.Text = now.ToString("h:mm tt");
            _clockDate.Text = now.ToShortDateString();
            UpdateTray();

            bool fullscreen = _fullscreen || Native.IsFullscreenAppRunning();
            _fullscreenApp = fullscreen;
            Visibility wanted = fullscreen ? Visibility.Hidden : Visibility.Visible;
            if (Visibility != wanted) Visibility = wanted;
            if (!fullscreen) Native.KeepOnTop(_hwnd);
        }

        // ================================================================= reserve space like a real taskbar

        private void RegisterAppBar()
        {
            try
            {
                _appBarMessage = RegisterWindowMessage("NotchIsland.Taskbar");
                var data = new APPBARDATA { cbSize = Marshal.SizeOf<APPBARDATA>(), hWnd = _hwnd, uCallbackMessage = _appBarMessage };
                SHAppBarMessage(ABM_NEW, ref data);
                _appBarRegistered = true;
            }
            catch (Exception ex) { Log.Write(ex); }
            PlaceAppBar();
        }

        private void PlaceAppBar()
        {
            double s = DpiScale();
            int screenWidth = (int)Math.Round(SystemParameters.PrimaryScreenWidth * s);
            int screenHeight = (int)Math.Round(SystemParameters.PrimaryScreenHeight * s);
            int barHeight = (int)Math.Round((BarHeight + Gap) * s);
            var data = new APPBARDATA
            {
                cbSize = Marshal.SizeOf<APPBARDATA>(),
                hWnd = _hwnd,
                uEdge = ABE_BOTTOM,
                rc = new Native.RECT { Left = 0, Right = screenWidth, Top = screenHeight - barHeight, Bottom = screenHeight }
            };
            if (_appBarRegistered)
            {
                try
                {
                    SHAppBarMessage(ABM_QUERYPOS, ref data);
                    data.rc.Top = data.rc.Bottom - barHeight;
                    SHAppBarMessage(ABM_SETPOS, ref data);
                }
                catch (Exception ex) { Log.Write(ex); }
            }
            Top = data.rc.Bottom / s - WindowHeight;
            FitWindow();
        }

        private void RemoveAppBar()
        {
            if (!_appBarRegistered) return;
            try
            {
                var data = new APPBARDATA { cbSize = Marshal.SizeOf<APPBARDATA>(), hWnd = _hwnd };
                SHAppBarMessage(ABM_REMOVE, ref data);
            }
            catch { }
            _appBarRegistered = false;
        }

        private void OnDisplayChanged(object sender, EventArgs e) => Dispatcher.BeginInvoke(new Action(PlaceAppBar));

        private IntPtr WndProc(IntPtr hwnd, int msg, IntPtr wParam, IntPtr lParam, ref bool handled)
        {
            if (_appBarMessage != 0 && msg == (int)_appBarMessage)
            {
                int code = wParam.ToInt32();
                if (code == ABN_POSCHANGED) Dispatcher.BeginInvoke(new Action(PlaceAppBar));
                else if (code == ABN_FULLSCREENAPP)
                {
                    _fullscreen = lParam != IntPtr.Zero;
                    Dispatcher.BeginInvoke(new Action(OnSlowTick));
                }
                handled = true;
            }
            return IntPtr.Zero;
        }

        // ================================================================= auto-hide

        /// <summary>Floating bar or notch: move everything and, when it isn't hiding, reserve the right amount of space.</summary>
        public void ApplyShape()
        {
            PlaceAppBar();
            UpdateShape();
            CaptureGlass();
        }

        public void SetAutoHide(bool autoHide)
        {
            _autoHide = autoHide;
            if (autoHide)
            {
                RemoveAppBar();
                PlaceAppBar();
                _holdUntil = DateTime.Now.AddSeconds(1.5);
                Reveal(true);
                _edgeTimer.Start();
            }
            else
            {
                _edgeTimer.Stop();
                Reveal(true);
                RegisterAppBar();
            }
        }

        /// <summary>Slides the bar up when the pointer touches the bottom edge, and away again when it leaves.</summary>
        private void CheckEdge()
        {
            if (!_autoHide || _hwnd == IntPtr.Zero) return;
            if (!Native.GetCursorPos(out Native.POINT p)) return;
            double s = DpiScale();
            double screenWidth = SystemParameters.PrimaryScreenWidth * s;
            double screenHeight = SystemParameters.PrimaryScreenHeight * s;
            bool onScreen = p.X >= 0 && p.X < screenWidth && p.Y >= 0 && p.Y < screenHeight + 2;
            bool atEdge = onScreen && p.Y >= screenHeight - 3;

            if (!_shown)
            {
                if (atEdge && !_fullscreenApp) Reveal(true);
                return;
            }

            double rootWidth = Width;
            double barWidth = _items.ActualWidth + 2 * BarPadding;
            double left = (Left + (rootWidth - barWidth) / 2) * s;
            double right = left + barWidth * s;
            double top = (Top + BarTop) * s;
            bool over = onScreen && p.Y >= top - 16 * s && p.X >= left - 40 * s && p.X <= right + 40 * s;

            if (over || atEdge || _menuOpen || DateTime.Now < _holdUntil || IsMouseCaptureWithin)
            {
                _leftAt = DateTime.MaxValue;
                return;
            }
            if (_leftAt == DateTime.MaxValue) _leftAt = DateTime.Now;
            else if ((DateTime.Now - _leftAt).TotalMilliseconds > 450) Reveal(false);
        }

        private void Reveal(bool show)
        {
            if (_shown == show) return;
            _shown = show;
            _leftAt = DateTime.MaxValue;
            if (show)
            {
                Native.KeepOnTop(_hwnd);
                UpdateIndicators();
                CaptureGlass();
            }
            else _label.Visibility = Visibility.Collapsed;
            var animation = new DoubleAnimation(show ? 0 : HiddenOffset, TimeSpan.FromMilliseconds(show ? 190 : 230))
            {
                EasingFunction = new CubicEase { EasingMode = show ? EasingMode.EaseOut : EasingMode.EaseIn }
            };
            _slide.BeginAnimation(TranslateTransform.YProperty, animation);
        }

        private void Popup(WF.ContextMenuStrip menu)
        {
            _menuOpen = true;
            _label.Visibility = Visibility.Collapsed;
            menu.Closed += (s, e) =>
            {
                _menuOpen = false;
                _holdUntil = DateTime.Now.AddMilliseconds(700);
            };
            DarkMenuColors.ShowAtCursor(menu);
        }

        // ================================================================= glass

        private void CaptureGlass()
        {
            if (!_glass || !IsVisible || !_shown) return;
            double s = DpiScale();
            try
            {
                double barWidth = _items.ActualWidth + 2 * BarPadding + 2 * Ear;
                double x = (Width - barWidth) / 2;
                double y = BarTop;
                const int factor = 4;
                _sampler.BlurRadius = Math.Max(1, (int)Math.Round(_glassBlurDip * s / factor / 1.7));
                _sampler.CaptureAsync(Dispatcher, (int)Math.Round((Left + x) * s), (int)Math.Round((Top + y) * s),
                    (int)Math.Round(barWidth * s), (int)Math.Round(BarHeight * s), factor, changed =>
                    {
                        if (!ReferenceEquals(_glassImage.Source, _sampler.Bitmap)) _glassImage.Source = _sampler.Bitmap;
                        _glassImage.Width = barWidth;
                        _glassImage.Height = BarHeight;
                        _glassImage.Margin = new Thickness(x, y, 0, 0);
                        _glassImage.Opacity = _sampler.Exposure;
                        _glassTimer.Interval = TimeSpan.FromMilliseconds(App.Instance.WallpaperMoving ? 66 : changed ? 120 : 360);
                    });
            }
            catch (Exception ex)
            {
                Log.Write(ex);
                _glassTimer.Stop();
            }
        }

        // ================================================================= helpers

        private DispatcherTimer MakeTimer(int ms, Action tick)
        {
            var timer = new DispatcherTimer(DispatcherPriority.Normal, Dispatcher) { Interval = TimeSpan.FromMilliseconds(ms) };
            timer.Tick += (s, e) =>
            {
                try { tick(); } catch (Exception ex) { Log.Write(ex); }
            };
            return timer;
        }

        private double DpiScale()
        {
            PresentationSource source = PresentationSource.FromVisual(this);
            return source?.CompositionTarget != null ? source.CompositionTarget.TransformToDevice.M11 : 1.0;
        }

        private static Brush Frozen(Color color)
        {
            var brush = new SolidColorBrush(color);
            brush.Freeze();
            return brush;
        }
    }
}
