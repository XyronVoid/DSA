using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Windows.Shapes;
using System.Windows.Threading;
using Microsoft.Win32;
using NotchIsland.Services;

namespace NotchIsland
{
    public partial class MainWindow : Window
    {
        private enum Hud { None, Volume, Charging, TimerDone }

        private static readonly Color DefaultAccent = Color.FromRgb(235, 235, 245);
        private static readonly Brush PlaceholderBrush = MakeFrozen(Color.FromRgb(0x2C, 0x2C, 0x2E));
        private static readonly Brush GreenBrush = MakeFrozen(Color.FromRgb(0x30, 0xD1, 0x58));
        private static readonly Brush RedBrush = MakeFrozen(Color.FromRgb(0xFF, 0x45, 0x3A));

        private const double CompactBarMax = 14;
        private const double ExpandedBarMax = 20;

        private readonly Settings _settings;
        private readonly MediaService _media;
        private readonly VolumeService _volume;
        private readonly PowerService _power;

        // Island shape, driven by springs every frame.
        private readonly Spring _width = new Spring(126);
        private readonly Spring _height = new Spring(32);
        private readonly Spring _radius = new Spring(16);
        private readonly Stopwatch _clock = Stopwatch.StartNew();
        private double _lastFrame;
        private bool _rendering;

        private bool _expanded;
        private Hud _hud = Hud.None;
        private DateTime? _timerEnd;
        private FrameworkElement _currentLayer;
        private bool _userHidden;
        private bool _fullscreenHidden;
        private bool _lastPlugged;
        private bool _powerSeen;
        private int _houseTicks;
        private readonly DateTime _startedAt = DateTime.Now;
        private IntPtr _hwnd;

        private readonly DispatcherTimer _hoverTimer;
        private readonly DispatcherTimer _leaveTimer;
        private readonly DispatcherTimer _hudTimer;
        private readonly DispatcherTimer _uiTick;
        private readonly DispatcherTimer _housekeeping;
        private readonly DispatcherTimer _barTimer;

        private readonly List<Rectangle> _compactBars = new List<Rectangle>();
        private readonly List<Rectangle> _expandedBars = new List<Rectangle>();
        private readonly SolidColorBrush _accent = new SolidColorBrush(DefaultAccent);
        private Color _lastAccent = DefaultAccent;
        private readonly Random _random = new Random();
        private System.Media.SoundPlayer _chime;

        public MainWindow(Settings settings)
        {
            _settings = settings;
            InitializeComponent();

            _media = new MediaService(Dispatcher);
            _volume = new VolumeService(Dispatcher);
            _power = new PowerService(Dispatcher);

            _hoverTimer = MakeTimer(130, () => { _hoverTimer.Stop(); SetExpanded(true); });
            _leaveTimer = MakeTimer(300, () => { _leaveTimer.Stop(); SetExpanded(false); });
            _hudTimer = MakeTimer(1600, () => { _hudTimer.Stop(); _hud = Hud.None; UpdateVisual(); });
            _uiTick = MakeTimer(250, OnUiTick);
            _housekeeping = MakeTimer(1000, OnHousekeeping);
            _barTimer = MakeTimer(160, AnimateBars);

            BuildBars(CompactBars, _compactBars, 3, CompactBarMax, 2.4);
            BuildBars(ExpandedBars, _expandedBars, 3.6, ExpandedBarMax, 2.8);

            SourceInitialized += OnSourceInitialized;
            Loaded += OnLoaded;
            SystemEvents.DisplaySettingsChanged += (s, e) => Dispatcher.BeginInvoke(new Action(PositionWindow));
        }

        // ================================================================= public (used by the tray menu)

        public bool NotchStyle => _settings.NotchStyle;

        public bool UserHidden
        {
            get => _userHidden;
            set { _userHidden = value; ApplyWindowVisibility(); }
        }

