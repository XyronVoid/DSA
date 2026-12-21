using System;
using System.Collections.Generic;
using System.Linq;
using System.Runtime.InteropServices;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Windows.Media.Effects;
using System.Windows.Media.Imaging;
using System.Windows.Shapes;
using System.Windows.Threading;
using NotchIsland.Services;
using WF = System.Windows.Forms;

namespace NotchIsland
{
    /// <summary>
    /// A glossy, macOS-style dock for the bottom of the screen: pinned and open apps with magnification,
    /// running dots and bounce, plus now-playing, the clock, and the Recycle Bin.
    /// </summary>
    public sealed class DockWindow : Window
    {
        private enum Kind { Launcher, App, Separator, Music, Quick, Clock, Trash }

        private sealed class DockItem
        {
            public Kind Kind;
            public string LaunchPath;
            public string ExePath;
            public string AppId;
            public string Name;
            public bool Pinned;
            public readonly List<IntPtr> Windows = new List<IntPtr>();
            public FrameworkElement View;
            public Image Icon;
            public Ellipse Dot;
            public TranslateTransform Bounce;
            public double Size = BaseSize;
            public double TargetSize = BaseSize;
            public double FixedWidth;

            public bool Magnifies => Kind == Kind.Launcher || Kind == Kind.App || Kind == Kind.Trash;
            public double CurrentSlot => Magnifies ? Size + Gap : FixedWidth;
            public double BaseSlot => Magnifies ? BaseSize + Gap : FixedWidth;

            public bool Matches(string exe, string appId)
            {
                if (!string.IsNullOrEmpty(AppId) && !string.IsNullOrEmpty(appId))
                    return string.Equals(AppId, appId, StringComparison.OrdinalIgnoreCase);
                if (!string.IsNullOrEmpty(ExePath) && !string.IsNullOrEmpty(exe))
                    return string.Equals(ExePath, exe, StringComparison.OrdinalIgnoreCase);
                return false;
            }
        }

        private const double BaseSize = 48;
        private const double MaxSize = 76;
        private const double Gap = 8;
        private const double BarHeight = 64;
        private const double BarRadius = 22;
        private const double BarPadding = 8;
        private const double BottomGap = 8;
        private const double Sigma = 62;
        private const double DockHeight = 170;
        private const string RecycleBin = "::{645FF040-5081-101B-9F08-00AA002F954E}";

        [DllImport("shell32.dll", CharSet = CharSet.Unicode)]
        private static extern int SHEmptyRecycleBin(IntPtr hwnd, string rootPath, uint flags);

        private readonly Settings _settings;
        private readonly MediaService _media;
        private readonly Grid _root = new Grid();
        private readonly Grid _content = new Grid();
        private readonly TranslateTransform _slide = new TranslateTransform();
        private readonly Grid _glassHost = new Grid { IsHitTestVisible = false };
        private readonly Image _glassImage = new Image { Stretch = Stretch.Fill };
        private readonly Border _shadow;
        private readonly Border _bar;
        private readonly StackPanel _row = new StackPanel { Orientation = Orientation.Horizontal };
        private readonly Canvas _overlay = new Canvas { IsHitTestVisible = false };
        private readonly Border _label;
        private readonly TextBlock _labelText;
        private readonly List<DockItem> _apps = new List<DockItem>();
        private readonly List<DockItem> _ordered = new List<DockItem>();
        private readonly DockItem _launcher, _separator, _music, _quick, _clock, _trash;
        private readonly ScreenSampler _sampler = new ScreenSampler();
        private readonly DispatcherTimer _refreshTimer, _watchTimer, _glassTimer, _slowTimer;

        // music + clock widgets
        private readonly Border _musicArt;
        private readonly TextBlock _musicTitle;
        private readonly Path _musicPlay, _musicPause;
        private readonly TextBlock _clockTime, _clockDate;

        private IntPtr _hwnd;
        private bool _hovering, _hidden, _peeking, _clickThrough, _animating, _fullscreen;
        private int _peekTicks, _unpeekTicks;
        private double _mouseX;
        private double _lastFrame;
        private readonly System.Diagnostics.Stopwatch _clockWatch = System.Diagnostics.Stopwatch.StartNew();
        private DockItem _hoverItem;

