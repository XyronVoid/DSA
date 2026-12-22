using System;
using System.Collections.Generic;
using System.Collections.Specialized;
using System.Globalization;
using System.Linq;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Windows.Media.Imaging;
using System.Windows.Shapes;
using System.Windows.Threading;
using Microsoft.Win32;
using NotchIsland.Services;

namespace NotchIsland
{
    public partial class MainWindow : Window
    {
        private enum Hud { None, Volume, Charging, TimerDone, Mic }
        private enum Tab { Music, Web, Reminders, Shelf, Clipboard, Widgets, Controls, Apps, Phone, Sound }

        private sealed class ClipItem
        {
            public string Text;
            public string[] Files;
            public BitmapSource Image;
            public DateTime Time = DateTime.Now;
        }

        private sealed class TabView
        {
            public SolidColorBrush Brush;
            public Rectangle Dot;
        }

        private sealed class Tile
        {
            public Border Root;
            public Border Circle;
            public ContentControl IconHost;
            public TextBlock Sub;
            public string Stroke;
            public string Fill;
            public Func<bool> IsOn;
            public Func<bool> Slashed;
            public Func<string> SubText;
            public Brush OnBrush;
        }

        private const int HotkeyMic = 0x4E49;
        private const int HotkeyExit = 0x4E4A;
        private const int HotkeyShow = 0x4E4B;
        private const double ExpandedWidth = 480, ExpandedRadius = 38;
        private const int EqColumns = 5, EqRows = 5;

        private static readonly Color DefaultAccent = Color.FromRgb(235, 235, 245);
        private static readonly Brush PlaceholderBrush = Frozen(Color.FromRgb(0x2C, 0x2C, 0x2E));
        private static readonly Brush GreenBrush = Frozen(Color.FromRgb(0x30, 0xD1, 0x58));
        private static readonly Brush RedBrush = Frozen(Color.FromRgb(0xFF, 0x45, 0x3A));
        private static readonly Brush BlueBrush = Frozen(Color.FromRgb(0x0A, 0x84, 0xFF));
        private static readonly Brush DeepBlueBrush = Frozen(Color.FromRgb(0x0B, 0x35, 0x66));
        private static readonly Brush OrangeBrush = Frozen(Color.FromRgb(0xFF, 0x9F, 0x0A));
        private static readonly Brush SecondaryBrush = Frozen(Color.FromRgb(0xBA, 0xBC, 0xC8));
        private static readonly Brush DarkIconBrush = Frozen(Color.FromRgb(0x14, 0x14, 0x16));
        private static readonly Brush CircleBrush = Frozen(Color.FromArgb(0x26, 0xFF, 0xFF, 0xFF));

        private readonly Settings _settings;
        private readonly VolumeService _volume;
        private readonly PowerService _power;
        private readonly SystemStats _stats = new SystemStats();
        private IslandTheme _theme;
        private Brush _cardBrush = Frozen(Color.FromRgb(0x1E, 0x1E, 0x22));

        // shape springs
        private readonly Spring _width = new Spring(126);
        private readonly Spring _height = new Spring(32);
        private readonly Spring _radius = new Spring(16);
        private readonly Spring _top = new Spring(8);
        private readonly System.Diagnostics.Stopwatch _clock = System.Diagnostics.Stopwatch.StartNew();
        private double _lastFrame;
        private bool _rendering;

        // state
        private bool _expanded;
        private Hud _hud = Hud.None;
        private Tab _tab = Tab.Widgets;
        private Tab _lastTab = Tab.Widgets;
        private DateTime? _timerEnd;
        private TimeSpan? _timerPausedLeft;
        private int _focusMinutes = 25;
        private ReminderItem _activeReminder;
        private FrameworkElement _currentLayer;
        private bool _userHidden, _fullscreenHidden;
        private DateTime _lastPlayingAt = DateTime.MinValue;
        private ImageSource _ambientFor;
        private bool _covered;
        private bool _lineMode, _peeking, _clickThrough;
        private int _peekTicks, _unpeekTicks;
        private bool _keyboardMode;
        private bool _dragOver;
        private bool _lastPlugged, _powerSeen;
        private int _houseTicks;
        private readonly DateTime _startedAt = DateTime.Now;
        private IntPtr _hwnd;
        private double _wavePhase, _waveAmp;
        private Color _lastAccent = DefaultAccent;
        private DateTime _micToggledAt = DateTime.MinValue;
        private bool _micMutedByUs;
        private bool _ambientShown;

        private readonly DispatcherTimer _hoverTimer, _leaveTimer, _hudTimer, _uiTick, _housekeeping, _barTimer;
        private readonly DispatcherTimer _watchTimer, _glassTimer, _waveTimer, _themeNameTimer;

        private readonly List<List<Rectangle>> _eq = new List<List<Rectangle>>();
        private readonly List<StackPanel> _eqSquares = new List<StackPanel>();
        private readonly List<Rectangle> _eqBars = new List<Rectangle>();
        private readonly SolidColorBrush _accent = new SolidColorBrush(DefaultAccent);
        private readonly Random _random = new Random();
        private readonly ScreenSampler _sampler = new ScreenSampler();
        private readonly Dictionary<Tab, TabView> _tabs = new Dictionary<Tab, TabView>();
        private readonly List<Tile> _tiles = new List<Tile>();
        private readonly List<string> _shelf = new List<string>();
        private readonly List<ClipItem> _clips = new List<ClipItem>();
        private System.Media.SoundPlayer _chime;
        private Point _dragStart;
        private string _dragPath;

        public MediaService Media { get; }
        public VolumeService Volume => _volume;
        public PowerService Power => _power;

        public MainWindow(Settings settings)
        {
            _settings = settings;
            _theme = IslandTheme.Find(settings.Theme);
            InitializeComponent();

            Media = new MediaService(Dispatcher);
            _volume = new VolumeService(Dispatcher);
            _power = new PowerService(Dispatcher);

            _hoverTimer = MakeTimer(140, () => { _hoverTimer.Stop(); SetExpanded(true); });
            _leaveTimer = MakeTimer(380, OnLeaveTimer);
            _hudTimer = MakeTimer(1600, () => { _hudTimer.Stop(); _hud = Hud.None; UpdateVisual(); });
            _uiTick = MakeTimer(250, OnUiTick);
            _housekeeping = MakeTimer(1000, OnHousekeeping);
            _barTimer = MakeTimer(150, () => { if (!_rendering) AnimateBars(); });
            _watchTimer = MakeTimer(100, OnWatch);
            _glassTimer = MakeTimer(110, () => { if (!_rendering) CaptureGlass(); });
            _waveTimer = MakeTimer(30, () => { if (!_rendering) DrawWave(true); });
            _themeNameTimer = MakeTimer(1500, () =>
            {
                _themeNameTimer.Stop();
                ThemeName.BeginAnimation(OpacityProperty, new DoubleAnimation(0, TimeSpan.FromMilliseconds(400)));
            });

            BuildEqualizer();
            BuildIcons();
            BuildTabs();
            BuildTiles();

            MusicVolume.ValueChanged += v => _volume.SetLevel((float)v);
            VolumeSlider.ValueChanged += v => _volume.SetLevel((float)v);
            BrightnessSlider.ValueChanged += v => BrightnessService.Set((int)Math.Round(v * 100));

            SourceInitialized += OnSourceInitialized;
            Loaded += OnLoaded;
            Deactivated += (s, e) =>
            {
                if (!_keyboardMode) return;
                DisableKeyboard();
                if (!IsCursorNearIsland(4)) SetExpanded(false);
            };
            SystemEvents.DisplaySettingsChanged += (s, e) => Dispatcher.BeginInvoke(new Action(PositionWindow));
        }

        // ================================================================= used by the tray menu and the taskbar

        public IntPtr Handle => _hwnd;
        public bool NotchStyle => _settings.NotchStyle;
        public string ThemeTitle => _theme.Name;
        public IslandTheme Theme => _theme;

        public bool UserHidden
        {
            get => _userHidden;
            set { _userHidden = value; ApplyWindowVisibility(); }
        }

        public void SetNotchStyle(bool notch)
        {
            _settings.NotchStyle = notch;
            _settings.Save();
            UpdateVisual();
            ApplyFrame();
        }

        public void SetTheme(string name)
        {
            _theme = IslandTheme.Find(name);
            _settings.Theme = _theme.Name;
            _settings.Save();
            ApplyTheme(false);
        }

        public void RefreshTiles()
        {
            foreach (Tile tile in _tiles)
            {
                bool on = tile.IsOn();
                tile.Root.Background = on ? DeepBlueBrush : _cardBrush;
                tile.Circle.Background = on ? tile.OnBrush : CircleBrush;
                tile.Sub.Text = tile.SubText();
                string stroke = tile.Stroke;
                if (tile.Slashed != null && tile.Slashed()) stroke += " " + Glyphs.Slash;
                tile.IconHost.Content = Glyphs.Icon(stroke, tile.Fill, Brushes.White, 16, 1.6);
            }
        }

        // ================================================================= startup

        private void OnSourceInitialized(object sender, EventArgs e)
        {
            _hwnd = new WindowInteropHelper(this).Handle;
            Native.ChangeExStyle(_hwnd, Native.WS_EX_TOOLWINDOW | Native.WS_EX_NOACTIVATE, 0);
            HwndSource.FromHwnd(_hwnd)?.AddHook(WndProc);
            if (!Native.RegisterHotKey(_hwnd, HotkeyMic, Native.MOD_CONTROL | Native.MOD_ALT | Native.MOD_NOREPEAT, 0x4D))
                Log.Write("Ctrl+Alt+M is already used by another app.");
            if (!Native.RegisterHotKey(_hwnd, HotkeyExit, Native.MOD_CONTROL | Native.MOD_ALT | Native.MOD_SHIFT | Native.MOD_NOREPEAT, 0x51))
                Log.Write("Ctrl+Alt+Shift+Q is already used by another app.");
            if (!Native.RegisterHotKey(_hwnd, HotkeyShow, Native.MOD_CONTROL | Native.MOD_ALT | Native.MOD_NOREPEAT, 0x49))
                Log.Write("Ctrl+Alt+I is already used by another app.");
            Native.AddClipboardFormatListener(_hwnd);
            PositionWindow();
            if (_settings.SoftwareDrawing == true) Smooth.Apply(this, true);
        }