        public void SetNotchStyle(bool notch)
        {
            _settings.NotchStyle = notch;
            _settings.Save();
            EarLeft.Visibility = notch ? Visibility.Visible : Visibility.Collapsed;
            EarRight.Visibility = notch ? Visibility.Visible : Visibility.Collapsed;
            UpdateVisual();
            ApplyFrame();
        }

        // ================================================================= startup

        private void OnSourceInitialized(object sender, EventArgs e)
        {
            _hwnd = new WindowInteropHelper(this).Handle;
            // Tool window = not in Alt+Tab. No-activate = clicking the island never steals focus from your app.
            int ex = Native.GetWindowLong(_hwnd, Native.GWL_EXSTYLE);
            Native.SetWindowLong(_hwnd, Native.GWL_EXSTYLE, ex | Native.WS_EX_TOOLWINDOW | Native.WS_EX_NOACTIVATE);
            PositionWindow();
        }

        private void OnLoaded(object sender, RoutedEventArgs e)
        {
            bool notch = _settings.NotchStyle;
            EarLeft.Visibility = notch ? Visibility.Visible : Visibility.Collapsed;
            EarRight.Visibility = notch ? Visibility.Visible : Visibility.Collapsed;

            _media.Changed += OnMediaChanged;
            _volume.Changed += OnVolumeChanged;
            _power.Changed += OnPowerChanged;

            _volume.Start();
            _power.Start();
            _ = _media.StartAsync();
            _housekeeping.Start();

            // Start already at the idle size, no animation on launch.
            GetTarget(out _, out double w, out double h, out double r);
            _width.Value = _width.Target = w;
            _height.Value = _height.Target = h;
            _radius.Value = _radius.Target = r;
            ApplyFrame();
            UpdateVisual();
        }

        private void PositionWindow()
        {
            Left = (SystemParameters.PrimaryScreenWidth - Width) / 2;
            Top = 0;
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

        // ================================================================= what the island should show

        private void GetTarget(out FrameworkElement layer, out double w, out double h, out double r)
        {
            bool notch = _settings.NotchStyle;
            double extra = notch ? 40 : 0; // the notch is wider, so its live activities are too

            if (_expanded)
            {
                if (_media.HasSession) { layer = ExpandedMedia; w = 400; h = 176; r = 40; }
                else { layer = ExpandedHome; w = 380; h = 144; r = 38; }
            }
            else if (_hud == Hud.TimerDone) { layer = TimerDoneLayer; w = 290 + extra; h = 36; r = 18; }
            else if (_hud == Hud.Volume) { layer = VolumeHud; w = 256 + extra; h = 32; r = 16; }
            else if (_hud == Hud.Charging) { layer = ChargingHud; w = 270 + extra; h = 32; r = 16; }
            else if (_timerEnd.HasValue) { layer = CompactTimer; w = 220 + extra; h = 32; r = 16; }
            else if (_media.HasSession) { layer = CompactMedia; w = 226 + extra; h = 32; r = 16; }
            else { layer = null; w = notch ? 190 : 126; h = 32; r = notch ? 12 : 16; }
        }

        private void UpdateVisual()
        {
            GetTarget(out FrameworkElement layer, out double w, out double h, out double r);
            if (layer != _currentLayer) SwitchLayer(layer);
            AnimateTo(w, h, r);
            RefreshContent();
            UpdateTimers();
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
            var fade = new DoubleAnimation(0, 1, TimeSpan.FromMilliseconds(240))
            {
                BeginTime = TimeSpan.FromMilliseconds(70),
                EasingFunction = new CubicEase { EasingMode = EasingMode.EaseOut }
            };
            next.BeginAnimation(OpacityProperty, fade);
        }

        private void SetExpanded(bool expanded)
        {
            if (_expanded == expanded) return;
            _expanded = expanded;
            UpdateVisual();
        }

        private void ShowHud(Hud kind, int milliseconds)
        {
            if (_hud == Hud.TimerDone && kind != Hud.TimerDone) return; // keep "Timer Done" until it is seen
            _hud = kind;
            _hudTimer.Stop();
            _hudTimer.Interval = TimeSpan.FromMilliseconds(milliseconds);
            _hudTimer.Start();
            UpdateVisual();
        }

        // ================================================================= spring animation

        private void AnimateTo(double w, double h, double r)
        {
            _width.Target = w;
            _height.Target = h;
            _radius.Target = r;
            if (_rendering) return;
            if (_width.IsResting && _height.IsResting && _radius.IsResting) return;
            _rendering = true;
            _lastFrame = _clock.Elapsed.TotalSeconds;
            CompositionTarget.Rendering += OnRendering;
        }

        private void OnRendering(object sender, EventArgs e)
        {
            double now = _clock.Elapsed.TotalSeconds;
            double dt = Math.Min(now - _lastFrame, 1.0 / 30);
            if (dt <= 0.0005) return;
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
                moving = a || b || c;
            }

            ApplyFrame();

            if (!moving)
            {
                CompositionTarget.Rendering -= OnRendering;
                _rendering = false;
            }
        }