        public DockWindow(Settings settings, MediaService media)
        {
            _settings = settings;
            _media = media;

            Title = "Notch Island Dock";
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
            Height = DockHeight;
            PositionWindow();

            // ---- glass bar
            _shadow = new Border
            {
                Height = BarHeight,
                CornerRadius = new CornerRadius(BarRadius),
                Background = new SolidColorBrush(Color.FromArgb(0x40, 0, 0, 0)),
                HorizontalAlignment = HorizontalAlignment.Center,
                VerticalAlignment = VerticalAlignment.Bottom,
                Margin = new Thickness(0, 0, 0, BottomGap),
                IsHitTestVisible = false,
                Effect = new DropShadowEffect { BlurRadius = 28, ShadowDepth = 6, Direction = 270, Opacity = 0.45, Color = Colors.Black }
            };

            _glassImage.Effect = new BlurEffect { Radius = 18, KernelType = KernelType.Gaussian, RenderingBias = RenderingBias.Performance };
            RenderOptions.SetBitmapScalingMode(_glassImage, BitmapScalingMode.HighQuality);
            _glassHost.Children.Add(_glassImage);

            var tint = new LinearGradientBrush { StartPoint = new Point(0, 0), EndPoint = new Point(0, 1) };
            tint.GradientStops.Add(new GradientStop(Color.FromArgb(0x70, 0x3A, 0x3A, 0x42), 0));
            tint.GradientStops.Add(new GradientStop(Color.FromArgb(0x80, 0x22, 0x22, 0x28), 0.5));
            tint.GradientStops.Add(new GradientStop(Color.FromArgb(0x99, 0x14, 0x14, 0x18), 1));
            var rim = new LinearGradientBrush { StartPoint = new Point(0, 0), EndPoint = new Point(0, 1) };
            rim.GradientStops.Add(new GradientStop(Color.FromArgb(0xB0, 0xFF, 0xFF, 0xFF), 0));
            rim.GradientStops.Add(new GradientStop(Color.FromArgb(0x30, 0xFF, 0xFF, 0xFF), 0.6));
            rim.GradientStops.Add(new GradientStop(Color.FromArgb(0x50, 0xFF, 0xFF, 0xFF), 1));
            var shine = new LinearGradientBrush { StartPoint = new Point(0, 0), EndPoint = new Point(0, 1) };
            shine.GradientStops.Add(new GradientStop(Color.FromArgb(0x55, 0xFF, 0xFF, 0xFF), 0));
            shine.GradientStops.Add(new GradientStop(Color.FromArgb(0x10, 0xFF, 0xFF, 0xFF), 0.42));
            shine.GradientStops.Add(new GradientStop(Color.FromArgb(0x00, 0xFF, 0xFF, 0xFF), 0.5));

            _bar = new Border
            {
                Height = BarHeight,
                CornerRadius = new CornerRadius(BarRadius),
                Background = tint,
                BorderBrush = rim,
                BorderThickness = new Thickness(1),
                HorizontalAlignment = HorizontalAlignment.Center,
                VerticalAlignment = VerticalAlignment.Bottom,
                Margin = new Thickness(0, 0, 0, BottomGap),
                Child = new Border { CornerRadius = new CornerRadius(BarRadius - 1), Background = shine, IsHitTestVisible = false }
            };
            _bar.MouseRightButtonUp += (s, e) => { ShowDockMenu(); e.Handled = true; };

            // The row has an almost invisible background so the whole magnified area keeps the mouse.
            _row.Background = new SolidColorBrush(Color.FromArgb(1, 0, 0, 0));
            _row.HorizontalAlignment = HorizontalAlignment.Center;
            _row.VerticalAlignment = VerticalAlignment.Bottom;
            _row.Margin = new Thickness(0, 0, 0, BottomGap + 2);

            _labelText = new TextBlock { FontSize = 12, FontWeight = FontWeights.SemiBold, Foreground = Brushes.White };
            _label = new Border
            {
                Background = new SolidColorBrush(Color.FromArgb(0xE6, 0x26, 0x26, 0x2A)),
                BorderBrush = new SolidColorBrush(Color.FromArgb(0x40, 0xFF, 0xFF, 0xFF)),
                BorderThickness = new Thickness(0.8),
                CornerRadius = new CornerRadius(8),
                Padding = new Thickness(10, 4, 10, 5),
                Child = _labelText,
                Visibility = Visibility.Collapsed
            };
            _overlay.Children.Add(_label);

            _content.RenderTransform = _slide;
            _content.Children.Add(_shadow);
            _content.Children.Add(_glassHost);
            _content.Children.Add(_bar);
            _content.Children.Add(_row);
            _content.Children.Add(_overlay);
            _root.Children.Add(_content);
            Content = _root;

            // ---- fixed items
            _launcher = new DockItem { Kind = Kind.Launcher, Name = "Start" };
            MakeIconView(_launcher, LauncherImage());
            _separator = new DockItem { Kind = Kind.Separator, FixedWidth = 18 };
            _separator.View = new Grid
            {
                Width = 18,
                Height = 44,
                VerticalAlignment = VerticalAlignment.Bottom,
                Margin = new Thickness(0, 0, 0, 8),
                Children = { new Rectangle { Width = 1, Fill = new SolidColorBrush(Color.FromArgb(0x60, 0xFF, 0xFF, 0xFF)), HorizontalAlignment = HorizontalAlignment.Center } }
            };

            _music = new DockItem { Kind = Kind.Music, FixedWidth = 0 };
            _musicArt = new Border { Width = 38, Height = 38, CornerRadius = new CornerRadius(9), Background = new SolidColorBrush(Color.FromRgb(0x2C, 0x2C, 0x2E)) };
            _musicTitle = new TextBlock { FontSize = 12, FontWeight = FontWeights.SemiBold, TextTrimming = TextTrimming.CharacterEllipsis, MaxWidth = 92, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(8, 0, 4, 0) };
            _musicPlay = new Path { Data = Geometry.Parse("M1,0 L1,14 L12,7 Z"), Fill = Brushes.White, Stroke = Brushes.White, StrokeThickness = 1.5, StrokeLineJoin = PenLineJoin.Round };
            _musicPause = new Path { Data = Geometry.Parse("M0,0 H4 V14 H0 Z M8,0 H12 V14 H8 Z"), Fill = Brushes.White, Stroke = Brushes.White, StrokeThickness = 1.2, StrokeLineJoin = PenLineJoin.Round };
            var playButton = new Grid { Width = 30, Height = 30, Background = Brushes.Transparent, Cursor = Cursors.Hand, VerticalAlignment = VerticalAlignment.Center };
            playButton.Children.Add(_musicPlay);
            playButton.Children.Add(_musicPause);
            _musicPlay.HorizontalAlignment = _musicPause.HorizontalAlignment = HorizontalAlignment.Center;
            _musicPlay.VerticalAlignment = _musicPause.VerticalAlignment = VerticalAlignment.Center;
            playButton.MouseLeftButtonUp += (s, e) => { _media.TogglePlayPause(); e.Handled = true; };
            var musicRow = new StackPanel { Orientation = Orientation.Horizontal, VerticalAlignment = VerticalAlignment.Bottom, Margin = new Thickness(4, 0, 4, 13), Background = Brushes.Transparent };
            musicRow.Children.Add(_musicArt);
            musicRow.Children.Add(_musicTitle);
            musicRow.Children.Add(playButton);
            _music.View = musicRow;

            _quick = new DockItem { Kind = Kind.Quick, FixedWidth = 48 };
            var quickButton = new Border
            {
                Width = 38,
                Height = 38,
                CornerRadius = new CornerRadius(19),
                Background = new SolidColorBrush(Color.FromArgb(0x30, 0xFF, 0xFF, 0xFF)),
                BorderBrush = new SolidColorBrush(Color.FromArgb(0x40, 0xFF, 0xFF, 0xFF)),
                BorderThickness = new Thickness(0.8),
                Cursor = Cursors.Hand,
                ToolTip = "Wi-Fi, sound, battery (Win + A)",
                Child = Glyphs.Icon(Glyphs.Sliders, Glyphs.SlidersKnobs, Brushes.White, 18, 1.6)
            };
            ((FrameworkElement)quickButton.Child).HorizontalAlignment = HorizontalAlignment.Center;
            ((FrameworkElement)quickButton.Child).VerticalAlignment = VerticalAlignment.Center;
            quickButton.MouseLeftButtonUp += (s, e) => { PressWinPlus(0x41); e.Handled = true; }; // Win+A: quick settings
            _quick.View = new Grid
            {
                Width = 48,
                VerticalAlignment = VerticalAlignment.Bottom,
                Margin = new Thickness(0, 0, 0, 13),
                Background = Brushes.Transparent,
                Children = { quickButton }
            };

            _clock = new DockItem { Kind = Kind.Clock, FixedWidth = 76 };
            _clockTime = new TextBlock { FontSize = 15, FontWeight = FontWeights.SemiBold, HorizontalAlignment = HorizontalAlignment.Center };
            _clockDate = new TextBlock { FontSize = 11, Foreground = new SolidColorBrush(Color.FromArgb(0xD0, 0xFF, 0xFF, 0xFF)), HorizontalAlignment = HorizontalAlignment.Center };
            var clockStack = new StackPanel { Width = 76, VerticalAlignment = VerticalAlignment.Bottom, Margin = new Thickness(0, 0, 0, 14), Background = Brushes.Transparent, Cursor = Cursors.Hand };
            clockStack.Children.Add(_clockTime);
            clockStack.Children.Add(_clockDate);
            clockStack.Effect = new DropShadowEffect { BlurRadius = 6, ShadowDepth = 0, Opacity = 0.5, Color = Colors.Black };
            clockStack.MouseLeftButtonUp += (s, e) => { PressWinPlus(0x4E); e.Handled = true; }; // Win+N: calendar & notifications
            _clock.View = clockStack;

            _trash = new DockItem { Kind = Kind.Trash, Name = "Recycle Bin" };
            MakeIconView(_trash, Shell.GetImage(RecycleBin, 128, true));

            // ---- pinned apps
            if (_settings.DockPins == null)
            {
                _settings.DockPins = ImportTaskbarPins();
                _settings.Save();
            }
            foreach (string pin in _settings.DockPins)
            {
                DockItem item = FromPin(pin);
                if (item != null) _apps.Add(item);
            }

            _refreshTimer = MakeTimer(1000, RefreshWindows);
            _watchTimer = MakeTimer(100, OnWatch);
            _glassTimer = MakeTimer(80, CaptureGlass);
            _slowTimer = MakeTimer(2000, OnSlowTick);

            MouseMove += (s, e) =>
            {
                _mouseX = e.GetPosition(_root).X;
                _hovering = true;
                UpdateTargets();
                StartAnimating();
            };
            MouseLeave += (s, e) =>
            {
                _hovering = false;
                _hoverItem = null;
                _label.Visibility = Visibility.Collapsed;
                UpdateTargets();
                StartAnimating();
            };

            SourceInitialized += (s, e) =>
            {
                _hwnd = new WindowInteropHelper(this).Handle;
                Native.ChangeExStyle(_hwnd, Native.WS_EX_TOOLWINDOW | Native.WS_EX_NOACTIVATE, 0);
            };
            Loaded += (s, e) =>
            {
                _media.Changed += OnMediaChanged;
                RefreshWindows();
                OnMediaChanged();
                UpdateClock();
                ApplySizes();
                _refreshTimer.Start();
                _watchTimer.Start();
                _glassTimer.Start();
                _slowTimer.Start();
            };
            Closed += (s, e) =>
            {
                _media.Changed -= OnMediaChanged;
                _refreshTimer.Stop();
                _watchTimer.Stop();
                _glassTimer.Stop();
                _slowTimer.Stop();
                _sampler.Dispose();
                SystemParameters.StaticPropertyChanged -= OnSystemParametersChanged;
            };
            SystemParameters.StaticPropertyChanged += OnSystemParametersChanged;
        }