        private void OnLoaded(object sender, RoutedEventArgs e)
        {
            Media.Changed += OnMediaChanged;
            _volume.Changed += OnVolumeChanged;
            _volume.MicChanged += OnMicChanged;
            _power.Changed += OnPowerChanged;

            _volume.Start();
            _power.Start();
            _ = Media.StartAsync();
            _housekeeping.Start();
            _watchTimer.Start();

            GetTarget(out _, out double w, out double h, out double r, out double top);
            _width.Snap(w);
            _height.Snap(h);
            _radius.Snap(r);
            _top.Snap(top);
            ApplyTheme(false);
            ApplyFrame();
            RefreshMicHud();
            RefreshTodos();
            RefreshReminders();
            RefreshShelf();
            RefreshClipboard();
            RefreshTiles();
            UpdateVisual();
            Dispatcher.BeginInvoke(DispatcherPriority.ApplicationIdle, new Action(WarmUp));
        }

        /// <summary>Lays out the open island once, invisibly, so the first real opening doesn't have to.</summary>
        private void WarmUp()
        {
            if (_expanded || _currentLayer == ExpandedPanel) return;
            ExpandedPanel.Opacity = 0;
            ExpandedPanel.Visibility = Visibility.Visible;
            foreach (FrameworkElement tab in new FrameworkElement[] { MusicTab, WebTab, AppsTab, PhoneTab, SoundTab, WidgetsTab, ShelfTab, ClipboardTab, RemindersTab, ControlsTab })
            {
                Visibility before = tab.Visibility;
                tab.Visibility = Visibility.Visible;
                UpdateLayout();
                tab.Visibility = before;
            }
            ExpandedPanel.Visibility = Visibility.Collapsed;
        }

        private void PositionWindow()
        {
            Left = (SystemParameters.PrimaryScreenWidth - Width) / 2;
            Top = 0;
        }