        private void ApplyFrame()
        {
            bool notch = _settings.NotchStyle;
            double w = Math.Max(10, _width.Value);
            double h = Math.Max(10, _height.Value);
            double r = Math.Max(0, Math.Min(_radius.Value, h / 2));

            // Notch style: push the top corners above the screen edge so only the bottom is rounded.
            double fullHeight = notch ? h + r : h;
            Island.Width = w;
            Island.Height = fullHeight;
            Island.Margin = new Thickness(0, notch ? -r : 8, 0, 0);
            Island.CornerRadius = new CornerRadius(r);
            Island.Clip = new RectangleGeometry(new Rect(0, 0, w, fullHeight), r, r);
            Layers.Margin = new Thickness(0, notch ? r : 0, 0, 0);
        }

        // ================================================================= content

        private void RefreshContent()
        {
            bool timer = _timerEnd.HasValue;

            if (_media.HasSession)
            {
                TitleText.Text = _media.Title;
                ArtistText.Text = _media.Artist;
                SetArt(CompactArt, _media.Art);
                SetArt(ExpandedArt, _media.Art);
                PlayIcon.Visibility = _media.IsPlaying ? Visibility.Collapsed : Visibility.Visible;
                PauseIcon.Visibility = _media.IsPlaying ? Visibility.Visible : Visibility.Collapsed;
            }

            ExpandedBars.Visibility = timer ? Visibility.Collapsed : Visibility.Visible;
            ExpandedTimerChip.Visibility = timer ? Visibility.Visible : Visibility.Collapsed;
            TimerPresets.Visibility = timer ? Visibility.Collapsed : Visibility.Visible;
            TimerRunningPanel.Visibility = timer ? Visibility.Visible : Visibility.Collapsed;

            UpdateTimerTexts();
            UpdateProgress();
            UpdateClock();
            UpdateBattery();
        }

        private static void SetArt(Border target, ImageSource image)
        {
            if (ReferenceEquals(target.Tag, image) && target.Background != null) return;
            target.Tag = image;
            target.Background = image != null
                ? new ImageBrush(image) { Stretch = Stretch.UniformToFill }
                : PlaceholderBrush;
        }

        private void UpdateProgress()
        {
            TimeSpan duration = _media.Duration;
            if (!_media.HasSession || duration <= TimeSpan.FromSeconds(1))
            {
                ProgressRow.Visibility = Visibility.Hidden;
                return;
            }

            ProgressRow.Visibility = Visibility.Visible;
            TimeSpan position = _media.CurrentPosition;
            double fraction = Math.Max(0, Math.Min(1, position.TotalSeconds / duration.TotalSeconds));
            ProgressFill.Width = ProgressTrack.ActualWidth * fraction;
            ElapsedText.Text = Format(position);
            RemainingText.Text = "-" + Format(duration - position);
        }

        private void UpdateTimerTexts()
        {
            if (!_timerEnd.HasValue) return;
            TimeSpan left = _timerEnd.Value - DateTime.Now;
            if (left < TimeSpan.Zero) left = TimeSpan.Zero;
            string text = Format(TimeSpan.FromSeconds(Math.Ceiling(left.TotalSeconds)));
            CompactTimerText.Text = text;
            HomeTimerText.Text = text;
            ExpandedTimerChip.Text = text;
        }