        // ================================================================= position

        private void OnSystemParametersChanged(object sender, System.ComponentModel.PropertyChangedEventArgs e)
        {
            if (e.PropertyName == "WorkArea") Dispatcher.BeginInvoke(new Action(PositionWindow));
        }

        private void PositionWindow()
        {
            Rect area = SystemParameters.WorkArea;
            Left = area.Left;
            Width = area.Width;
            Top = area.Bottom - DockHeight;
            if (IsLoaded) ApplySizes();
        }

        private void OnSlowTick()
        {
            Rect area = SystemParameters.WorkArea;
            if (Math.Abs(Top - (area.Bottom - DockHeight)) > 0.5 || Math.Abs(Width - area.Width) > 0.5) PositionWindow();
            _fullscreen = Native.IsFullscreenAppRunning();
            if (!_hidden) Native.KeepOnTop(_hwnd);
            UpdateClock();
        }

        private DispatcherTimer MakeTimer(int ms, Action tick)
        {
            var timer = new DispatcherTimer(DispatcherPriority.Normal, Dispatcher) { Interval = TimeSpan.FromMilliseconds(ms) };
            timer.Tick += (s, e) =>
            {
                try { tick(); } catch (Exception ex) { Log.Write(ex); }
            };
            return timer;
        }

        // ================================================================= items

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