        private IntPtr WndProc(IntPtr hwnd, int msg, IntPtr wParam, IntPtr lParam, ref bool handled)
        {
            if (msg == Native.WM_HOTKEY && wParam.ToInt64() == HotkeyExit)
            {
                handled = true;
                App.Instance.ExitApp();
            }
            else if (msg == Native.WM_HOTKEY && wParam.ToInt64() == HotkeyShow)
            {
                handled = true;
                UserHidden = !UserHidden;
            }
            else if (msg == Native.WM_HOTKEY && wParam.ToInt64() == HotkeyMic)
            {
                _micToggledAt = DateTime.Now;
                if (_volume.MicAvailable) _volume.ToggleMic();
                else OnMicChanged(false);
                handled = true;
            }
            else if (msg == Native.WM_CLIPBOARDUPDATE)
            {
                Dispatcher.BeginInvoke(DispatcherPriority.Background, new Action(ReadClipboard));
            }
            return IntPtr.Zero;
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

        /// <summary>The NotchPixel-style dot-matrix equalizer: 5 columns of little squares.</summary>
        private void BuildEqualizer()
        {
            for (int c = 0; c < EqColumns; c++)
            {
                var holder = new Grid { Margin = new Thickness(c == 0 ? 0 : 1.6, 0, 0, 0) };
                var column = new StackPanel { VerticalAlignment = VerticalAlignment.Bottom };
                var squares = new List<Rectangle>();
                for (int r = 0; r < EqRows; r++)
                {
                    var square = new Rectangle { Width = 3.2, Height = 3.2, RadiusX = 0.6, RadiusY = 0.6, Fill = _accent, Margin = new Thickness(0, r == 0 ? 0 : 0.9, 0, 0), Opacity = 0.18 };
                    column.Children.Add(square);
                    squares.Add(square);
                }
                // "Bars" visualizer: one smooth rounded bar per column
                var bar = new Rectangle { Width = 3.2, Height = 4, RadiusX = 1.6, RadiusY = 1.6, Fill = _accent, VerticalAlignment = VerticalAlignment.Bottom, Visibility = Visibility.Collapsed };
                holder.Children.Add(column);
                holder.Children.Add(bar);
                CompactBars.Children.Add(holder);
                _eq.Add(squares);
                _eqSquares.Add(column);
                _eqBars.Add(bar);
            }
            ApplyVisualizer();
            SetEqLevels(null);
        }

        private bool BarsVisualizer => string.Equals(_settings.Visualizer, "Bars", StringComparison.OrdinalIgnoreCase);

        private void ApplyVisualizer()
        {
            bool bars = BarsVisualizer;
            for (int c = 0; c < _eqSquares.Count; c++)
            {
                _eqSquares[c].Visibility = bars ? Visibility.Collapsed : Visibility.Visible;
                _eqBars[c].Visibility = bars ? Visibility.Visible : Visibility.Collapsed;
            }
        }

        /// <summary>Re-applies the look picked in Settings > Appearance (visualizer and corners).</summary>
        public void ApplyLook()
        {
            ApplyVisualizer();
            ApplyFrame();
        }

        private void SetEqLevels(int[] levels)
        {
            if (BarsVisualizer)
            {
                for (int c = 0; c < _eqBars.Count; c++)
                {
                    int level = levels != null ? levels[c] : 1;
                    double target = 4 + (CompactBars.Height - 4) * (level - 1) / Math.Max(1, EqRows - 1);
                    _eqBars[c].BeginAnimation(HeightProperty, new DoubleAnimation(target, TimeSpan.FromMilliseconds(140)) { EasingFunction = new QuadraticEase { EasingMode = EasingMode.EaseOut } });
                }
                return;
            }
            for (int c = 0; c < _eq.Count; c++)
            {
                int level = levels != null ? levels[c] : 1;
                List<Rectangle> squares = _eq[c];
                for (int r = 0; r < squares.Count; r++)
                {
                    bool lit = r >= squares.Count - level; // light from the bottom up
                    squares[r].Opacity = lit ? 1 : 0.18;
                }
            }
        }

        private void BuildIcons()
        {
            CompactTimerIcon.Content = Glyphs.Icon(Glyphs.Timer, null, OrangeBrush, 17, 1.8);
            TimerDoneIcon.Content = Glyphs.Icon(Glyphs.Timer, null, OrangeBrush, 17, 1.8);
            VolumeHudIcon.Content = Glyphs.Icon(Glyphs.SpeakerWaves, Glyphs.Speaker, Brushes.White, 18, 1.6);
            ReminderHudIcon.Content = Glyphs.Icon(Glyphs.Bell, null, OrangeBrush, 16, 1.6);
            AppBadgeIcon.Content = Glyphs.Icon(Glyphs.Music, Glyphs.MusicHeads, DarkIconBrush, 12, 1.7);
            MusicVolumeIcon.Content = Glyphs.Icon(Glyphs.SpeakerWaves, Glyphs.Speaker, SecondaryBrush, 16, 1.5);
            ThemeButton.Content = Glyphs.Icon(Glyphs.Palette, Glyphs.PaletteDots, Brushes.White, 17, 1.4);
            TodoAddButton.Content = Glyphs.Icon(Glyphs.Plus, null, Brushes.White, 13, 1.8);
            AppBadge.Background = _accent;
            BrightnessSlider.SetIcon(Glyphs.Sun, null);
            VolumeSlider.SetIcon(Glyphs.SpeakerWaves, Glyphs.Speaker);
        }

        private void BuildTabs()
        {
            AddTab(Tab.Music, Glyphs.Music, Glyphs.MusicHeads);
            AddTab(Tab.Web, Glyphs.Globe, null);
            AddTab(Tab.Reminders, Glyphs.Bell, null);
            AddTab(Tab.Shelf, Glyphs.Shelf, null);
            AddTab(Tab.Clipboard, Glyphs.Clipboard, null);
            AddTab(Tab.Widgets, Glyphs.Widgets, null);
            AddTab(Tab.Controls, Glyphs.Sliders, Glyphs.SlidersKnobs);
            AddTab(Tab.Apps, Glyphs.Apps, null, 2.6);
            AddTab(Tab.Phone, Glyphs.Phone, null);
            AddTab(Tab.Sound, Glyphs.Headphones, null);

            // thin divider, then a gear that opens every setting
            TabBar.Children.Add(new Rectangle { Width = 1, Height = 16, Fill = new SolidColorBrush(Color.FromArgb(0x40, 0xFF, 0xFF, 0xFF)), Margin = new Thickness(5, 0, 4, 4), VerticalAlignment = VerticalAlignment.Center });
            var gearBrush = new SolidColorBrush(Color.FromRgb(0xB0, 0xB2, 0xBE));
            Grid gear = Glyphs.Icon(Glyphs.Gear, null, gearBrush, 17, 1.4);
            gear.HorizontalAlignment = HorizontalAlignment.Center;
            gear.VerticalAlignment = VerticalAlignment.Center;
            gear.Margin = new Thickness(0, 0, 0, 5);
            var gearHost = new Grid { Width = 29, Height = 30, Background = Brushes.Transparent, Cursor = Cursors.Hand };
            gearHost.Children.Add(gear);
            gearHost.MouseEnter += (s, e) => gearBrush.Color = Colors.White;
            gearHost.MouseLeave += (s, e) => gearBrush.Color = Color.FromRgb(0xB0, 0xB2, 0xBE);
            gearHost.MouseLeftButtonUp += (s, e) => { SetExpanded(false); App.Instance.ShowSettings(); e.Handled = true; };
            TabBar.Children.Add(gearHost);
        }

        private void AddTab(Tab tab, string stroke, string fill, double thickness = 1.4)
        {
            var brush = new SolidColorBrush(Color.FromRgb(0xB0, 0xB2, 0xBE));
            Grid icon = Glyphs.Icon(stroke, fill, brush, 16.5, thickness);
            icon.HorizontalAlignment = HorizontalAlignment.Center;
            icon.VerticalAlignment = VerticalAlignment.Center;
            icon.Margin = new Thickness(0, 0, 0, 5);
            var dot = new Rectangle
            {
                Width = 3.4,
                Height = 3.4,
                Fill = Brushes.White,
                HorizontalAlignment = HorizontalAlignment.Center,
                VerticalAlignment = VerticalAlignment.Bottom,
                Margin = new Thickness(0, 0, 0, 1),
                Visibility = Visibility.Hidden
            };
            var host = new Grid { Width = 29.5, Height = 30, ToolTip = tab.ToString(), Background = Brushes.Transparent, Cursor = Cursors.Hand };
            host.Children.Add(icon);
            host.Children.Add(dot);
            host.MouseEnter += (s, e) => { if (_tab != tab) brush.Color = Color.FromRgb(0xD8, 0xD8, 0xDE); };
            host.MouseLeave += (s, e) => { if (_tab != tab) brush.Color = Color.FromRgb(0xB0, 0xB2, 0xBE); };
            host.MouseLeftButtonUp += (s, e) =>
            {
                _lastTab = tab;
                SelectTab(tab);
                e.Handled = true;
            };
            TabBar.Children.Add(host);
            _tabs[tab] = new TabView { Brush = brush, Dot = dot };
        }

        private void BuildTiles()
        {
            AddTile("Wi-Fi", Glyphs.Wifi, Glyphs.WifiDot, () => { NetworkStatus.Get(out bool c, out bool w); return c; }, null,
                () => { NetworkStatus.Get(out bool c, out bool w); return !c ? "Offline" : w ? "Connected" : "Ethernet"; }, BlueBrush,
                () => Shell.Open("ms-settings:network-wifi"));
            AddTile("Mic", Glyphs.Mic, null, () => _volume.MicAvailable && !_volume.MicMuted, () => _volume.MicMuted || !_volume.MicAvailable,
                () => !_volume.MicAvailable ? "None" : _volume.MicMuted ? "Muted" : "On", BlueBrush,
                () => { _micToggledAt = DateTime.Now; _volume.ToggleMic(); });
            AddTile("Sound", Glyphs.SpeakerWaves, Glyphs.Speaker, () => !_volume.Muted, () => _volume.Muted, () => _volume.Muted ? "Muted" : "On", BlueBrush,
                () => _volume.ToggleMute());
            AddTile("Taskbar", Glyphs.Taskbar, null, () => _settings.DockEnabled, null, () => _settings.DockEnabled ? "Notch" : "Windows", BlueBrush,
                () => App.Instance.SetDockEnabled(!_settings.DockEnabled));
            AddTile("Day clock", Glyphs.Clock, null, () => _settings.DayClockEnabled, null, () => _settings.DayClockEnabled ? "On desktop" : "Off", BlueBrush,
                () => App.Instance.SetDayClock(!_settings.DayClockEnabled));
            AddTile("Hover", Glyphs.Cursor, null, () => _settings.OpenOnHover, null, () => _settings.OpenOnHover ? "Opens" : "Click", BlueBrush,
                () => { _settings.OpenOnHover = !_settings.OpenOnHover; _settings.Save(); });
        }

        private void AddTile(string label, string stroke, string fill, Func<bool> isOn, Func<bool> slashed, Func<string> subText, Brush onBrush, Action toggle)
        {
            var iconHost = new ContentControl { HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center, IsHitTestVisible = false };
            var circle = new Border { Width = 30, Height = 30, CornerRadius = new CornerRadius(15), Background = CircleBrush, HorizontalAlignment = HorizontalAlignment.Left, Child = iconHost };
            var title = new TextBlock { Text = label, FontSize = 11.5, FontWeight = FontWeights.Bold, Margin = new Thickness(0, 7, 0, 0), TextTrimming = TextTrimming.CharacterEllipsis };
            var sub = new TextBlock { FontSize = 10.5, FontWeight = FontWeights.SemiBold, Foreground = new SolidColorBrush(Color.FromArgb(0xB0, 0xFF, 0xFF, 0xFF)), TextTrimming = TextTrimming.CharacterEllipsis };
            var stack = new StackPanel { VerticalAlignment = VerticalAlignment.Center };
            stack.Children.Add(circle);
            stack.Children.Add(title);
            stack.Children.Add(sub);
            var root = new Border
            {
                CornerRadius = new CornerRadius(18),
                Margin = new Thickness(3),
                Padding = new Thickness(11, 6, 8, 6),
                Background = _cardBrush,
                Cursor = Cursors.Hand,
                Child = stack
            };
            root.MouseLeftButtonUp += (s, e) =>
            {
                try { toggle(); } catch (Exception ex) { Log.Write(ex); }
                RefreshTiles();
                e.Handled = true;
            };
            TilesGrid.Children.Add(root);
            _tiles.Add(new Tile { Root = root, Circle = circle, IconHost = iconHost, Sub = sub, Stroke = stroke, Fill = fill, IsOn = isOn, Slashed = slashed, SubText = subText, OnBrush = onBrush });
        }

        // ================================================================= what the island should show

        private double TabHeight(Tab tab) => tab == Tab.Widgets || tab == Tab.Controls ? 178 : 150;

        private void GetTarget(out FrameworkElement layer, out double w, out double h, out double r, out double top)
        {
            bool notch = _settings.NotchStyle;
            double extra = notch ? 40 : 0;
            top = 8;

            if (_expanded) { layer = ExpandedPanel; w = ExpandedWidth; h = 8 + 34 + 6 + TabHeight(_tab) + 16; r = ExpandedRadius; return; }
            if (_activeReminder != null) { layer = ReminderHud; w = 470; h = 56; r = 28; return; }
            if (_hud == Hud.TimerDone) { layer = TimerDoneLayer; w = 290 + extra; h = 36; r = 18; return; }
            if (_hud == Hud.Volume) { layer = VolumeHud; w = 256 + extra; h = 32; r = 16; return; }
            if (_hud == Hud.Mic) { layer = MicHud; w = 220 + extra; h = 32; r = 16; return; }
            if (_hud == Hud.Charging) { layer = ChargingHud; w = 270 + extra; h = 32; r = 16; return; }
            if (_lineMode && !_peeking)
            {
                // Something is open under the island: shrink to a thin line and let clicks pass through.
                layer = null; w = notch ? 150 : 110; h = 5; r = 2.5; top = 0; return;
            }
            if (_timerEnd.HasValue) { layer = CompactTimer; w = 220 + extra; h = 32; r = 16; return; }
            if (_volume.MicMuted && _micMutedByUs) { layer = MicHud; w = 200 + extra; h = 32; r = 16; return; }
            if (Media.HasSession) { layer = CompactMedia; w = 236 + extra; h = 34; r = 17; return; }
            layer = null; w = notch ? 190 : 126; h = 32; r = notch ? 12 : 16;
        }

        private void UpdateVisual()
        {
            GetTarget(out FrameworkElement layer, out double w, out double h, out double r, out double top);
            if (layer != _currentLayer) SwitchLayer(layer);
            AnimateTo(w, h, r, top);
            RefreshLiveContent();
            UpdateAmbient();
            UpdateTimers();
            UpdateClickThrough();
            UpdateGlassTimer();
        }

        private void SwitchLayer(FrameworkElement next)
        {
            foreach (UIElement child in Layers.Children)
            {
                if (child == next) continue;
                child.BeginAnimation(OpacityProperty, null);
                child.Opacity = 0;
                child.Visibility = Visibility.Collapsed;
            }

            _currentLayer = next;
            if (next == null) return;

            next.Visibility = Visibility.Visible;
            next.BeginAnimation(OpacityProperty, null);
            next.Opacity = 0;
            next.BeginAnimation(OpacityProperty, new DoubleAnimation(0, 1, TimeSpan.FromMilliseconds(240))
            {
                BeginTime = TimeSpan.FromMilliseconds(70),
                EasingFunction = new CubicEase { EasingMode = EasingMode.EaseOut }
            });
        }

        private void SetExpanded(bool expanded)
        {
            if (_expanded == expanded) return;
            _expanded = expanded;
            if (expanded)
            {
                Tab start = _dragOver ? Tab.Shelf : (Media.HasSession && Media.IsPlaying ? Tab.Music : _lastTab);
                SelectTab(start);
            }
            else
            {
                DisableKeyboard();
                _dragOver = false;
                TodoInput.Visibility = Visibility.Collapsed;
                TodoList.Visibility = Visibility.Visible;
                HideSiteInput();
            }
            UpdateVisual();
        }

        private void ShowHud(Hud kind, int milliseconds)
        {
            if (_hud == Hud.TimerDone && kind != Hud.TimerDone) return;
            _hud = kind;
            _hudTimer.Stop();
            _hudTimer.Interval = TimeSpan.FromMilliseconds(milliseconds);
            _hudTimer.Start();
            UpdateVisual();
        }

        private void UpdateClickThrough()
        {
            bool through = _lineMode && !_peeking && !_expanded && _activeReminder == null && _hud != Hud.TimerDone && !_dragOver;
            if (through == _clickThrough) return;
            _clickThrough = through;
            if (through) Native.ChangeExStyle(_hwnd, Native.WS_EX_TRANSPARENT, 0);
            else Native.ChangeExStyle(_hwnd, 0, Native.WS_EX_TRANSPARENT);
        }

        /// <summary>Fades the blurred album-art glow in behind music, like the video.</summary>
        private void UpdateAmbient()
        {
            bool show = !_theme.Glass && Media.HasSession && Media.Art != null &&
                        (_currentLayer == CompactMedia || (_expanded && _tab == Tab.Music));
            if (show && !ReferenceEquals(_ambientFor, Media.Art))
            {
                // a tiny pre-blurred copy of the cover: looks the same as a live blur, costs nothing to draw
                _ambientFor = Media.Art;
                AmbientImage.Source = BoxBlur.SoftCopy(Media.Art as BitmapSource, 24, 3) ?? Media.Art;
            }
            if (show == _ambientShown) return;
            _ambientShown = show;
            AmbientHost.BeginAnimation(OpacityProperty, new DoubleAnimation(show ? 1 : 0, TimeSpan.FromMilliseconds(show ? 450 : 250)));
        }

        // ================================================================= spring animation

        private void AnimateTo(double w, double h, double r, double top)
        {
            _width.Target = w;
            _height.Target = h;
            _radius.Target = r;
            _top.Target = top;
            if (_blurred && !(_width.IsResting && _height.IsResting && _top.IsResting)) CaptureGlass(); // grab the glass for the new size straight away
            if (_rendering) return;
            if (_width.IsResting && _height.IsResting && _radius.IsResting && _top.IsResting) return;
            _rendering = true;
            Smooth.Busy = true;
            // Draw the open island's content once and just move that picture while the shape changes.
            ExpandedPanel.CacheMode = new BitmapCache { RenderAtScale = DpiScale(), SnapsToDevicePixels = true };
            _lastFrame = _clock.Elapsed.TotalSeconds;
            CompositionTarget.Rendering += OnRendering;
        }

        private void OnRendering(object sender, EventArgs e)
        {
            double now = _clock.Elapsed.TotalSeconds;
            double elapsed = now - _lastFrame;
            if (elapsed <= 0.0005) return;
            double dt = Math.Min(elapsed, 1.0 / 15); // a late frame catches up instead of playing in slow motion
            Smooth.Frame(elapsed, this, _settings);
            _lastFrame = now;

            bool moving = false;
            const double step = 1.0 / 240;
            double left = dt;
            while (left > 1e-9)
            {
                double s = Math.Min(step, left);
                left -= s;
                bool a = _width.Step(s);
                bool b = _height.Step(s);
                bool c = _radius.Step(s);
                bool d = _top.Step(s);
                moving = a || b || c || d;
            }

            ApplyFrame();

            if (!moving)
            {
                CompositionTarget.Rendering -= OnRendering;
                _rendering = false;
                Smooth.Busy = false;
                ExpandedPanel.CacheMode = null; // back to sharp, live content
            }
        }

        private void ApplyFrame()
        {
            bool notch = _settings.NotchStyle;
            double w = Math.Max(4, _width.Value);
            double h = Math.Max(2, _height.Value);
            double cornerScale = Math.Max(0, Math.Min(1, _settings.Corners));
            double r = Math.Max(0, Math.Min(_radius.Value * cornerScale, h / 2));
            double gap = notch ? 0 : Math.Max(0, _top.Value);

            // Notch style: push the top corners above the screen edge so only the bottom is rounded.
            double fullHeight = notch ? h + r : h;
            double islandTop = notch ? -r : gap;
            Island.Width = w;
            Island.Height = fullHeight;
            Island.Margin = new Thickness(0, islandTop, 0, 0);
            var corners = new CornerRadius(r);
            Island.CornerRadius = corners;
            Rim.CornerRadius = corners;
            Shine.CornerRadius = corners;
            Island.Clip = new RectangleGeometry(new Rect(0, 0, w, fullHeight), r, r);
            Layers.Margin = new Thickness(0, notch ? r : 0, 0, 0);

            bool ears = notch && h > 12;
            Visibility earVisibility = ears ? Visibility.Visible : Visibility.Collapsed;
            if (EarLeft.Visibility != earVisibility)
            {
                EarLeft.Visibility = earVisibility;
                EarRight.Visibility = earVisibility;
            }
            if (ears)
            {
                EarLeft.Fill = _theme.Background;
                EarRight.Fill = _theme.Background;
            }

            double left = (Width - w) / 2;
            if (GlassHost.Visibility == Visibility.Visible)
            {
                GlassHost.Clip = ears
                    ? NotchOutline(left, w, h, r, true)
                    : new RectangleGeometry(new Rect(left, islandTop, w, fullHeight), r, r);
            }

            // A notch gets one outline around its flared corners; the floating island keeps its ring.
            bool outline = ears && _theme.Rim;
            NotchRim.Visibility = outline ? Visibility.Visible : Visibility.Collapsed;
            Rim.Visibility = _theme.Rim && !outline ? Visibility.Visible : Visibility.Collapsed;
            if (outline)
            {
                NotchRim.Data = NotchOutline(left, w, h, r, false);
                NotchRim.Stroke = _theme.BrightRim ? BrightRimBrush : SoftRimBrush;
            }
        }

        private static readonly Brush BrightRimBrush = Frozen(Color.FromArgb(0xC8, 0xFF, 0xFF, 0xFF));
        private static readonly Brush SoftRimBrush = Frozen(Color.FromArgb(0x3C, 0xFF, 0xFF, 0xFF));

        /// <summary>The notch hanging from the top edge: flared top corners, straight sides, round bottom corners.</summary>
        private static Geometry NotchOutline(double x, double w, double h, double r, bool closed)
        {
            double ear = Math.Min(10, h / 2);
            r = Math.Max(0.01, Math.Min(r, h - ear));
            var geometry = new StreamGeometry();
            using (StreamGeometryContext c = geometry.Open())
            {
                c.BeginFigure(new Point(x - ear, 0), closed, closed);
                c.ArcTo(new Point(x, ear), new Size(ear, ear), 0, false, SweepDirection.Clockwise, true, true);
                c.LineTo(new Point(x, h - r), true, true);
                c.ArcTo(new Point(x + r, h), new Size(r, r), 0, false, SweepDirection.Counterclockwise, true, true);
                c.LineTo(new Point(x + w - r, h), true, true);
                c.ArcTo(new Point(x + w, h - r), new Size(r, r), 0, false, SweepDirection.Counterclockwise, true, true);
                c.LineTo(new Point(x + w, ear), true, true);
                c.ArcTo(new Point(x + w + ear, 0), new Size(ear, ear), 0, false, SweepDirection.Clockwise, true, true);
            }
            geometry.Freeze();
            return geometry;
        }

        // ================================================================= themes and liquid glass

        private void ApplyTheme(bool announce)
        {
            Island.Background = _theme.Background;
            GlassHost.Visibility = _theme.Glass ? Visibility.Visible : Visibility.Collapsed;
            _blurred = _theme.Glass && !_settings.ShowInCaptures && Native.HideFromCapture(_hwnd, true);
            if (!_blurred) Native.HideFromCapture(_hwnd, false);
            GlassHost.Background = _blurred ? Brushes.Black : SeeThroughBrush;
            GlassImage.Visibility = _blurred ? Visibility.Visible : Visibility.Collapsed;
            if (!_blurred) GlassClock.Visibility = Visibility.Collapsed;
            Shine.Visibility = _theme.Shine ? Visibility.Visible : Visibility.Collapsed;

            // Cards: solid dark grey on black, frosted white on glass and colour themes.
            _cardBrush = _theme.Card;
            Resources["CardBrush"] = _cardBrush;
            RefreshTiles();
            if (_expanded) SelectTab(_tab);

            if (_blurred) CaptureGlass();
            UpdateGlassTimer();
            UpdateAmbient();
            ApplyFrame();
            App.Instance?.Dock?.ApplyTheme();

            if (announce)
            {
                ThemeName.Text = _theme.Name;
                ThemeName.BeginAnimation(OpacityProperty, null);
                ThemeName.Opacity = 1;
                _themeNameTimer.Stop();
                _themeNameTimer.Start();
            }
        }

        internal static readonly Brush SeeThroughBrush = Frozen(Color.FromArgb(0x48, 0x06, 0x08, 0x14));
        private bool _blurred; // false: the glass is simply see-through

        public void ApplyGlassMode() => ApplyTheme(false);

        private bool GlassNeeded => _blurred && IsVisible && !(_lineMode && !_peeking && !_expanded && _hud == Hud.None && _activeReminder == null);

        private void UpdateGlassTimer()
        {
            bool need = GlassNeeded;
            if (need && !_glassTimer.IsEnabled) _glassTimer.Start();
            else if (!need && _glassTimer.IsEnabled) _glassTimer.Stop();
        }

        private void CaptureGlass()
        {
            if (!GlassNeeded) return;
            double s = DpiScale();
            try
            {
                // Only the area the island covers (plus a little room for it to grow), not the whole window.
                double w = Math.Min(Width, Math.Max(_width.Value, _width.Target) + 40);
                double h = Math.Min(Height, Math.Max(_height.Value + Math.Max(0, _top.Value), _height.Target + Math.Max(0, _top.Target)) + 24);
                double left = (Width - w) / 2;
                const int factor = 4;
                _sampler.BlurRadius = Math.Max(1, (int)Math.Round(_theme.Blur * s / factor / 1.7));
                _sampler.CaptureAsync(Dispatcher, (int)Math.Round((Left + left) * s), (int)Math.Round(Top * s),
                    (int)Math.Round(w * s), (int)Math.Round(h * s), factor, changed =>
                    {
                        if (!ReferenceEquals(GlassImage.Source, _sampler.Bitmap)) GlassImage.Source = _sampler.Bitmap;
                        GlassImage.Width = w;
                        GlassImage.Height = h;
                        GlassImage.Margin = new Thickness(left, 0, 0, 0);
                        GlassImage.Opacity = _sampler.Exposure;
                        PlaceGlassClock();
                        _glassTimer.Interval = TimeSpan.FromMilliseconds(App.Instance.WallpaperMoving ? 66 : changed ? 110 : 330);
                        // the island started growing while this one was being taken: get the bigger area too
                        if (w < Math.Min(Width, _width.Target + 40) - 1 || h < Math.Min(Height, _height.Target + Math.Max(0, _top.Target) + 24) - 1) CaptureGlass();
                    });
            }
            catch (Exception ex)
            {
                Log.Write(ex);
                _glassTimer.Stop();
            }
        }

        /// <summary>Shows the day clock through the glass, but only while the desktop is what's behind it.</summary>
        private void PlaceGlassClock()
        {
            DayClockWindow clock = App.Instance.DayClock;
            BitmapSource picture = clock != null && !_covered ? clock.SoftPicture : null;
            GlassClock.Visibility = picture != null ? Visibility.Visible : Visibility.Collapsed;
            if (picture == null) return;
            if (!ReferenceEquals(GlassClock.Source, picture)) GlassClock.Source = picture;
            GlassClock.Width = clock.ActualWidth;
            GlassClock.Height = clock.ActualHeight;
            GlassClock.Margin = new Thickness(clock.Left - Left, clock.Top - Top, -5000, -5000);
        }

        private void Theme_Click(object sender, RoutedEventArgs e)
        {
            _theme = _theme.Next();
            _settings.Theme = _theme.Name;
            _settings.Save();
            ApplyTheme(true);
        }

        // ================================================================= tabs

        private void SelectTab(Tab tab)
        {
            bool heightChanges = TabHeight(tab) != TabHeight(_tab);
            _tab = tab;
            foreach (KeyValuePair<Tab, TabView> pair in _tabs)
            {
                bool selected = pair.Key == tab;
                pair.Value.Brush.Color = selected ? Colors.White : Color.FromRgb(0xB0, 0xB2, 0xBE);
                pair.Value.Dot.Visibility = selected ? Visibility.Visible : Visibility.Hidden;
            }

            MusicTab.Visibility = tab == Tab.Music ? Visibility.Visible : Visibility.Collapsed;
            WidgetsTab.Visibility = tab == Tab.Widgets ? Visibility.Visible : Visibility.Collapsed;
            ShelfTab.Visibility = tab == Tab.Shelf ? Visibility.Visible : Visibility.Collapsed;
            ClipboardTab.Visibility = tab == Tab.Clipboard ? Visibility.Visible : Visibility.Collapsed;
            RemindersTab.Visibility = tab == Tab.Reminders ? Visibility.Visible : Visibility.Collapsed;
            ControlsTab.Visibility = tab == Tab.Controls ? Visibility.Visible : Visibility.Collapsed;
            WebTab.Visibility = tab == Tab.Web ? Visibility.Visible : Visibility.Collapsed;
            AppsTab.Visibility = tab == Tab.Apps ? Visibility.Visible : Visibility.Collapsed;
            PhoneTab.Visibility = tab == Tab.Phone ? Visibility.Visible : Visibility.Collapsed;
            SoundTab.Visibility = tab == Tab.Sound ? Visibility.Visible : Visibility.Collapsed;

            switch (tab)
            {
                case Tab.Music: RefreshMusic(); break;
                case Tab.Widgets: _stats.Sample(); RefreshWidgets(); break;
                case Tab.Shelf: RefreshShelf(); break;
                case Tab.Clipboard: RefreshClipboard(); break;
                case Tab.Reminders: RefreshReminders(); break;
                case Tab.Controls: RefreshControls(); break;
                case Tab.Web: RefreshWeb(); break;
                case Tab.Apps: RefreshApps(); break;
                case Tab.Phone: RefreshPhone(); break;
                case Tab.Sound: RefreshSound(); break;
            }
            UpdateAmbient();
            UpdateTimers();
            if (heightChanges && _expanded) UpdateVisual();
        }

        private void RefreshLiveContent()
        {
            if (Media.HasSession) SetArt(CompactArt, Media.Art);
            UpdateTimerTexts();
            UpdateBattery();
            if (!_expanded) return;
            switch (_tab)
            {
                case Tab.Music: RefreshMusic(); break;
                case Tab.Widgets: RefreshWidgets(); break;
            }
        }

        // ---------------------------------------------------------------- music

        private void RefreshMusic()
        {
            bool has = Media.HasSession;
            MusicContent.Visibility = has ? Visibility.Visible : Visibility.Collapsed;
            NoMusic.Visibility = has ? Visibility.Collapsed : Visibility.Visible;
            if (!has) return;

            TitleText.Text = Media.Title;
            ArtistText.Text = Media.Artist;
            ArtistText.Foreground = _accent;
            SetArt(ExpandedArt, Media.Art);
            PlayIcon.Visibility = Media.IsPlaying ? Visibility.Collapsed : Visibility.Visible;
            PauseIcon.Visibility = Media.IsPlaying ? Visibility.Visible : Visibility.Collapsed;
            if (!MusicVolume.IsDragging) MusicVolume.Value = _volume.Muted ? 0 : _volume.Level;
            DrawWave(false);
        }

        private void DrawWave(bool advance)
        {
            if (!_expanded || _tab != Tab.Music || !Media.HasSession) return;

            TimeSpan duration = Media.Duration;
            bool timeline = duration > TimeSpan.FromSeconds(1);
            SeekArea.Visibility = timeline ? Visibility.Visible : Visibility.Hidden;
            ElapsedText.Visibility = timeline ? Visibility.Visible : Visibility.Hidden;
            RemainingText.Visibility = timeline ? Visibility.Visible : Visibility.Hidden;
            if (!timeline) return;

            TimeSpan position = Media.CurrentPosition;
            double fraction = Math.Max(0, Math.Min(1, position.TotalSeconds / duration.TotalSeconds));
            double total = SeekArea.ActualWidth > 0 ? SeekArea.ActualWidth : 440;
            double x = total * fraction;

            if (advance) _wavePhase += 0.147;
            double targetAmp = Media.IsPlaying ? 3.0 : 0;
            _waveAmp += (targetAmp - _waveAmp) * 0.08;

            var geometry = new StreamGeometry();
            using (StreamGeometryContext ctx = geometry.Open())
            {
                const double mid = 11;
                ctx.BeginFigure(new Point(0, mid + _waveAmp * Math.Sin(-_wavePhase)), false, false);
                for (double px = 2; px <= x - 3; px += 2)
                    ctx.LineTo(new Point(px, mid + _waveAmp * Math.Sin(px / 18.0 * 2 * Math.PI - _wavePhase)), true, true);
            }
            geometry.Freeze();
            WavePath.Data = geometry;
            WavePath.Stroke = _accent;

            SeekRest.Margin = new Thickness(Math.Min(total, x + 5), 0, 0, 0);
            SeekRest.Width = Math.Max(0, total - x - 5);
            SeekKnob.Margin = new Thickness(Math.Max(0, x - 2), 0, 0, 0);
            ElapsedText.Text = Format(position);
            RemainingText.Text = "-" + Format(duration - position);
        }

        private static void SetArt(Border target, ImageSource image)
        {
            if (ReferenceEquals(target.Tag, image) && target.Background != null) return;
            target.Tag = image;
            target.Background = image != null ? new ImageBrush(image) { Stretch = Stretch.UniformToFill } : PlaceholderBrush;
        }

        private void Seek_MouseLeftButtonUp(object sender, MouseButtonEventArgs e)
        {
            double width = Math.Max(1, SeekArea.ActualWidth);
            Media.Seek(Math.Max(0, Math.Min(1, e.GetPosition(SeekArea).X / width)));
            e.Handled = true;
        }

        private void PlayPause_Click(object sender, RoutedEventArgs e) => Media.TogglePlayPause();
        private void Next_Click(object sender, RoutedEventArgs e) => Media.Next();
        private void Previous_Click(object sender, RoutedEventArgs e) => Media.Previous();

        // ---------------------------------------------------------------- widgets

        private void RefreshWidgets()
        {
            DateTime now = DateTime.Now;
            CalDay.Text = now.Day.ToString();
            CalWeekday.Text = now.ToString("ddd", CultureInfo.InvariantCulture).ToUpperInvariant();
            CalMonth.Text = now.ToString("MMM", CultureInfo.InvariantCulture).ToUpperInvariant();
            CalWeek.Text = "Week " + ISOWeek.GetWeekOfYear(now);
            BuildWeekStrip(now);
            UpdateFocus();
            UpdateStats();
            UpdateBattery();
        }

        private DateTime _stripDate = DateTime.MinValue;

        private void BuildWeekStrip(DateTime now)
        {
            if (_stripDate == now.Date && CalStrip.Children.Count == 7) return;
            _stripDate = now.Date;
            CalStrip.Children.Clear();
            DateTime sunday = now.Date.AddDays(-(int)now.DayOfWeek);
            for (int i = 0; i < 7; i++)
            {
                DateTime day = sunday.AddDays(i);
                bool today = day == now.Date;
                var stack = new StackPanel { HorizontalAlignment = HorizontalAlignment.Center };
                stack.Children.Add(new TextBlock
                {
                    Text = day.ToString("ddd", CultureInfo.InvariantCulture).Substring(0, 1),
                    FontSize = 10,
                    FontWeight = FontWeights.SemiBold,
                    Foreground = today ? Brushes.White : SecondaryBrush,
                    HorizontalAlignment = HorizontalAlignment.Center
                });
                stack.Children.Add(new TextBlock
                {
                    Text = day.Day.ToString(),
                    FontSize = 12,
                    FontWeight = FontWeights.Bold,
                    Foreground = Brushes.White,
                    HorizontalAlignment = HorizontalAlignment.Center
                });
                CalStrip.Children.Add(new Border
                {
                    CornerRadius = new CornerRadius(8),
                    Padding = new Thickness(0, 2, 0, 3),
                    Margin = new Thickness(1, 0, 1, 0),
                    Background = today ? new SolidColorBrush(Color.FromArgb(0x40, 0xFF, 0xFF, 0xFF)) : Brushes.Transparent,
                    Child = stack
                });
            }
        }

        private TimeSpan FocusLeft()
        {
            if (_timerEnd.HasValue)
            {
                TimeSpan left = _timerEnd.Value - DateTime.Now;
                return left < TimeSpan.Zero ? TimeSpan.Zero : left;
            }
            return _timerPausedLeft ?? TimeSpan.FromMinutes(_focusMinutes);
        }

        private void UpdateFocus()
        {
            TimeSpan left = FocusLeft();
            FocusTimeText.Text = Format(TimeSpan.FromSeconds(Math.Ceiling(left.TotalSeconds)));
            FocusSubText.Text = _focusMinutes + " + 5 min";
            bool running = _timerEnd.HasValue;
            FocusPlayIcon.Visibility = running ? Visibility.Collapsed : Visibility.Visible;
            FocusPauseIcon.Visibility = running ? Visibility.Visible : Visibility.Collapsed;

            double total = _focusMinutes * 60.0;
            double fraction = Math.Max(0, Math.Min(1, left.TotalSeconds / total));
            FocusRingArc.Data = Ring(36, 36, 34, (running || _timerPausedLeft.HasValue) ? fraction : 1);
            FocusRingArc.Stroke = running ? OrangeBrush : Brushes.White;
        }

        /// <summary>An arc around a circle, starting at 12 o'clock, for the given fraction (0..1).</summary>
        private static Geometry Ring(double cx, double cy, double radius, double fraction)
        {
            if (fraction >= 0.999) return new EllipseGeometry(new Point(cx, cy), radius, radius);
            if (fraction <= 0.001) return Geometry.Empty;
            double angle = fraction * 2 * Math.PI;
            var start = new Point(cx, cy - radius);
            var end = new Point(cx + radius * Math.Sin(angle), cy - radius * Math.Cos(angle));
            var figure = new PathFigure { StartPoint = start, IsClosed = false };
            figure.Segments.Add(new ArcSegment(end, new Size(radius, radius), 0, fraction > 0.5, SweepDirection.Clockwise, true));
            var geometry = new PathGeometry();
            geometry.Figures.Add(figure);
            return geometry;
        }

        private void FocusPlay_Click(object sender, RoutedEventArgs e)
        {
            if (_timerEnd.HasValue)
            {
                _timerPausedLeft = _timerEnd.Value - DateTime.Now;
                _timerEnd = null;
            }
            else
            {
                _timerEnd = DateTime.Now + (_timerPausedLeft ?? TimeSpan.FromMinutes(_focusMinutes));
                _timerPausedLeft = null;
            }
            UpdateFocus();
            UpdateTimers();
        }

        private void FocusMinus_Click(object sender, RoutedEventArgs e) => ChangeFocus(-5);
        private void FocusPlus_Click(object sender, RoutedEventArgs e) => ChangeFocus(5);

        private void ChangeFocus(int minutes)
        {
            if (_timerEnd.HasValue)
            {
                _timerEnd = _timerEnd.Value.AddMinutes(minutes);
                if (_timerEnd.Value <= DateTime.Now) _timerEnd = DateTime.Now.AddMinutes(1);
            }
            _focusMinutes = Math.Max(5, Math.Min(120, _focusMinutes + minutes));
            if (!_timerEnd.HasValue) _timerPausedLeft = null;
            UpdateFocus();
        }

        private void UpdateStats()
        {
            StatsCpuText.Text = (int)Math.Round(_stats.Cpu) + "%";
            StatsRamText.Text = (int)Math.Round(_stats.Ram) + "%";
            StatsCpuLine.Points = Spark(_stats.CpuHistory, StatsCpuLine.ActualWidth > 0 ? StatsCpuLine.ActualWidth : 110, 12);
            StatsRamLine.Points = Spark(_stats.RamHistory, StatsRamLine.ActualWidth > 0 ? StatsRamLine.ActualWidth : 110, 12);
        }

        private static PointCollection Spark(List<double> values, double width, double height)
        {
            var points = new PointCollection();
            if (values.Count == 0) return points;
            double step = width / 29.0;
            double x = width - step * (values.Count - 1);
            foreach (double v in values)
            {
                points.Add(new Point(x, height - Math.Max(0, Math.Min(100, v)) / 100 * height));
                x += step;
            }
            return points;
        }

        private void UpdateBattery()
        {
            double fraction = Math.Max(0.04, _power.Percent / 100.0);
            ChargingPercent.Text = _power.Percent + "%";
            ChargingFill.Width = (25 - 2 * 1.2 - 2 * 1.6) * fraction;

            double track = StatsBatteryTrack.ActualWidth > 0 ? StatsBatteryTrack.ActualWidth - 4 : 100;
            if (!_power.HasBattery)
            {
                StatsBatteryText.Text = "AC";
                StatsBatteryFill.Width = Math.Max(0, track);
                StatsBatteryFill.Background = GreenBrush;
                return;
            }
            StatsBatteryText.Text = _power.Percent + "%";
            StatsBatteryFill.Width = Math.Max(0, track * fraction);
            StatsBatteryFill.Background = _power.PluggedIn ? GreenBrush : (_power.Percent <= 20 ? RedBrush : Brushes.White);
        }

        private void RefreshTodos()
        {
            TodoList.Children.Clear();
            List<TodoItem> open = _settings.Todos.Where(t => !t.Done).ToList();
            TodoHeader.Text = open.Count > 0 ? "To do  " + open.Count : "To do";
            if (open.Count == 0)
            {
                TodoList.Children.Add(new TextBlock { Text = "All done", FontSize = 11, Foreground = SecondaryBrush });
                return;
            }
            foreach (TodoItem item in open.Take(2))
            {
                var row = new StackPanel { Orientation = Orientation.Horizontal, Background = Brushes.Transparent, Cursor = Cursors.Hand, Margin = new Thickness(0, 1, 0, 1) };
                row.Children.Add(new Ellipse { Width = 11, Height = 11, Stroke = SecondaryBrush, StrokeThickness = 1.3, VerticalAlignment = VerticalAlignment.Center });
                row.Children.Add(new TextBlock { Text = item.Text, FontSize = 11.5, Margin = new Thickness(6, 0, 0, 0), TextTrimming = TextTrimming.CharacterEllipsis, MaxWidth = 150, VerticalAlignment = VerticalAlignment.Center });
                TodoItem captured = item;
                row.MouseLeftButtonUp += (s, e) =>
                {
                    _settings.Todos.Remove(captured);
                    _settings.Save();
                    RefreshTodos();
                    e.Handled = true;
                };
                TodoList.Children.Add(row);
            }
        }

        private void TodoAdd_Click(object sender, RoutedEventArgs e)
        {
            TodoList.Visibility = Visibility.Collapsed;
            TodoInput.Visibility = Visibility.Visible;
            TodoInput.Text = "";
            EnableKeyboard(TodoInput);
        }

        private void TodoInput_KeyDown(object sender, KeyEventArgs e)
        {
            if (e.Key == Key.Enter)
            {
                string text = TodoInput.Text.Trim();
                if (text.Length > 0)
                {
                    _settings.Todos.Add(new TodoItem { Text = text });
                    _settings.Save();
                }
                TodoInput.Visibility = Visibility.Collapsed;
                TodoList.Visibility = Visibility.Visible;
                RefreshTodos();
                DisableKeyboard();
                e.Handled = true;
            }
            else if (e.Key == Key.Escape)
            {
                TodoInput.Visibility = Visibility.Collapsed;
                TodoList.Visibility = Visibility.Visible;
                DisableKeyboard();
                e.Handled = true;
            }
        }

        private void UpdateTimerTexts()
        {
            if (!_timerEnd.HasValue) return;
            TimeSpan left = _timerEnd.Value - DateTime.Now;
            if (left < TimeSpan.Zero) left = TimeSpan.Zero;
            CompactTimerText.Text = Format(TimeSpan.FromSeconds(Math.Ceiling(left.TotalSeconds)));
        }

        // ---------------------------------------------------------------- shelf (drop files)

        private void Island_DragEnter(object sender, DragEventArgs e)
        {
            if (!e.Data.GetDataPresent(DataFormats.FileDrop))
            {
                e.Effects = DragDropEffects.None;
                e.Handled = true;
                return;
            }
            e.Effects = DragDropEffects.Copy;
            e.Handled = true;
            _leaveTimer.Stop();
            if (!_dragOver)
            {
                _dragOver = true;
                if (!_expanded) SetExpanded(true);
                SelectTab(Tab.Shelf);
                UpdateClickThrough();
            }
        }

        private void Island_DragOver(object sender, DragEventArgs e)
        {
            e.Effects = e.Data.GetDataPresent(DataFormats.FileDrop) ? DragDropEffects.Copy : DragDropEffects.None;
            e.Handled = true;
            _leaveTimer.Stop();
        }

        private void Island_DragLeave(object sender, DragEventArgs e)
        {
            _leaveTimer.Stop();
            _leaveTimer.Start();
        }

        private void Island_Drop(object sender, DragEventArgs e)
        {
            if (e.Data.GetData(DataFormats.FileDrop) is string[] files) AddToShelf(files);
            _dragOver = false;
            e.Handled = true;
            UpdateClickThrough();
        }

        private void AddToShelf(IEnumerable<string> files)
        {
            foreach (string file in files)
            {
                if (string.IsNullOrWhiteSpace(file)) continue;
                if (_shelf.Contains(file, StringComparer.OrdinalIgnoreCase)) continue;
                _shelf.Add(file);
            }
            RefreshShelf();
        }

        private void RefreshShelf()
        {
            ShelfList.Children.Clear();
            ShelfHeader.Text = _shelf.Count == 0 ? "Shelf" : "Shelf  ·  " + _shelf.Count + (_shelf.Count == 1 ? " file" : " files");
            ShelfEmpty.Visibility = _shelf.Count == 0 ? Visibility.Visible : Visibility.Collapsed;

            foreach (string path in _shelf)
            {
                var image = new Image { Width = 54, Height = 54, Stretch = Stretch.Uniform, Source = Shell.GetImage(path, 96, false) };
                RenderOptions.SetBitmapScalingMode(image, BitmapScalingMode.HighQuality);
                string name = System.IO.Path.GetFileName(path.TrimEnd('\\'));
                var label = new TextBlock
                {
                    Text = string.IsNullOrEmpty(name) ? path : name,
                    FontSize = 11,
                    TextTrimming = TextTrimming.CharacterEllipsis,
                    TextAlignment = TextAlignment.Center,
                    MaxWidth = 76,
                    Margin = new Thickness(0, 5, 0, 0)
                };
                var tile = new StackPanel { Width = 80, Margin = new Thickness(0, 0, 4, 0), Background = Brushes.Transparent, Cursor = Cursors.Hand, ToolTip = path };
                tile.Children.Add(image);
                tile.Children.Add(label);

                string captured = path;
                tile.MouseLeftButtonDown += (s, e) =>
                {
                    if (e.ClickCount == 2) { Shell.Open(captured); return; }
                    _dragStart = e.GetPosition(this);
                    _dragPath = captured;
                };
                tile.MouseMove += (s, e) =>
                {
                    if (e.LeftButton != MouseButtonState.Pressed || _dragPath != captured) return;
                    Vector moved = e.GetPosition(this) - _dragStart;
                    if (Math.Abs(moved.X) < 6 && Math.Abs(moved.Y) < 6) return;
                    _dragPath = null;
                    try
                    {
                        var data = new DataObject(DataFormats.FileDrop, new[] { captured });
                        DragDrop.DoDragDrop(tile, data, DragDropEffects.Copy | DragDropEffects.Move | DragDropEffects.Link);
                    }
                    catch (Exception ex) { Log.Write(ex); }
                };
                tile.MouseRightButtonUp += (s, e) =>
                {
                    _shelf.Remove(captured);
                    RefreshShelf();
                    e.Handled = true;
                };
                ShelfList.Children.Add(tile);
            }
        }

        private void ShelfClear_Click(object sender, RoutedEventArgs e)
        {
            _shelf.Clear();
            RefreshShelf();
        }

        private void HorizontalScroll_PreviewMouseWheel(object sender, MouseWheelEventArgs e)
        {
            ShelfScroll.ScrollToHorizontalOffset(ShelfScroll.HorizontalOffset - e.Delta / 2.0);
            e.Handled = true;
        }

        // ---------------------------------------------------------------- clipboard history

        private void ReadClipboard()
        {
            try
            {
                ClipItem item = null;
                if (Clipboard.ContainsText())
                {
                    string text = Clipboard.GetText();
                    if (!string.IsNullOrWhiteSpace(text)) item = new ClipItem { Text = text };
                }
                else if (Clipboard.ContainsFileDropList())
                {
                    StringCollection files = Clipboard.GetFileDropList();
                    if (files.Count > 0) item = new ClipItem { Files = files.Cast<string>().ToArray() };
                }
                else if (Clipboard.ContainsImage())
                {
                    BitmapSource image = Clipboard.GetImage();
                    if (image != null)
                    {
                        if (image.CanFreeze) image.Freeze();
                        item = new ClipItem { Image = image };
                    }
                }
                if (item == null) return;

                if (item.Text != null) _clips.RemoveAll(c => c.Text == item.Text);
                if (item.Files != null)
                {
                    string key = string.Join("|", item.Files);
                    _clips.RemoveAll(c => c.Files != null && string.Join("|", c.Files) == key);
                }
                _clips.Insert(0, item);

                List<ClipItem> images = _clips.Where(c => c.Image != null).ToList();
                for (int i = 4; i < images.Count; i++) _clips.Remove(images[i]);
                while (_clips.Count > 25) _clips.RemoveAt(_clips.Count - 1);

                if (_expanded && _tab == Tab.Clipboard) RefreshClipboard();
            }
            catch
            {
                // The clipboard can be busy for a moment; the next copy is picked up anyway.
            }
        }

        private void RefreshClipboard()
        {
            ClipList.Children.Clear();
            ClipEmpty.Visibility = _clips.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
            ClipHeader.Text = _clips.Count == 0 ? "Clipboard" : "Clipboard  ·  " + _clips.Count;

            foreach (ClipItem clip in _clips)
            {
                var grid = new Grid();
                grid.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
                grid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
                grid.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });

                FrameworkElement thumb;
                string text;
                if (clip.Image != null)
                {
                    thumb = new Border { Width = 34, Height = 24, CornerRadius = new CornerRadius(5), Background = new ImageBrush(clip.Image) { Stretch = Stretch.UniformToFill } };
                    text = "Image  ·  " + clip.Image.PixelWidth + " × " + clip.Image.PixelHeight;
                }
                else if (clip.Files != null)
                {
                    thumb = new Image { Width = 22, Height = 22, Source = Shell.GetImage(clip.Files[0], 48, false) };
                    text = clip.Files.Length == 1 ? System.IO.Path.GetFileName(clip.Files[0]) : clip.Files.Length + " files  ·  " + System.IO.Path.GetFileName(clip.Files[0]);
                }
                else
                {
                    thumb = Glyphs.Icon(Glyphs.Copy, null, SecondaryBrush, 14, 1.4);
                    text = clip.Text.Replace("\r\n", "  ").Replace('\n', ' ').Replace('\t', ' ').Trim();
                }
                thumb.VerticalAlignment = VerticalAlignment.Center;
                thumb.Margin = new Thickness(0, 0, 10, 0);
                grid.Children.Add(thumb);

                var label = new TextBlock { Text = text, FontSize = 12.5, TextTrimming = TextTrimming.CharacterEllipsis, VerticalAlignment = VerticalAlignment.Center };
                Grid.SetColumn(label, 1);
                grid.Children.Add(label);

                var time = new TextBlock { Text = Ago(clip.Time), FontSize = 11, Foreground = SecondaryBrush, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(8, 0, 0, 0) };
                Grid.SetColumn(time, 2);
                grid.Children.Add(time);

                var row = new Border { CornerRadius = new CornerRadius(12), Background = _cardBrush, Padding = new Thickness(10, 6, 10, 6), Margin = new Thickness(0, 0, 0, 5), Cursor = Cursors.Hand, Child = grid };
                ClipItem captured = clip;
                row.MouseLeftButtonUp += (s, e) =>
                {
                    CopyBack(captured);
                    time.Text = "Copied";
                    time.Foreground = GreenBrush;
                    e.Handled = true;
                };
                ClipList.Children.Add(row);
            }
        }

