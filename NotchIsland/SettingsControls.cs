using System;
using System.Collections.Generic;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Windows.Media.Imaging;
using System.Windows.Shapes;

namespace NotchIsland
{
    /// <summary>iOS-style on/off switch: white track when on, dark when off.</summary>
    public sealed class ToggleSwitch : Border
    {
        private readonly Ellipse _knob;
        private readonly TranslateTransform _move = new TranslateTransform();
        private bool _on;

        public event Action<bool> Toggled;

        public ToggleSwitch(bool on)
        {
            Width = 40;
            Height = 22;
            CornerRadius = new CornerRadius(11);
            Cursor = Cursors.Hand;
            VerticalAlignment = VerticalAlignment.Center;
            _knob = new Ellipse { Width = 16, Height = 16, HorizontalAlignment = HorizontalAlignment.Left, Margin = new Thickness(3, 0, 0, 0), RenderTransform = _move };
            Child = _knob;
            _on = on;
            Apply(false);
            MouseLeftButtonUp += (s, e) =>
            {
                IsOn = !_on;
                Toggled?.Invoke(_on);
                e.Handled = true;
            };
        }

        public bool IsOn
        {
            get => _on;
            set
            {
                if (_on == value) return;
                _on = value;
                Apply(true);
            }
        }

        private void Apply(bool animate)
        {
            Background = new SolidColorBrush(_on ? Color.FromRgb(0xF2, 0xF2, 0xF5) : Color.FromArgb(0x40, 0xFF, 0xFF, 0xFF));
            _knob.Fill = new SolidColorBrush(_on ? Color.FromRgb(0x10, 0x10, 0x12) : Color.FromRgb(0xA0, 0xA0, 0xA6));
            double x = _on ? 18 : 0;
            if (animate)
                _move.BeginAnimation(TranslateTransform.XProperty, new DoubleAnimation(x, TimeSpan.FromMilliseconds(160)) { EasingFunction = new CubicEase { EasingMode = EasingMode.EaseOut } });
            else
            {
                _move.BeginAnimation(TranslateTransform.XProperty, null);
                _move.X = x;
            }
        }
    }

    /// <summary>A row of pill choices; the picked one is white with dark text.</summary>
    public sealed class ChipGroup : Border
    {
        private readonly List<Border> _chips = new List<Border>();
        private readonly List<string> _values = new List<string>();
        private string _selected;

        public event Action<string> Changed;

        public ChipGroup(IEnumerable<string> options, string selected)
        {
            BorderBrush = new SolidColorBrush(Color.FromArgb(0x26, 0xFF, 0xFF, 0xFF));
            BorderThickness = new Thickness(1);
            CornerRadius = new CornerRadius(12);
            Padding = new Thickness(4);
            HorizontalAlignment = HorizontalAlignment.Left;
            var panel = new WrapPanel();
            foreach (string option in options)
            {
                string value = option;
                var chip = new Border
                {
                    CornerRadius = new CornerRadius(9),
                    Padding = new Thickness(12, 5, 12, 6),
                    Margin = new Thickness(1),
                    Cursor = Cursors.Hand,
                    Child = new TextBlock { Text = option, FontSize = 12.5, FontWeight = FontWeights.SemiBold }
                };
                chip.MouseEnter += (s, e) => { if (_selected != value) chip.Background = new SolidColorBrush(Color.FromArgb(0x1A, 0xFF, 0xFF, 0xFF)); };
                chip.MouseLeave += (s, e) => { if (_selected != value) chip.Background = Brushes.Transparent; };
                chip.MouseLeftButtonUp += (s, e) =>
                {
                    Select(value);
                    Changed?.Invoke(value);
                    e.Handled = true;
                };
                _chips.Add(chip);
                _values.Add(value);
                panel.Children.Add(chip);
            }
            Child = panel;
            Select(selected);
        }

        public void Select(string value)
        {
            _selected = value;
            for (int i = 0; i < _chips.Count; i++)
            {
                bool on = string.Equals(_values[i], value, StringComparison.OrdinalIgnoreCase);
                _chips[i].Background = on ? new SolidColorBrush(Color.FromRgb(0xF2, 0xF2, 0xF5)) : (Brush)Brushes.Transparent;
                ((TextBlock)_chips[i].Child).Foreground = on ? new SolidColorBrush(Color.FromRgb(0x10, 0x10, 0x12)) : (Brush)Brushes.White;
            }
        }
    }