        private DockItem FromPin(string path)
        {
            try
            {
                var item = new DockItem { Kind = Kind.App, LaunchPath = path, Pinned = true };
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
                MakeIconView(item, Shell.GetImage(path, 128, true));
                return item;
            }
            catch (Exception ex)
            {
                Log.Write(ex);
                return null;
            }
        }

        private void MakeIconView(DockItem item, ImageSource icon)
        {
            item.Bounce = new TranslateTransform();
            item.Icon = new Image
            {
                Source = icon ?? FallbackImage(),
                Stretch = Stretch.Uniform,
                VerticalAlignment = VerticalAlignment.Top,
                HorizontalAlignment = HorizontalAlignment.Center,
                RenderTransform = item.Bounce
            };
            RenderOptions.SetBitmapScalingMode(item.Icon, BitmapScalingMode.HighQuality);
            item.Dot = new Ellipse
            {
                Width = 4.5,
                Height = 4.5,
                Fill = new SolidColorBrush(Color.FromArgb(0xEE, 0xFF, 0xFF, 0xFF)),
                HorizontalAlignment = HorizontalAlignment.Center,
                VerticalAlignment = VerticalAlignment.Bottom,
                Margin = new Thickness(0, 0, 0, 1),
                Visibility = Visibility.Hidden
            };
            var view = new Grid { VerticalAlignment = VerticalAlignment.Bottom, Background = Brushes.Transparent };
            view.Children.Add(item.Icon);
            view.Children.Add(item.Dot);
            view.MouseLeftButtonUp += (s, e) => { OnItemClick(item); e.Handled = true; };
            view.MouseRightButtonUp += (s, e) => { ShowItemMenu(item); e.Handled = true; };
            view.MouseEnter += (s, e) => { _hoverItem = item; };
            item.View = view;
            SetItemSize(item, BaseSize);
        }