        private void UpdateClock()
        {
            DateTime now = DateTime.Now;
            ClockText.Text = now.ToString("h:mm");
            DateText.Text = now.ToString("dddd, d MMMM");
        }

        private void UpdateBattery()
        {
            BatteryPanel.Visibility = _power.HasBattery ? Visibility.Visible : Visibility.Collapsed;
            const double inner = 25 - 2 * 1.2 - 2 * 1.6;
            double fraction = Math.Max(0.06, _power.Percent / 100.0);
            BatteryText.Text = _power.Percent + "%";
            HomeBatteryFill.Width = inner * fraction;
            HomeBatteryFill.Background = _power.PluggedIn ? GreenBrush : (_power.Percent <= 20 ? RedBrush : Brushes.White);
            ChargingPercent.Text = _power.Percent + "%";
            ChargingFill.Width = inner * fraction;
        }

        private static string Format(TimeSpan t)
        {
            if (t < TimeSpan.Zero) t = TimeSpan.Zero;
            if (t.TotalHours >= 1) return $"{(int)t.TotalHours}:{t.Minutes:00}:{t.Seconds:00}";
            return $"{(int)t.TotalMinutes}:{t.Seconds:00}";
        }

        // ================================================================= music bars (they take the cover's colour)

        private void BuildBars(Panel host, List<Rectangle> list, double barWidth, double maxHeight, double gap)
        {
            for (int i = 0; i < 4; i++)
            {
                var bar = new Rectangle
                {
                    Width = barWidth,
                    Height = maxHeight * 0.28,
                    RadiusX = barWidth / 2,
                    RadiusY = barWidth / 2,
                    Fill = _accent,
                    Margin = new Thickness(i == 0 ? 0 : gap, 0, 0, 0),
                    VerticalAlignment = VerticalAlignment.Center,
                    Tag = maxHeight
                };
                host.Children.Add(bar);
                list.Add(bar);
            }
        }

        private void AnimateBars()
        {
            if (_currentLayer == CompactMedia) AnimateBarSet(_compactBars);
            else if (_currentLayer == ExpandedMedia) AnimateBarSet(_expandedBars);
        }

        private void AnimateBarSet(List<Rectangle> bars)
        {
            foreach (Rectangle bar in bars)
            {
                double max = (double)bar.Tag;
                double target = max * (0.22 + _random.NextDouble() * 0.78);
                bar.BeginAnimation(HeightProperty, new DoubleAnimation(target, TimeSpan.FromMilliseconds(160))
                {
                    EasingFunction = new SineEase { EasingMode = EasingMode.EaseInOut }
                });
            }
        }

        private void RestBars()
        {
            foreach (Rectangle bar in _compactBars)
                bar.BeginAnimation(HeightProperty, new DoubleAnimation(CompactBarMax * 0.28, TimeSpan.FromMilliseconds(300)));
            foreach (Rectangle bar in _expandedBars)
                bar.BeginAnimation(HeightProperty, new DoubleAnimation(ExpandedBarMax * 0.28, TimeSpan.FromMilliseconds(300)));
        }

        private void UpdateTimers()
        {
            bool needTick = _expanded || _timerEnd.HasValue;
            if (needTick && !_uiTick.IsEnabled) _uiTick.Start();
            else if (!needTick && _uiTick.IsEnabled) _uiTick.Stop();

            bool needBars = _media.HasSession && _media.IsPlaying &&
                            (_currentLayer == CompactMedia || _currentLayer == ExpandedMedia);
            if (needBars && !_barTimer.IsEnabled) _barTimer.Start();
            else if (!needBars && _barTimer.IsEnabled)
            {
                _barTimer.Stop();
                RestBars();
            }
        }

        // ================================================================= events from services

