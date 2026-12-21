using System;
using System.Globalization;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Media.Effects;
using System.Windows.Threading;
using WF = System.Windows.Forms;

namespace NotchIsland
{
    /// <summary>
    /// The big "THURSDAY" day clock that sits on the desktop, like the video.
    /// Drag it anywhere, scroll on it to resize, right-click to hide it.
    /// </summary>
    public sealed class DayClockWindow : Window
    {
        private static readonly IntPtr HWND_BOTTOM = new IntPtr(1);

        private readonly Settings _settings;
        private readonly StackPanel _weekday = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Center };
        private readonly StackPanel _date = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Center, Margin = new Thickness(0, 10, 0, 0) };
        private readonly StackPanel _time = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Center, Margin = new Thickness(0, 10, 0, 0) };
        private readonly ScaleTransform _scale;
        private readonly DispatcherTimer _timer;
        private readonly FontFamily _display = new FontFamily("Bahnschrift Light, Segoe UI Light, Segoe UI");
        private readonly FontFamily _small = new FontFamily("Bahnschrift SemiBold, Segoe UI Semibold, Segoe UI");
        private IntPtr _hwnd;
        private string _lastWeekday, _lastDate, _lastTime;
        private bool _dragging;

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

            _scale = new ScaleTransform(_settings.DayClockScale, _settings.DayClockScale);
            var stack = new StackPanel { Margin = new Thickness(16), LayoutTransform = _scale };
            stack.Children.Add(_weekday);
            stack.Children.Add(_date);
            stack.Children.Add(_time);
            stack.Effect = new DropShadowEffect { BlurRadius = 14, ShadowDepth = 0, Opacity = 0.45, Color = Colors.Black };

            // An almost invisible background so the whole clock can be grabbed and dragged.
            Content = new Border { Background = new SolidColorBrush(Color.FromArgb(1, 0, 0, 0)), Child = stack, Cursor = Cursors.SizeAll };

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
                double scale = Math.Max(0.5, Math.Min(2.6, _scale.ScaleX + (e.Delta > 0 ? 0.08 : -0.08)));
                _scale.ScaleX = scale;
                _scale.ScaleY = scale;
                _settings.DayClockScale = scale;
                _settings.Save();
            };
            MouseRightButtonUp += (s, e) =>
            {
                WF.ContextMenuStrip menu = DarkMenuColors.CreateMenu();
                menu.Items.Add(DarkMenuColors.Item("Reset size", () =>
                {
                    _scale.ScaleX = _scale.ScaleY = 1;
                    _settings.DayClockScale = 1;
                    _settings.Save();
                }));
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
                Tick();
                _timer.Start();
            };
            Closed += (s, e) => _timer.Stop();
        }

        private int _ticks;

        private void Tick()
        {
            DateTime now = DateTime.Now;
            string weekday = now.ToString("dddd", CultureInfo.InvariantCulture).ToUpperInvariant();
            string date = now.ToString("dd MMMM, yyyy.", CultureInfo.InvariantCulture).ToUpperInvariant();
            string time = "- " + now.ToString("h:mm tt", CultureInfo.InvariantCulture) + " -";

            if (weekday != _lastWeekday) { _lastWeekday = weekday; Spell(_weekday, weekday, _display, 64, FontWeights.Light, 20); }
            if (date != _lastDate) { _lastDate = date; Spell(_date, date, _small, 14, FontWeights.SemiBold, 2.6); }
            if (time != _lastTime) { _lastTime = time; Spell(_time, time, _small, 12.5, FontWeights.SemiBold, 1.6); }

            if (++_ticks % 3 == 0 && !_dragging) SendToBack();
        }

        /// <summary>Letter-spaced text (WPF has no tracking setting, so each letter gets its own spacing).</summary>
        private static void Spell(StackPanel panel, string text, FontFamily font, double size, FontWeight weight, double spacing)
        {
            panel.Children.Clear();
            for (int i = 0; i < text.Length; i++)
            {
                panel.Children.Add(new TextBlock
                {
                    Text = text[i].ToString(),
                    FontFamily = font,
                    FontSize = size,
                    FontWeight = weight,
                    Foreground = Brushes.White,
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