        private static void SetItemSize(DockItem item, double size)
        {
            item.Size = size;
            item.View.Width = size + Gap;
            item.View.Height = size + 10;
            item.Icon.Width = size;
            item.Icon.Height = size;
        }

        private void RefreshWindows()
        {
            List<AppWindow> windows = AppWindows.List();
            foreach (DockItem app in _apps) app.Windows.Clear();
            bool changed = false;

            foreach (AppWindow window in windows)
            {
                bool store = AppWindows.IsStoreAppFrame(window);
                string exe = store ? null : window.ExePath;
                string appId = window.AppId;
                if (exe == null && appId == null) continue;

                DockItem match = _apps.FirstOrDefault(a => a.Matches(exe, appId));
                if (match == null)
                {
                    string launch = store ? "shell:AppsFolder\\" + appId : exe;
                    match = new DockItem
                    {
                        Kind = Kind.App,
                        ExePath = exe,
                        AppId = appId,
                        LaunchPath = launch,
                        Name = store || exe == null ? window.Title : Shell.FriendlyName(exe),
                        Pinned = false
                    };
                    MakeIconView(match, Shell.GetImage(store ? launch : exe, 128, true));
                    _apps.Add(match);
                    changed = true;
                }
                if (match.Name == "App" && store) match.Name = window.Title;
                match.Windows.Add(window.Handle);
            }

            int before = _apps.Count;
            _apps.RemoveAll(a => !a.Pinned && a.Windows.Count == 0);
            if (_apps.Count != before) changed = true;

            foreach (DockItem app in _apps)
                app.Dot.Visibility = app.Windows.Count > 0 ? Visibility.Visible : Visibility.Hidden;

            if (changed || _ordered.Count == 0) RebuildRow();
        }

        private void RebuildRow()
        {
            _ordered.Clear();
            _ordered.Add(_launcher);
            _ordered.AddRange(_apps.Where(a => a.Pinned));
            _ordered.AddRange(_apps.Where(a => !a.Pinned));
            _ordered.Add(_separator);
            _ordered.Add(_music);
            _ordered.Add(_quick);
            _ordered.Add(_clock);
            _ordered.Add(_trash);

            _row.Children.Clear();
            foreach (DockItem item in _ordered) _row.Children.Add(item.View);
            UpdateTargets();
            ApplySizes();
        }

        // ================================================================= magnification

        private void UpdateTargets()
        {
            double total = _ordered.Sum(i => i.BaseSlot);
            double left = (Width - total) / 2;
            double acc = 0;
            foreach (DockItem item in _ordered)
            {
                double slot = item.BaseSlot;
                double center = left + acc + slot / 2;
                acc += slot;
                if (!item.Magnifies) continue;
                if (_hovering && !_hidden)
                {
                    double d = _mouseX - center;
                    double t = Math.Exp(-(d * d) / (2 * Sigma * Sigma));
                    item.TargetSize = BaseSize + (MaxSize - BaseSize) * t;
                }
                else item.TargetSize = BaseSize;
            }
        }

        private void StartAnimating()
        {
            if (_animating) return;
            _animating = true;
            _lastFrame = _clockWatch.Elapsed.TotalSeconds;
            CompositionTarget.Rendering += OnRendering;
        }

        private void OnRendering(object sender, EventArgs e)
        {
            double now = _clockWatch.Elapsed.TotalSeconds;
            double dt = Math.Min(now - _lastFrame, 1.0 / 30);
            if (dt <= 0.0005) return;
            _lastFrame = now;

            double k = 1 - Math.Exp(-dt * 20);
            bool moving = false;
            foreach (DockItem item in _ordered)
            {
                if (!item.Magnifies) continue;
                double diff = item.TargetSize - item.Size;
                double next = Math.Abs(diff) < 0.15 ? item.TargetSize : item.Size + diff * k;
                if (next != item.TargetSize) moving = true;
                if (next != item.Size) SetItemSize(item, next);
            }
            ApplySizes();

            if (!moving)
            {
                CompositionTarget.Rendering -= OnRendering;
                _animating = false;
            }
        }

