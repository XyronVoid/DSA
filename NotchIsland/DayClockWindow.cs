using System;
using System.Globalization;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Media.Effects;
using System.Windows.Media.Imaging;
using System.Windows.Threading;
using WF = System.Windows.Forms;

namespace NotchIsland
{
    /// <summary>
    /// The big "THURSDAY" day clock on the desktop, like the video.
    /// Drag it anywhere, scroll on it to resize, right-click for options. Every part is customisable in Settings > Widgets.
    /// </summary>
    public sealed class DayClockWindow : Window
    {
        private sealed class ClockStyle
        {
            public FontFamily DayFont, SmallFont;
            public FontWeight DayWeight, SmallWeight;
            public FontStyle Italic = FontStyles.Normal;
            public double DaySize, DaySpacing, DateSize, DateSpacing, TimeSize, TimeSpacing;
        }

        private static readonly IntPtr HWND_BOTTOM = new IntPtr(1);

        private readonly Settings _settings;
        private readonly StackPanel _stack = new StackPanel { Margin = new Thickness(16) };
        private readonly StackPanel _weekday = new StackPanel { Orientation = Orientation.Horizontal };
        private readonly StackPanel _date = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(0, 10, 0, 0) };
        private readonly StackPanel _time = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(0, 10, 0, 0) };
        private readonly ScaleTransform _scale = new ScaleTransform(1, 1);
        private readonly DispatcherTimer _timer;
        private IntPtr _hwnd;
        private string _lastWeekday, _lastDate, _lastTime;
        private bool _dragging;
        private int _ticks;
        private ClockStyle _style;
        private Brush _brush = Brushes.White;

        public DayClockWindow(Settings settings)
        {
            _settings = settings;
            Title = "Notch Island Day Clock";
            WindowStyle = WindowStyle.None;
            AllowsTransparency = true;
            Background = Brushes.Transparent;
            ShowInTaskbar = false;
            ShowActivated = false;
            Topmost = false;
            ResizeMode = ResizeMode.NoResize;
            SizeToContent = SizeToContent.WidthAndHeight;
            Foreground = Brushes.White;
            TextOptions.SetTextRenderingMode(this, TextRenderingMode.Grayscale);

            _stack.LayoutTransform = _scale;
            _stack.Children.Add(_weekday);
            _stack.Children.Add(_date);
            _stack.Children.Add(_time);

            // An almost invisible background so the whole clock can be grabbed and dragged.
            Content = new Border { Background = new SolidColorBrush(Color.FromArgb(1, 0, 0, 0)), Child = _stack, Cursor = Cursors.SizeAll };

            Rect area = SystemParameters.WorkArea;
            Left = _settings.DayClockLeft ?? area.Left + area.Width * 0.05;
            Top = _settings.DayClockTop ?? area.Top + area.Height * 0.10;

            MouseLeftButtonDown += (s, e) =>
            {
                _dragging = true;
                try { DragMove(); } catch { }
                _dragging = false;
                _settings.DayClockLeft = Left;
                _settings.DayClockTop = Top;
                _settings.Save();
                SendToBack();
            };
            MouseWheel += (s, e) =>
            {
                double scale = Math.Max(0.5, Math.Min(2.5, _settings.DayClockScale + (e.Delta > 0 ? 0.08 : -0.08)));
                _settings.DayClockScale = scale;
                _scale.ScaleX = _scale.ScaleY = scale;
                _settings.Save();
            };
            MouseRightButtonUp += (s, e) =>
            {
                WF.ContextMenuStrip menu = DarkMenuColors.CreateMenu();
                menu.Items.Add(DarkMenuColors.Item("Customize day clock…", () => App.Instance.ShowSettings("Widgets")));
                var styles = new WF.ToolStripMenuItem("Style") { ForeColor = System.Drawing.Color.White };
                foreach (string name in new[] { "Futuristic", "Clean", "Bold", "Elegant", "Mono", "Handwritten" })
                {
                    string captured = name;
                    styles.DropDownItems.Add(DarkMenuColors.Item(name, () =>
                    {
                        _settings.DayClockStyle = captured;
                        _settings.Save();
                        ApplySettings();
                    }, _settings.DayClockStyle == name));
                }
                DarkMenuColors.StyleDropDown(styles);
                menu.Items.Add(styles);
                menu.Items.Add(DarkMenuColors.Item("Reset size", () =>
                {
                    _settings.DayClockScale = 1;
                    _settings.Save();
                    ApplySettings();
                }));
                menu.Items.Add(new WF.ToolStripSeparator());
                menu.Items.Add(DarkMenuColors.Item("Live wallpaper…", () => App.Instance.ShowSettings("Wallpaper")));
                menu.Items.Add(DarkMenuColors.Item("Hide day clock", () => App.Instance.SetDayClock(false)));
                DarkMenuColors.ShowAtCursor(menu);
                e.Handled = true;
            };

            _timer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(1) };
            _timer.Tick += (s, e) => Tick();
            SourceInitialized += (s, e) =>
            {
                _hwnd = new WindowInteropHelper(this).Handle;
                Native.ChangeExStyle(_hwnd, Native.WS_EX_TOOLWINDOW | Native.WS_EX_NOACTIVATE, 0);
                SendToBack();
            };
            Loaded += (s, e) =>
            {
                ApplySettings();
                _timer.Start();
            };
            Closed += (s, e) => _timer.Stop();
        }

        /// <summary>Re-reads every day-clock setting (style, colour, size, what to show) and redraws.</summary>
        public void ApplySettings()
        {
            _style = StyleFor(_settings.DayClockStyle);
            Color color = ColorWheel.Parse(_settings.DayClockColor, Colors.White);
            _brush = new SolidColorBrush(color);
            _brush.Freeze();

            double scale = Math.Max(0.5, Math.Min(2.5, _settings.DayClockScale));
            _scale.ScaleX = _scale.ScaleY = scale;
            _stack.Opacity = Math.Max(0.2, Math.Min(1, _settings.DayClockOpacity));

            // dark text gets a light glow instead of a dark shadow
            bool darkText = color.R * 0.299 + color.G * 0.587 + color.B * 0.114 < 90;
            _stack.Effect = _settings.DayClockShadow
                ? new DropShadowEffect { BlurRadius = 14, ShadowDepth = 0, Opacity = darkText ? 0.5 : 0.45, Color = darkText ? Colors.White : Colors.Black }
                : null;

            HorizontalAlignment align = _settings.DayClockAlign switch
            {
                "Left" => HorizontalAlignment.Left,
                "Right" => HorizontalAlignment.Right,
                _ => HorizontalAlignment.Center
            };
            _weekday.HorizontalAlignment = _date.HorizontalAlignment = _time.HorizontalAlignment = align;
            _date.Visibility = _settings.DayClockShowDate ? Visibility.Visible : Visibility.Collapsed;
            _time.Visibility = _settings.DayClockShowTime ? Visibility.Visible : Visibility.Collapsed;

            _lastWeekday = _lastDate = _lastTime = null;
            Tick();
        }

        private BitmapSource _softPicture;

        /// <summary>A small blurred picture of the clock, for the glass in front of it. Made again only when the text changes.</summary>
        public BitmapSource SoftPicture
        {
            get
            {
                if (_softPicture != null || !IsLoaded || ActualWidth < 4 || ActualHeight < 4) return _softPicture;
                try
                {
                    int w = Math.Max(1, (int)(ActualWidth / 2)), h = Math.Max(1, (int)(ActualHeight / 2));
                    var render = new RenderTargetBitmap(w, h, 48, 48, PixelFormats.Pbgra32);
                    render.Render((Visual)Content);
                    var pixels = new byte[w * h * 4];
                    render.CopyPixels(pixels, w * 4, 0);
                    BoxBlur.Apply(pixels, w, h, 1, 2);
                    _softPicture = BitmapSource.Create(w, h, 96, 96, PixelFormats.Pbgra32, null, pixels, w * 4);
                    _softPicture.Freeze();
                }
                catch (Exception ex) { Log.Write(ex); }
                return _softPicture;
            }
        }

        public void ResetPosition()
        {
            Rect area = SystemParameters.WorkArea;
            Left = area.Left + area.Width * 0.05;
            Top = area.Top + area.Height * 0.10;
        }

        private static ClockStyle StyleFor(string name)
        {
            switch (name)
            {
                case "Clean":
                    return new ClockStyle
                    {
                        DayFont = new FontFamily("Segoe UI Variable Display, Segoe UI"), DayWeight = FontWeights.Light, DaySize = 68, DaySpacing = 8,
                        SmallFont = new FontFamily("Segoe UI Variable Display, Segoe UI"), SmallWeight = FontWeights.SemiBold, DateSize = 15, DateSpacing = 2, TimeSize = 13, TimeSpacing = 1.5
                    };
                case "Bold":
                    return new ClockStyle
                    {
                        DayFont = new FontFamily("Segoe UI Black, Arial Black, Segoe UI"), DayWeight = FontWeights.Black, DaySize = 62, DaySpacing = 4,
                        SmallFont = new FontFamily("Segoe UI"), SmallWeight = FontWeights.Bold, DateSize = 15, DateSpacing = 2.4, TimeSize = 13.5, TimeSpacing = 1.6
                    };
                case "Elegant":
                    return new ClockStyle
                    {
                        DayFont = new FontFamily("Georgia, Times New Roman"), DayWeight = FontWeights.Normal, Italic = FontStyles.Italic, DaySize = 64, DaySpacing = 6,
                        SmallFont = new FontFamily("Georgia, Times New Roman"), SmallWeight = FontWeights.Normal, DateSize = 16, DateSpacing = 1.6, TimeSize = 14, TimeSpacing = 1.2
                    };
                case "Mono":
                    return new ClockStyle
                    {
                        DayFont = new FontFamily("Cascadia Mono, Consolas"), DayWeight = FontWeights.Normal, DaySize = 56, DaySpacing = 12,
                        SmallFont = new FontFamily("Cascadia Mono, Consolas"), SmallWeight = FontWeights.Normal, DateSize = 14, DateSpacing = 2, TimeSize = 13, TimeSpacing = 1.5
                    };
                case "Handwritten":
                    return new ClockStyle
                    {
                        DayFont = new FontFamily("Ink Free, Segoe Print, Segoe UI"), DayWeight = FontWeights.Normal, DaySize = 70, DaySpacing = 3,
                        SmallFont = new FontFamily("Ink Free, Segoe Print, Segoe UI"), SmallWeight = FontWeights.Normal, DateSize = 18, DateSpacing = 1, TimeSize = 16, TimeSpacing = 1
                    };
                default: // Futuristic, like the video
                    return new ClockStyle
                    {
                        DayFont = new FontFamily("Bahnschrift Light, Bahnschrift, Segoe UI Light"), DayWeight = FontWeights.Light, DaySize = 64, DaySpacing = 20,
                        SmallFont = new FontFamily("Bahnschrift SemiBold, Bahnschrift, Segoe UI Semibold"), SmallWeight = FontWeights.SemiBold, DateSize = 14, DateSpacing = 2.6, TimeSize = 12.5, TimeSpacing = 1.6
                    };
            }
        }

        private void Tick()
        {
            if (_style == null) return;
            DateTime now = DateTime.Now;
            CultureInfo en = CultureInfo.InvariantCulture;
            bool upper = _settings.DayClockUppercase;
            string weekday = now.ToString("dddd", en);
            string date = now.ToString("dd MMMM, yyyy.", en);
            string time = "- " + now.ToString(_settings.DayClock24h ? "HH:mm" : "h:mm tt", en) + " -";
            if (upper)
            {
                weekday = weekday.ToUpperInvariant();
                date = date.ToUpperInvariant();
            }

            double spacing = Math.Max(0, _settings.DayClockSpacing);
            if (weekday != _lastWeekday) { _lastWeekday = weekday; Spell(_weekday, weekday, _style.DayFont, _style.DaySize, _style.DayWeight, _style.DaySpacing * spacing); }
            if (date != _lastDate) { _lastDate = date; Spell(_date, date, _style.SmallFont, _style.DateSize, _style.SmallWeight, _style.DateSpacing * spacing); }
            if (time != _lastTime) { _lastTime = time; Spell(_time, time, _style.SmallFont, _style.TimeSize, _style.SmallWeight, _style.TimeSpacing * spacing); }

            if (++_ticks % 3 == 0 && !_dragging) SendToBack();
        }

        /// <summary>Letter-spaced text (WPF has no tracking setting, so each letter gets its own spacing).</summary>
        private void Spell(StackPanel panel, string text, FontFamily font, double size, FontWeight weight, double spacing)
        {
            panel.Children.Clear();
            _softPicture = null;
            for (int i = 0; i < text.Length; i++)
            {
                panel.Children.Add(new TextBlock
                {
                    Text = text[i].ToString(),
                    FontFamily = font,
                    FontSize = size,
                    FontWeight = weight,
                    FontStyle = _style.Italic,
                    Foreground = _brush,
                    Margin = new Thickness(0, 0, i == text.Length - 1 ? 0 : spacing, 0)
                });
            }
        }

        /// <summary>Keeps the clock behind every window, on the wallpaper.</summary>
        private void SendToBack()
        {
            if (_hwnd == IntPtr.Zero) return;
            Native.SetWindowPos(_hwnd, HWND_BOTTOM, 0, 0, 0, 0, Native.SWP_NOMOVE | Native.SWP_NOSIZE | Native.SWP_NOACTIVATE | Native.SWP_NOOWNERZORDER);
        }
    }
}