        private static void CopyBack(ClipItem clip)
        {
            try
            {
                if (clip.Text != null) Clipboard.SetText(clip.Text);
                else if (clip.Files != null)
                {
                    var files = new StringCollection();
                    files.AddRange(clip.Files);
                    Clipboard.SetFileDropList(files);
                }
                else if (clip.Image != null) Clipboard.SetImage(clip.Image);
            }
            catch (Exception ex) { Log.Write(ex); }
        }

        private void ClipClear_Click(object sender, RoutedEventArgs e)
        {
            _clips.Clear();
            RefreshClipboard();
        }

        // ---------------------------------------------------------------- reminders

        private void ReminderInput_TextChanged(object sender, TextChangedEventArgs e)
        {
            ReminderPlaceholder.Visibility = string.IsNullOrEmpty(ReminderInput.Text) ? Visibility.Visible : Visibility.Collapsed;
        }

        private void ReminderInput_KeyDown(object sender, KeyEventArgs e)
        {
            if (e.Key == Key.Enter)
            {
                AddReminder(DateTime.Now.AddMinutes(10));
                e.Handled = true;
            }
            else if (e.Key == Key.Escape)
            {
                ReminderInput.Text = "";
                DisableKeyboard();
                e.Handled = true;
            }
        }

        private void ReminderAdd_Click(object sender, RoutedEventArgs e)
        {
            string tag = (sender as Button)?.Tag as string;
            DateTime due;
            if (tag == "tomorrow") due = DateTime.Today.AddDays(1).AddHours(9);
            else if (int.TryParse(tag, out int minutes)) due = DateTime.Now.AddMinutes(minutes);
            else return;
            AddReminder(due);
        }