        /// <summary>Sizes the glass bar to the icons and moves the name label over the hovered icon.</summary>
        private void ApplySizes()
        {
            double rowWidth = _ordered.Sum(i => i.CurrentSlot);
            double barWidth = rowWidth + 2 * BarPadding;
            _bar.Width = barWidth;
            _shadow.Width = barWidth;
            double x = (Width - barWidth) / 2;
            double y = DockHeight - BottomGap - BarHeight;
            _glassHost.Clip = new RectangleGeometry(new Rect(x, y, barWidth, BarHeight), BarRadius, BarRadius);

            if (_hovering && _hoverItem != null && _hoverItem.Magnifies && _ordered.Contains(_hoverItem))
            {
                double acc = (Width - rowWidth) / 2;
                foreach (DockItem item in _ordered)
                {
                    if (item == _hoverItem) break;
                    acc += item.CurrentSlot;
                }
                double center = acc + _hoverItem.CurrentSlot / 2;
                string name = _hoverItem.Kind == Kind.App && _hoverItem.Windows.Count > 0 && string.IsNullOrEmpty(_hoverItem.Name)
                    ? Native.TitleOf(_hoverItem.Windows[0]) : _hoverItem.Name;
                _labelText.Text = name ?? "";
                _label.Visibility = string.IsNullOrEmpty(name) ? Visibility.Collapsed : Visibility.Visible;
                _label.Measure(new Size(double.PositiveInfinity, double.PositiveInfinity));
                Canvas.SetLeft(_label, center - _label.DesiredSize.Width / 2);
                Canvas.SetTop(_label, DockHeight - BottomGap - 2 - (_hoverItem.Size + 10) - _label.DesiredSize.Height - 8);
            }
            else _label.Visibility = Visibility.Collapsed;
        }

        // ================================================================= clicks

        private void OnItemClick(DockItem item)
        {
            switch (item.Kind)
            {
                case Kind.Launcher:
                    Native.PressWindowsKey();
                    break;
                case Kind.Trash:
                    Shell.Open("shell:RecycleBinFolder");
                    Bounce(item);
                    break;
                case Kind.App:
                    if (item.Windows.Count == 0)
                    {
                        if (item.LaunchPath != null)
                        {
                            Shell.Open(item.LaunchPath);
                            Bounce(item);
                        }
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
                    else
                    {
                        Native.BringToFront(item.Windows[0]);
                    }
                    break;
            }
        }

        private static void Bounce(DockItem item)
        {
            var animation = new DoubleAnimationUsingKeyFrames { Duration = TimeSpan.FromMilliseconds(900) };
            animation.KeyFrames.Add(new EasingDoubleKeyFrame(0, KeyTime.FromTimeSpan(TimeSpan.Zero)));
            animation.KeyFrames.Add(new EasingDoubleKeyFrame(-22, KeyTime.FromTimeSpan(TimeSpan.FromMilliseconds(200)), new QuadraticEase { EasingMode = EasingMode.EaseOut }));
            animation.KeyFrames.Add(new EasingDoubleKeyFrame(0, KeyTime.FromTimeSpan(TimeSpan.FromMilliseconds(400)), new QuadraticEase { EasingMode = EasingMode.EaseIn }));
            animation.KeyFrames.Add(new EasingDoubleKeyFrame(-11, KeyTime.FromTimeSpan(TimeSpan.FromMilliseconds(580)), new QuadraticEase { EasingMode = EasingMode.EaseOut }));
            animation.KeyFrames.Add(new EasingDoubleKeyFrame(0, KeyTime.FromTimeSpan(TimeSpan.FromMilliseconds(760)), new QuadraticEase { EasingMode = EasingMode.EaseIn }));
            item.Bounce.BeginAnimation(TranslateTransform.YProperty, animation);
        }

        private void ShowItemMenu(DockItem item)
        {
            WF.ContextMenuStrip menu = DarkMenuColors.CreateMenu();

            if (item.Kind == Kind.Launcher)
            {
                menu.Items.Add(DarkMenuColors.Item("Open Start", Native.PressWindowsKey));
                menu.Items.Add(DarkMenuColors.Item("Quick settings", () => PressWinPlus(0x41)));
                menu.Items.Add(DarkMenuColors.Item("Notifications", () => PressWinPlus(0x4E)));
                menu.Items.Add(new WF.ToolStripSeparator());
                menu.Items.Add(DarkMenuColors.Item("Exit Notch Island", () => System.Windows.Application.Current.Shutdown()));
            }
            else if (item.Kind == Kind.Trash)
            {
                menu.Items.Add(DarkMenuColors.Item("Open", () => Shell.Open("shell:RecycleBinFolder")));
                menu.Items.Add(DarkMenuColors.Item("Empty Recycle Bin", () =>
                {
                    try { SHEmptyRecycleBin(IntPtr.Zero, null, 0); } catch (Exception ex) { Log.Write(ex); }
                }));
            }
            else if (item.Kind == Kind.App)
            {
                menu.Items.Add(DarkMenuColors.Item(item.Name ?? "App", null, false, false));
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
                    menu.Items.Add(DarkMenuColors.Item(item.Pinned ? "Remove from Dock" : "Keep in Dock", () => TogglePin(item)));
                }
                if (item.Windows.Count > 0)
                {
                    menu.Items.Add(DarkMenuColors.Item(item.Windows.Count > 1 ? "Close all windows" : "Close window", () =>
                    {
                        foreach (IntPtr window in item.Windows.ToList())
                            Native.PostMessage(window, Native.WM_CLOSE, IntPtr.Zero, IntPtr.Zero);
                    }));
                }
            }
            if (menu.Items.Count == 0) return;
            DarkMenuColors.ShowAtCursor(menu);
        }