    /// <summary>Thin slider with a white knob and its value written beside it.</summary>
    public sealed class ValueSlider : Grid
    {
        private readonly double _min, _max;
        private readonly Func<double, string> _format;
        private readonly Border _fill;
        private readonly Ellipse _knob;
        private readonly TextBlock _label;
        private readonly Grid _track;
        private double _value;
        private bool _dragging;

        public event Action<double> ValueChanged;

        public ValueSlider(double min, double max, double value, Func<double, string> format)
        {
            _min = min;
            _max = max;
            _format = format;
            Width = 230;
            Height = 24;
            VerticalAlignment = VerticalAlignment.Center;
            ColumnDefinitions.Add(new ColumnDefinition());
            ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(52) });

            _track = new Grid { Background = Brushes.Transparent, Cursor = Cursors.Hand, Margin = new Thickness(7, 0, 7, 0) };
            _track.Children.Add(new Border { Height = 4, CornerRadius = new CornerRadius(2), Background = new SolidColorBrush(Color.FromArgb(0x38, 0xFF, 0xFF, 0xFF)), VerticalAlignment = VerticalAlignment.Center });
            _fill = new Border { Height = 4, CornerRadius = new CornerRadius(2), Background = Brushes.White, HorizontalAlignment = HorizontalAlignment.Left, VerticalAlignment = VerticalAlignment.Center };
            _track.Children.Add(_fill);
            _knob = new Ellipse { Width = 14, Height = 14, Fill = Brushes.White, HorizontalAlignment = HorizontalAlignment.Left, VerticalAlignment = VerticalAlignment.Center };
            _track.Children.Add(_knob);
            Children.Add(_track);

            _label = new TextBlock { FontSize = 12, Foreground = new SolidColorBrush(Color.FromRgb(0xC8, 0xC8, 0xCE)), HorizontalAlignment = HorizontalAlignment.Right, VerticalAlignment = VerticalAlignment.Center };
            SetColumn(_label, 1);
            Children.Add(_label);