        private void OnMediaChanged()
        {
            Color accent = _media.Art != null ? _media.Accent : DefaultAccent;
            if (accent != _lastAccent)
            {
                _lastAccent = accent;
                _accent.BeginAnimation(SolidColorBrush.ColorProperty, new ColorAnimation(accent, TimeSpan.FromMilliseconds(450)));
            }
            UpdateVisual();
        }

        private void OnVolumeChanged(float level, bool muted)
        {
            const double track = 104;
            double width = muted ? 0 : track * level;
            VolumeFill.BeginAnimation(WidthProperty, new DoubleAnimation(width, TimeSpan.FromMilliseconds(120)));
            VolumeWaves.Visibility = muted || level <= 0.001 ? Visibility.Hidden : Visibility.Visible;

            if ((DateTime.Now - _startedAt).TotalSeconds < 2) return; // no HUD on launch
            if (!_expanded) ShowHud(Hud.Volume, 1500);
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
                PlayChime();
                ShowHud(Hud.TimerDone, 10000);
                return;
            }
            UpdateTimerTexts();
            UpdateProgress();
            UpdateClock();
        }

        private void OnHousekeeping()
        {
            // Hide while a full-screen video, game or presentation is in front.
            bool fullscreen = false;
            try
            {
                if (Native.SHQueryUserNotificationState(out int state) == 0)
                    fullscreen = state == Native.QUNS_BUSY || state == Native.QUNS_RUNNING_D3D_FULL_SCREEN || state == Native.QUNS_PRESENTATION_MODE;
            }
            catch { }
            if (fullscreen != _fullscreenHidden)
            {
                _fullscreenHidden = fullscreen;
                ApplyWindowVisibility();
            }

            // Stay above other always-on-top windows.
            if (_hwnd != IntPtr.Zero && IsVisible)
            {
                Native.SetWindowPos(_hwnd, Native.HWND_TOPMOST, 0, 0, 0, 0,
                    Native.SWP_NOMOVE | Native.SWP_NOSIZE | Native.SWP_NOACTIVATE | Native.SWP_NOOWNERZORDER);
            }

            _power.Poll();
            if (++_houseTicks % 5 == 0) _volume.CheckDefaultDevice();
        }

        private void ApplyWindowVisibility()
        {
            Visibility = _userHidden || _fullscreenHidden ? Visibility.Hidden : Visibility.Visible;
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
            if (!_expanded) _hoverTimer.Start();
        }

        private void Island_MouseLeave(object sender, MouseEventArgs e)
        {
            _hoverTimer.Stop();
            if (_expanded) _leaveTimer.Start();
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
            if (!_expanded)
            {
                _hoverTimer.Stop();
                SetExpanded(true);
            }
        }

        private void Island_MouseWheel(object sender, MouseWheelEventArgs e)
        {
            _volume.SetLevel(_volume.Level + 0.02f * (e.Delta / 120f));
            e.Handled = true;
        }

        private void Seek_MouseLeftButtonUp(object sender, MouseButtonEventArgs e)
        {
            double width = Math.Max(1, ProgressTrack.ActualWidth);
            double fraction = Math.Max(0, Math.Min(1, e.GetPosition(ProgressTrack).X / width));
            _media.Seek(fraction);
            e.Handled = true;
        }

        private void PlayPause_Click(object sender, RoutedEventArgs e) => _media.TogglePlayPause();

        private void Next_Click(object sender, RoutedEventArgs e) => _media.Next();

        private void Previous_Click(object sender, RoutedEventArgs e) => _media.Previous();

        private void Preset_Click(object sender, RoutedEventArgs e)
        {
            if (sender is Button button && int.TryParse(button.Tag as string, out int minutes))
            {
                _timerEnd = DateTime.Now.AddMinutes(minutes);
                UpdateVisual();
            }
        }

        private void CancelTimer_Click(object sender, RoutedEventArgs e)
        {
            _timerEnd = null;
            UpdateVisual();
        }

        private static Brush MakeFrozen(Color color)
        {
            var brush = new SolidColorBrush(color);
            brush.Freeze();
            return brush;
        }
    }
}