        private void ShowDockMenu()
        {
            WF.ContextMenuStrip menu = DarkMenuColors.CreateMenu();
            menu.Items.Add(DarkMenuColors.Item("Hide Windows taskbar", () => App.Instance.SetTaskbarHidden(!_settings.HideTaskbar), _settings.HideTaskbar));
            menu.Items.Add(DarkMenuColors.Item("Turn off Dock", () => App.Instance.SetDockEnabled(false)));
            menu.Items.Add(new WF.ToolStripSeparator());
            menu.Items.Add(DarkMenuColors.Item("Notch Island settings", () => App.Instance.ShowMenu()));
            menu.Items.Add(DarkMenuColors.Item("Exit Notch Island", () => System.Windows.Application.Current.Shutdown()));
            DarkMenuColors.ShowAtCursor(menu);
        }

        private void TogglePin(DockItem item)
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
            RebuildRow();
        }

        private static void PressWinPlus(byte key)
        {
            Native.keybd_event(Native.VK_LWIN, 0, 0, UIntPtr.Zero);
            Native.keybd_event(key, 0, 0, UIntPtr.Zero);
            Native.keybd_event(key, 0, Native.KEYEVENTF_KEYUP, UIntPtr.Zero);
            Native.keybd_event(Native.VK_LWIN, 0, Native.KEYEVENTF_KEYUP, UIntPtr.Zero);
        }

        // ================================================================= music + clock

        private void OnMediaChanged()
        {
            bool has = _media.HasSession;
            _music.FixedWidth = has ? 178 : 0;
            _music.View.Visibility = has ? Visibility.Visible : Visibility.Collapsed;
            if (has)
            {
                _musicTitle.Text = _media.Title;
                _musicArt.Background = _media.Art != null
                    ? new ImageBrush(_media.Art) { Stretch = Stretch.UniformToFill }
                    : (Brush)new SolidColorBrush(Color.FromRgb(0x2C, 0x2C, 0x2E));
                _musicPlay.Visibility = _media.IsPlaying ? Visibility.Collapsed : Visibility.Visible;
                _musicPause.Visibility = _media.IsPlaying ? Visibility.Visible : Visibility.Collapsed;
            }
            UpdateTargets();
            ApplySizes();
        }

        private void UpdateClock()
        {
            DateTime now = DateTime.Now;
            _clockTime.Text = now.ToString("h:mm");
            _clockDate.Text = now.ToString("ddd d MMM");
        }

        // ================================================================= auto-hide

        private void OnWatch()
        {
            if (_hwnd == IntPtr.Zero) return;
            double s = DpiScale();
            Native.GetCursorPos(out Native.POINT cursor);

            double barWidth = _bar.Width;
            double barLeft = (Left + (Width - barWidth) / 2) * s;
            double barRight = barLeft + barWidth * s;
            double barTop = (Top + DockHeight - BottomGap - BarHeight) * s;
            double screenBottom = (Top + DockHeight) * s;

            bool covered = false;
            bool ours = false;
            IntPtr fg = Native.GetForegroundWindow();
            if (fg != IntPtr.Zero)
            {
                Native.GetWindowThreadProcessId(fg, out uint pid);
                ours = pid == (uint)Environment.ProcessId;
                if (!ours && !Native.IsShellWindow(fg) && !Native.IsIconic(fg) && Native.TryGetFrame(fg, out Native.RECT rc))
                {
                    covered = Native.IsZoomed(fg) ||
                              (rc.Bottom > barTop && rc.Top < screenBottom && rc.Left < barRight && rc.Right > barLeft);
                }
            }

            bool nearBottom = cursor.Y >= screenBottom - 3 && cursor.X >= barLeft - 60 * s && cursor.X <= barRight + 60 * s;
            if (!_peeking && (covered || _fullscreen))
            {
                if (nearBottom && !_fullscreen)
                {
                    if (++_peekTicks >= 2) { _peeking = true; _peekTicks = 0; _unpeekTicks = 0; }
                }
                else _peekTicks = 0;
            }
            else if (_peeking)
            {
                bool inside = cursor.X >= barLeft - 40 * s && cursor.X <= barRight + 40 * s && cursor.Y >= barTop - 110 * s;
                if (inside || ours) _unpeekTicks = 0;
                else if (++_unpeekTicks >= 6) { _peeking = false; _unpeekTicks = 0; }
            }

            SetHidden(_fullscreen || (covered && !_peeking && !_hovering));
        }