        private void AddReminder(DateTime due)
        {
            string text = ReminderInput.Text.Trim();
            if (text.Length == 0) text = "Reminder";
            _settings.Reminders.Add(new ReminderItem { Text = text, Due = due });
            _settings.Save();
            ReminderInput.Text = "";
            DisableKeyboard();
            RefreshReminders();
        }

        private void RefreshReminders()
        {
            ReminderList.Children.Clear();
            List<ReminderItem> items = _settings.Reminders.OrderBy(r => r.Due).ToList();
            ReminderEmpty.Visibility = items.Count == 0 ? Visibility.Visible : Visibility.Collapsed;

            foreach (ReminderItem item in items)
            {
                var grid = new Grid();
                grid.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
                grid.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
                grid.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
                grid.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });

                Grid bell = Glyphs.Icon(Glyphs.Bell, null, OrangeBrush, 14, 1.5);
                bell.VerticalAlignment = VerticalAlignment.Center;
                bell.Margin = new Thickness(0, 0, 10, 0);
                grid.Children.Add(bell);

                var label = new TextBlock { Text = item.Text, FontSize = 12.5, TextTrimming = TextTrimming.CharacterEllipsis, VerticalAlignment = VerticalAlignment.Center };
                Grid.SetColumn(label, 1);
                grid.Children.Add(label);