            _value = Clamp(value);
            _track.SizeChanged += (s, e) => Refresh();
            _track.MouseLeftButtonDown += (s, e) =>
            {
                _dragging = true;
                _track.CaptureMouse();
                SetFrom(e.GetPosition(_track).X);
                e.Handled = true;
            };
            _track.MouseMove += (s, e) => { if (_dragging) SetFrom(e.GetPosition(_track).X); };
            _track.MouseLeftButtonUp += (s, e) =>
            {
                _dragging = false;
                _track.ReleaseMouseCapture();
                e.Handled = true;
            };
            _track.LostMouseCapture += (s, e) => _dragging = false;
            MouseWheel += (s, e) =>
            {
                _value = Clamp(_value + (_max - _min) * 0.02 * Math.Sign(e.Delta));
                Refresh();
                ValueChanged?.Invoke(_value);
                e.Handled = true;
            };
            Refresh();
        }

        public double Value
        {
            get => _value;
            set
            {
                _value = Clamp(value);
                Refresh();
            }
        }

        private double Clamp(double v) => Math.Max(_min, Math.Min(_max, v));

        private void SetFrom(double x)
        {
            double width = Math.Max(1, _track.ActualWidth);
            _value = Clamp(_min + (_max - _min) * Math.Max(0, Math.Min(1, x / width)));
            Refresh();
            ValueChanged?.Invoke(_value);
        }

        private void Refresh()
        {
            double t = _max > _min ? (_value - _min) / (_max - _min) : 0;
            double width = Math.Max(0, _track.ActualWidth);
            _fill.Width = width * t;
            _knob.Margin = new Thickness(width * t - 7, 0, 0, 0);
            _label.Text = _format(_value);
        }
    }

    /// <summary>
    /// Colour wheel like NotchPixel's: pick anywhere on the wheel (the middle is white),
    /// the bar under it goes from black to full brightness.
    /// </summary>
    public sealed class ColorWheel : StackPanel
    {
        private const int Size = 150;
        private readonly Image _wheel = new Image { Width = Size, Height = Size };
        private readonly Ellipse _marker = new Ellipse { Width = 14, Height = 14, Stroke = Brushes.White, StrokeThickness = 2, IsHitTestVisible = false, HorizontalAlignment = HorizontalAlignment.Left, VerticalAlignment = VerticalAlignment.Top };
        private readonly Grid _bar = new Grid { Height = 14, Width = Size + 20, Margin = new Thickness(0, 12, 0, 0), Cursor = Cursors.Hand, Background = Brushes.Transparent };
        private readonly Border _barFill = new Border { CornerRadius = new CornerRadius(7) };
        private readonly Ellipse _barKnob = new Ellipse { Width = 14, Height = 14, Fill = Brushes.White, Stroke = new SolidColorBrush(Color.FromArgb(0x60, 0, 0, 0)), StrokeThickness = 1, HorizontalAlignment = HorizontalAlignment.Left, IsHitTestVisible = false };
        private readonly TextBlock _hex = new TextBlock { FontSize = 11.5, Foreground = new SolidColorBrush(Color.FromRgb(0xC8, 0xC8, 0xCE)), HorizontalAlignment = HorizontalAlignment.Center, Margin = new Thickness(0, 6, 0, 0), FontFamily = new FontFamily("Consolas, Segoe UI") };
        private double _h, _s, _v = 1;
        private bool _dragWheel, _dragBar;

        public event Action<Color> ColorChanged;

        public ColorWheel(Color initial)
        {
            HorizontalAlignment = HorizontalAlignment.Right;
            _wheel.Source = DrawWheel();
            var wheelHost = new Grid { Width = Size, Height = Size, Cursor = Cursors.Cross, Background = Brushes.Transparent };
            wheelHost.Children.Add(_wheel);
            wheelHost.Children.Add(_marker);
            Children.Add(wheelHost);
            _bar.Children.Add(_barFill);
            _bar.Children.Add(_barKnob);
            Children.Add(_bar);
            Children.Add(_hex);

            ToHsv(initial, out _h, out _s, out _v);

            wheelHost.MouseLeftButtonDown += (s, e) => { _dragWheel = true; wheelHost.CaptureMouse(); PickWheel(e.GetPosition(wheelHost)); e.Handled = true; };
            wheelHost.MouseMove += (s, e) => { if (_dragWheel) PickWheel(e.GetPosition(wheelHost)); };
            wheelHost.MouseLeftButtonUp += (s, e) => { _dragWheel = false; wheelHost.ReleaseMouseCapture(); e.Handled = true; };
            wheelHost.LostMouseCapture += (s, e) => _dragWheel = false;
            _bar.MouseLeftButtonDown += (s, e) => { _dragBar = true; _bar.CaptureMouse(); PickBar(e.GetPosition(_bar).X); e.Handled = true; };
            _bar.MouseMove += (s, e) => { if (_dragBar) PickBar(e.GetPosition(_bar).X); };
            _bar.MouseLeftButtonUp += (s, e) => { _dragBar = false; _bar.ReleaseMouseCapture(); e.Handled = true; };
            _bar.LostMouseCapture += (s, e) => _dragBar = false;
            Refresh();
        }

        public Color Color => FromHsv(_h, _s, _v);

        public void SetColor(Color color)
        {
            ToHsv(color, out _h, out _s, out _v);
            Refresh();
        }

        private void PickWheel(Point p)
        {
            double r = Size / 2.0;
            double dx = p.X - r, dy = p.Y - r;
            double dist = Math.Sqrt(dx * dx + dy * dy);
            _s = Math.Min(1, dist / r);
            _h = (Math.Atan2(dy, dx) * 180 / Math.PI + 360) % 360;
            if (_v < 0.05) _v = 1;
            Refresh();
            ColorChanged?.Invoke(Color);
        }

        private void PickBar(double x)
        {
            double usable = _bar.Width - 14;
            _v = Math.Max(0, Math.Min(1, (x - 7) / usable));
            Refresh();
            ColorChanged?.Invoke(Color);
        }

        private void Refresh()
        {
            double r = Size / 2.0;
            double angle = _h * Math.PI / 180;
            _marker.Margin = new Thickness(r + Math.Cos(angle) * _s * r - 7, r + Math.Sin(angle) * _s * r - 7, 0, 0);
            _marker.Fill = new SolidColorBrush(FromHsv(_h, _s, 1));
            _barFill.Background = new LinearGradientBrush(Colors.Black, FromHsv(_h, _s, 1), 0);
            _barKnob.Margin = new Thickness((_bar.Width - 14) * _v, 0, 0, 0);
            _hex.Text = ToHex(Color);
        }

        private static BitmapSource DrawWheel()
        {
            var bitmap = new WriteableBitmap(Size, Size, 96, 96, PixelFormats.Pbgra32, null);
            var pixels = new byte[Size * Size * 4];
            double r = Size / 2.0;
            for (int y = 0; y < Size; y++)
            {
                for (int x = 0; x < Size; x++)
                {
                    double dx = x + 0.5 - r, dy = y + 0.5 - r;
                    double dist = Math.Sqrt(dx * dx + dy * dy);
                    double alpha = Math.Max(0, Math.Min(1, r - dist + 0.5));
                    if (alpha <= 0) continue;
                    double hue = (Math.Atan2(dy, dx) * 180 / Math.PI + 360) % 360;
                    Color c = FromHsv(hue, Math.Min(1, dist / r), 1);
                    int i = (y * Size + x) * 4;
                    pixels[i] = (byte)(c.B * alpha);
                    pixels[i + 1] = (byte)(c.G * alpha);
                    pixels[i + 2] = (byte)(c.R * alpha);
                    pixels[i + 3] = (byte)(255 * alpha);
                }
            }
            bitmap.WritePixels(new Int32Rect(0, 0, Size, Size), pixels, Size * 4, 0);
            bitmap.Freeze();
            return bitmap;
        }

        public static Color FromHsv(double h, double s, double v)
        {
            double c = v * s;
            double x = c * (1 - Math.Abs(h / 60 % 2 - 1));
            double m = v - c;
            double r, g, b;
            if (h < 60) { r = c; g = x; b = 0; }
            else if (h < 120) { r = x; g = c; b = 0; }
            else if (h < 180) { r = 0; g = c; b = x; }
            else if (h < 240) { r = 0; g = x; b = c; }
            else if (h < 300) { r = x; g = 0; b = c; }
            else { r = c; g = 0; b = x; }
            return Color.FromRgb((byte)Math.Round((r + m) * 255), (byte)Math.Round((g + m) * 255), (byte)Math.Round((b + m) * 255));
        }

        public static void ToHsv(Color color, out double h, out double s, out double v)
        {
            double r = color.R / 255.0, g = color.G / 255.0, b = color.B / 255.0;
            double max = Math.Max(r, Math.Max(g, b)), min = Math.Min(r, Math.Min(g, b));
            double d = max - min;
            v = max;
            s = max <= 0 ? 0 : d / max;
            if (d <= 0) h = 0;
            else if (max == r) h = 60 * (((g - b) / d + 6) % 6);
            else if (max == g) h = 60 * ((b - r) / d + 2);
            else h = 60 * ((r - g) / d + 4);
        }

        public static string ToHex(Color c) => $"#{c.R:X2}{c.G:X2}{c.B:X2}";

        public static Color Parse(string hex, Color fallback)
        {
            try
            {
                if (!string.IsNullOrWhiteSpace(hex)) return (Color)ColorConverter.ConvertFromString(hex);
            }
            catch { }
            return fallback;
        }
    }

    /// <summary>Rounded button used in settings ("Reset position", "Exit").</summary>
    public sealed class PillButton : Border
    {
        public PillButton(string text, Action click, bool danger = false)
        {
            Brush normal = new SolidColorBrush(danger ? Color.FromArgb(0x30, 0xFF, 0x45, 0x3A) : Color.FromArgb(0x1E, 0xFF, 0xFF, 0xFF));
            Brush hover = new SolidColorBrush(danger ? Color.FromArgb(0x50, 0xFF, 0x45, 0x3A) : Color.FromArgb(0x34, 0xFF, 0xFF, 0xFF));
            Background = normal;
            BorderBrush = new SolidColorBrush(Color.FromArgb(0x22, 0xFF, 0xFF, 0xFF));
            BorderThickness = new Thickness(1);
            CornerRadius = new CornerRadius(10);
            Padding = new Thickness(14, 6, 14, 7);
            Cursor = Cursors.Hand;
            VerticalAlignment = VerticalAlignment.Center;
            HorizontalAlignment = HorizontalAlignment.Right;
            Child = new TextBlock { Text = text, FontSize = 12.5, FontWeight = FontWeights.SemiBold, Foreground = danger ? new SolidColorBrush(Color.FromRgb(0xFF, 0x7A, 0x70)) : Brushes.White };
            MouseEnter += (s, e) => Background = hover;
            MouseLeave += (s, e) => Background = normal;
            MouseLeftButtonUp += (s, e) =>
            {
                try { click?.Invoke(); } catch (Exception ex) { Log.Write(ex); }
                e.Handled = true;
            };
        }
    }
}