        private void SetHidden(bool hidden)
        {
            if (hidden == _hidden) return;
            _hidden = hidden;
            _slide.BeginAnimation(TranslateTransform.YProperty, new DoubleAnimation(hidden ? BarHeight + BottomGap + 24 : 0, TimeSpan.FromMilliseconds(hidden ? 220 : 320))
            {
                EasingFunction = new CubicEase { EasingMode = hidden ? EasingMode.EaseIn : EasingMode.EaseOut }
            });

            bool through = hidden;
            if (through != _clickThrough)
            {
                _clickThrough = through;
                if (through) Native.ChangeExStyle(_hwnd, Native.WS_EX_TRANSPARENT, 0);
                else Native.ChangeExStyle(_hwnd, 0, Native.WS_EX_TRANSPARENT);
            }
            if (!hidden) CaptureGlass();
        }

        // ================================================================= glass

        private void CaptureGlass()
        {
            if (_hidden || !IsVisible) return;
            double s = DpiScale();
            try
            {
                bool changed = _sampler.Capture((int)Math.Round(Left * s), (int)Math.Round(Top * s),
                    (int)Math.Round(Width * s), (int)Math.Round(DockHeight * s), 6);
                if (!ReferenceEquals(_glassImage.Source, _sampler.Bitmap)) _glassImage.Source = _sampler.Bitmap;
                _glassTimer.Interval = TimeSpan.FromMilliseconds(changed ? 80 : 260);
            }
            catch (Exception ex)
            {
                Log.Write(ex);
                _glassTimer.Stop();
            }
        }

        private double DpiScale()
        {
            PresentationSource source = PresentationSource.FromVisual(this);
            return source?.CompositionTarget != null ? source.CompositionTarget.TransformToDevice.M11 : 1.0;
        }

        // ================================================================= drawn images

        /// <summary>A Launchpad-style icon: a glossy dark tile with a grid of colourful dots.</summary>
        private static ImageSource LauncherImage()
        {
            var group = new DrawingGroup();
            var tile = new LinearGradientBrush(Color.FromRgb(0x5A, 0x5A, 0x62), Color.FromRgb(0x1E, 0x1E, 0x22), new Point(0, 0), new Point(0, 1));
            group.Children.Add(new GeometryDrawing(tile, new Pen(new SolidColorBrush(Color.FromArgb(0x50, 0xFF, 0xFF, 0xFF)), 1.5),
                new RectangleGeometry(new Rect(2, 2, 124, 124), 28, 28)));
            Color[] colors =
            {
                Color.FromRgb(0xFF, 0x45, 0x3A), Color.FromRgb(0xFF, 0x9F, 0x0A), Color.FromRgb(0xFF, 0xD6, 0x0A),
                Color.FromRgb(0x30, 0xD1, 0x58), Color.FromRgb(0x64, 0xD2, 0xFF), Color.FromRgb(0x0A, 0x84, 0xFF),
                Color.FromRgb(0x5E, 0x5C, 0xE6), Color.FromRgb(0xBF, 0x5A, 0xF2), Color.FromRgb(0xFF, 0x37, 0x5F)
            };
            for (int i = 0; i < 9; i++)
            {
                double x = 27 + (i % 3) * 28;
                double y = 27 + (i / 3) * 28;
                group.Children.Add(new GeometryDrawing(new SolidColorBrush(colors[i]), null, new RectangleGeometry(new Rect(x, y, 18, 18), 6, 6)));
            }
            var gloss = new LinearGradientBrush(Color.FromArgb(0x50, 0xFF, 0xFF, 0xFF), Color.FromArgb(0x00, 0xFF, 0xFF, 0xFF), new Point(0, 0), new Point(0, 0.55));
            group.Children.Add(new GeometryDrawing(gloss, null, new RectangleGeometry(new Rect(2, 2, 124, 124), 28, 28)));
            var image = new DrawingImage(group);
            image.Freeze();
            return image;
        }

        private static ImageSource FallbackImage()
        {
            var group = new DrawingGroup();
            var tile = new LinearGradientBrush(Color.FromRgb(0x8E, 0x8E, 0x93), Color.FromRgb(0x48, 0x48, 0x4A), new Point(0, 0), new Point(0, 1));
            group.Children.Add(new GeometryDrawing(tile, null, new RectangleGeometry(new Rect(4, 4, 120, 120), 28, 28)));
            var image = new DrawingImage(group);
            image.Freeze();
            return image;
        }
    }
}