                var when = new TextBlock { Text = WhenText(item.Due), FontSize = 11, Foreground = SecondaryBrush, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(8, 0, 8, 0) };
                Grid.SetColumn(when, 2);
                grid.Children.Add(when);

                var remove = new Button { Style = (Style)FindResource("BareButton"), Width = 22, Height = 22, Content = Glyphs.Icon(Glyphs.Close, null, SecondaryBrush, 11, 1.8) };
                ReminderItem captured = item;
                remove.Click += (s, e) =>
                {
                    _settings.Reminders.Remove(captured);
                    _settings.Save();
                    RefreshReminders();
                };
                Grid.SetColumn(remove, 3);
                grid.Children.Add(remove);

                ReminderList.Children.Add(new Border { CornerRadius = new CornerRadius(12), Background = _cardBrush, Padding = new Thickness(10, 4, 6, 4), Margin = new Thickness(0, 0, 0, 5), Child = grid });
            }
        }

        private void CheckReminders()
        {
            if (_activeReminder != null) return;
            ReminderItem due = _settings.Reminders.Where(r => r.Due <= DateTime.Now).OrderBy(r => r.Due).FirstOrDefault();
            if (due == null) return;

            _activeReminder = due;
            ReminderHudText.Text = due.Text;
            ReminderHudTime.Text = "Reminder  ·  " + due.Due.ToString("h:mm tt");
            PlayChime();
            if (_expanded && !_keyboardMode) _expanded = false;
            UpdateVisual();
        }

        private void ReminderSnooze_Click(object sender, RoutedEventArgs e)
        {
            if (_activeReminder != null)
            {
                _activeReminder.Due = DateTime.Now.AddMinutes(10);
                _settings.Save();
            }
            _activeReminder = null;
            _chime?.Stop();
            RefreshReminders();
            UpdateVisual();
        }

        private void ReminderDone_Click(object sender, RoutedEventArgs e)
        {
            if (_activeReminder != null)
            {
                _settings.Reminders.Remove(_activeReminder);
                _settings.Save();
            }
            _activeReminder = null;
            _chime?.Stop();
            RefreshReminders();
            UpdateVisual();
        }

        // ---------------------------------------------------------------- controls

        private async void RefreshControls()
        {
            if (!VolumeSlider.IsDragging) VolumeSlider.Value = _volume.Muted ? 0 : _volume.Level;
            RefreshTiles();

            int? brightness = await BrightnessService.GetAsync();
            BrightnessSlider.SetAvailable(brightness.HasValue);
            if (brightness.HasValue && !BrightnessSlider.IsDragging) BrightnessSlider.Value = brightness.Value / 100.0;
        }

        // ---------------------------------------------------------------- keyboard (only while typing)

        private void TextInput_PreviewMouseLeftButtonDown(object sender, MouseButtonEventArgs e)
        {
            if (sender is Control control) EnableKeyboard(control);
        }

        private void EnableKeyboard(Control target)
        {
            if (!_keyboardMode)
            {
                _keyboardMode = true;
                Native.ChangeExStyle(_hwnd, 0, Native.WS_EX_NOACTIVATE);
                Activate();
                Native.SetForegroundWindow(_hwnd);
            }
            target.Focus();
            Keyboard.Focus(target);
        }

        private void DisableKeyboard()
        {
            if (!_keyboardMode) return;
            _keyboardMode = false;
            Keyboard.ClearFocus();
            Native.ChangeExStyle(_hwnd, Native.WS_EX_NOACTIVATE, 0);
        }

        // ================================================================= equalizer + timers

        private void AnimateBars()
        {
            if (_currentLayer != CompactMedia) return;
            var levels = new int[EqColumns];
            for (int c = 0; c < EqColumns; c++) levels[c] = 1 + _random.Next(EqRows);
            SetEqLevels(levels);
        }

        private void UpdateTimers()
        {
            bool needTick = _expanded || _timerEnd.HasValue;
            if (needTick && !_uiTick.IsEnabled) _uiTick.Start();
            else if (!needTick && _uiTick.IsEnabled) _uiTick.Stop();

            bool needBars = Media.HasSession && Media.IsPlaying && _currentLayer == CompactMedia;
            if (needBars && !_barTimer.IsEnabled) _barTimer.Start();
            else if (!needBars && _barTimer.IsEnabled)
            {
                _barTimer.Stop();
                SetEqLevels(null);
            }

            bool needWave = _expanded && _tab == Tab.Music && Media.HasSession && (Media.IsPlaying || _waveAmp > 0.05);
            if (needWave && !_waveTimer.IsEnabled) _waveTimer.Start();
            else if (!needWave && _waveTimer.IsEnabled) _waveTimer.Stop();
        }

        // ================================================================= events from services

        private void OnMediaChanged()
        {
            Color accent = Media.Art != null ? Media.Accent : DefaultAccent;
            if (accent != _lastAccent)
            {
                _lastAccent = accent;
                _accent.BeginAnimation(SolidColorBrush.ColorProperty, new ColorAnimation(accent, TimeSpan.FromMilliseconds(450)));
            }
            UpdateVisual();
        }

        private void OnVolumeChanged(float level, bool muted)
        {
            double width = muted ? 0 : 104 * level;
            VolumeFill.BeginAnimation(WidthProperty, new DoubleAnimation(width, TimeSpan.FromMilliseconds(120)));
            if (!MusicVolume.IsDragging) MusicVolume.Value = muted ? 0 : level;
            if (!VolumeSlider.IsDragging) VolumeSlider.Value = muted ? 0 : level;
            if (_expanded) RefreshTiles();

            if ((DateTime.Now - _startedAt).TotalSeconds < 2) return;
            if (!_expanded) ShowHud(Hud.Volume, 1500);
        }

        private void OnMicChanged(bool muted)
        {
            if ((DateTime.Now - _micToggledAt).TotalSeconds < 3) _micMutedByUs = muted;
            else if (!muted) _micMutedByUs = false;
            RefreshMicHud();
            RefreshTiles();
            if (!_expanded) ShowHud(Hud.Mic, 1500);
        }

        private void RefreshMicHud()
        {
            bool available = _volume.MicAvailable;
            bool muted = _volume.MicMuted;
            Brush color = !available ? SecondaryBrush : muted ? RedBrush : GreenBrush;
            MicHudIcon.Content = Glyphs.Icon(Glyphs.Mic + (muted || !available ? " " + Glyphs.Slash : ""), null, color, 17, 1.6);
            MicHudText.Text = !available ? "No mic" : muted ? "Mic muted" : "Mic on";
            MicHudText.Foreground = color;
        }

        private void OnPowerChanged()
        {
            bool plugged = _power.PluggedIn;
            if (_powerSeen && _power.HasBattery && plugged && !_lastPlugged) ShowHud(Hud.Charging, 2600);
            _lastPlugged = plugged;
            _powerSeen = true;
            UpdateBattery();
        }

        private void OnUiTick()
        {
            if (_timerEnd.HasValue && DateTime.Now >= _timerEnd.Value)
            {
                _timerEnd = null;
                _timerPausedLeft = null;
                PlayChime();
                if (_expanded && _tab == Tab.Widgets) UpdateFocus();
                ShowHud(Hud.TimerDone, 10000);
                return;
            }
            UpdateTimerTexts();
            if (_expanded && _tab == Tab.Music && !_waveTimer.IsEnabled) DrawWave(false);
            if (_expanded && _tab == Tab.Widgets) UpdateFocus();
        }

        private void OnHousekeeping()
        {
            if (_rendering) return; // next second is soon enough
            // Full-screen videos keep the island (it shows what's playing); only hide it if the user asked to.
            bool fullscreen = _settings.HideInFullscreen && Native.IsFullscreenAppRunning();
            if (fullscreen != _fullscreenHidden)
            {
                _fullscreenHidden = fullscreen;
                ApplyWindowVisibility();
            }

            if (IsVisible) Native.KeepOnTop(_hwnd);
            _power.Poll();
            if (++_houseTicks % 5 == 0) _volume.CheckDefaultDevice();
            CheckReminders();

            if (_expanded && _tab == Tab.Widgets)
            {
                _stats.Sample();
                RefreshWidgets();
            }
        }

        // ================================================================= hiding over apps + peeking from the top edge

        private void OnWatch()
        {
            if (_hwnd == IntPtr.Zero || !IsVisible) return;
            double s = DpiScale();
            Native.GetCursorPos(out Native.POINT cursor);
            double centerX = (Left + Width / 2) * s;
            bool changed = false;

            bool covered = false;
            bool decided = true;
            if (_settings.AutoHide)
            {
                IntPtr fg = Native.GetForegroundWindow();
                if (fg != IntPtr.Zero)
                {
                    Native.GetWindowThreadProcessId(fg, out uint pid);
                    if (pid == (uint)Environment.ProcessId) decided = false;
                    else if (!Native.IsShellWindow(fg) && !Native.IsIconic(fg) && Native.TryGetFrame(fg, out Native.RECT rc))
                    {
                        double zoneHalf = 210 * s;
                        double zoneTop = Top * s;
                        double zoneBottom = (Top + 56) * s;
                        covered = rc.Top < zoneBottom && rc.Bottom > zoneTop && rc.Left < centerX + zoneHalf && rc.Right > centerX - zoneHalf;
                    }
                }
            }

            if (decided) _covered = covered;

            // While a song or video plays, the island shows it as a pill even over apps and full-screen video,
            // instead of shrinking to the thin line. A short pause keeps it for a few seconds.
            if (Media.HasSession && Media.IsPlaying) _lastPlayingAt = DateTime.Now;
            bool mediaShowing = _settings.MediaOverApps && Media.HasSession && (DateTime.Now - _lastPlayingAt).TotalSeconds < 4;
            bool wantLine = covered && !mediaShowing;

            if (decided && wantLine != _lineMode)
            {
                _lineMode = wantLine;
                _peeking = false;
                _peekTicks = 0;
                _unpeekTicks = 0;
                changed = true;
            }

            if (_lineMode)
            {
                bool atTopEdge = cursor.Y <= (int)(Top * s) + 2 && Math.Abs(cursor.X - centerX) < 190 * s;
                if (!_peeking)
                {
                    if (atTopEdge)
                    {
                        if (++_peekTicks >= 2)
                        {
                            _peeking = true;
                            _peekTicks = 0;
                            _unpeekTicks = 0;
                            changed = true;
                        }
                    }
                    else _peekTicks = 0;
                }
                else if (!_expanded && !_keyboardMode && !_dragOver)
                {
                    if (IsCursorNearIsland(30)) _unpeekTicks = 0;
                    else if (++_unpeekTicks >= 6)
                    {
                        _peeking = false;
                        _unpeekTicks = 0;
                        changed = true;
                    }
                }
            }

            if (changed) UpdateVisual();
        }

        private bool IsCursorNearIsland(double marginDip)
        {
            try
            {
                double s = DpiScale();
                Native.GetCursorPos(out Native.POINT cursor);
                Point topLeft = Island.PointToScreen(new Point(0, 0));
                double margin = marginDip * s;
                double right = topLeft.X + Island.ActualWidth * s;
                double bottom = topLeft.Y + Island.ActualHeight * s;
                return cursor.X >= topLeft.X - margin && cursor.X <= right + margin &&
                       cursor.Y >= Math.Min(0, topLeft.Y) - margin && cursor.Y <= bottom + margin;
            }
            catch { return false; }
        }

        private double DpiScale()
        {
            PresentationSource source = PresentationSource.FromVisual(this);
            return source?.CompositionTarget != null ? source.CompositionTarget.TransformToDevice.M11 : 1.0;
        }

        private void ApplyWindowVisibility()
        {
            Visibility = _userHidden || _fullscreenHidden ? Visibility.Hidden : Visibility.Visible;
            UpdateGlassTimer();
        }

        private void PlayChime()
        {
            try
            {
                string path = System.IO.Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Windows), "Media", "Alarm01.wav");
                if (System.IO.File.Exists(path))
                {
                    _chime = new System.Media.SoundPlayer(path);
                    _chime.Play();
                    return;
                }
            }
            catch { }
            try { System.Media.SystemSounds.Exclamation.Play(); } catch { }
        }

        // ================================================================= mouse

        private void Island_MouseEnter(object sender, MouseEventArgs e)
        {
            _leaveTimer.Stop();
            if (!_expanded && _settings.OpenOnHover && _activeReminder == null) _hoverTimer.Start();
        }

        private void Island_MouseLeave(object sender, MouseEventArgs e)
        {
            _hoverTimer.Stop();
            if (_expanded && !_keyboardMode) _leaveTimer.Start();
        }

        private void OnLeaveTimer()
        {
            _leaveTimer.Stop();
            if (_keyboardMode || MusicVolume.IsDragging || VolumeSlider.IsDragging || BrightnessSlider.IsDragging) return;
            if (IsCursorNearIsland(2)) return;
            _dragOver = false;
            SetExpanded(false);
            UpdateClickThrough();
        }

        private void Island_MouseLeftButtonUp(object sender, MouseButtonEventArgs e)
        {
            if (_hud == Hud.TimerDone)
            {
                _hud = Hud.None;
                _hudTimer.Stop();
                _chime?.Stop();
                UpdateVisual();
                return;
            }
            if (_activeReminder != null) return;
            if (!_expanded)
            {
                _hoverTimer.Stop();
                SetExpanded(true);
            }
        }

        private void Island_MouseRightButtonUp(object sender, MouseButtonEventArgs e)
        {
            if (e.Handled) return;
            _leaveTimer.Stop();
            App.Instance.ShowMenu();
            e.Handled = true;
        }

        private void Island_MouseWheel(object sender, MouseWheelEventArgs e)
        {
            if (_expanded || e.Handled) return;
            _volume.SetLevel(_volume.Level + 0.02f * (e.Delta / 120f));
            e.Handled = true;
        }

        // ================================================================= helpers

        private static string Format(TimeSpan t)
        {
            if (t < TimeSpan.Zero) t = TimeSpan.Zero;
            if (t.TotalHours >= 1) return $"{(int)t.TotalHours}:{t.Minutes:00}:{t.Seconds:00}";
            return $"{(int)t.TotalMinutes}:{t.Seconds:00}";
        }

        private static string Ago(DateTime time)
        {
            TimeSpan age = DateTime.Now - time;
            if (age.TotalMinutes < 1) return "now";
            if (age.TotalHours < 1) return (int)age.TotalMinutes + "m";
            if (age.TotalDays < 1) return (int)age.TotalHours + "h";
            return (int)age.TotalDays + "d";
        }

        private static string WhenText(DateTime due)
        {
            if (due.Date == DateTime.Today) return due.ToString("h:mm tt");
            if (due.Date == DateTime.Today.AddDays(1)) return "Tomorrow " + due.ToString("h:mm tt");
            return due.ToString("d MMM, h:mm tt");
        }

        private static Brush Frozen(Color color)
        {
            var brush = new SolidColorBrush(color);
            brush.Freeze();
            return brush;
        }
    }
}
