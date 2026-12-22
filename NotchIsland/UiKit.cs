using System;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Shapes;
using WF = System.Windows.Forms;
using SD = System.Drawing;

namespace NotchIsland
{
    /// <summary>An Apple-style thin slider (volume, brightness, seek). Value goes from 0 to 1.</summary>
    public sealed class PillSlider : Grid
    {
        private readonly Border _track;
        private readonly Border _fill;
        private double _value;
        private bool _dragging;

        public event Action<double> ValueChanged;

        public PillSlider()
        {
            Background = Brushes.Transparent;
            Height = 18;
            Cursor = Cursors.Hand;
            _track = new Border
            {
                Height = 6,
                CornerRadius = new CornerRadius(3),
                Background = new SolidColorBrush(Color.FromArgb(70, 255, 255, 255)),
                VerticalAlignment = VerticalAlignment.Center,
                IsHitTestVisible = false
            };
            _fill = new Border
            {
                HorizontalAlignment = HorizontalAlignment.Left,
                CornerRadius = new CornerRadius(3),
                Background = Brushes.White,
                Width = 0
            };
            _track.Child = _fill;
            Children.Add(_track);

            SizeChanged += (s, e) => Refresh();
            MouseLeftButtonDown += (s, e) =>
            {
                _dragging = true;
                CaptureMouse();
                SetFromPosition(e.GetPosition(this).X);
                e.Handled = true;
            };
            MouseMove += (s, e) =>
            {
                if (_dragging) SetFromPosition(e.GetPosition(this).X);
            };
            MouseLeftButtonUp += (s, e) =>
            {
                if (!_dragging) return;
                _dragging = false;
                ReleaseMouseCapture();
                e.Handled = true;
            };
            LostMouseCapture += (s, e) => _dragging = false;
        }

        public bool IsDragging => _dragging;

        public Brush FillBrush
        {
            get => _fill.Background;
            set => _fill.Background = value;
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

        private void SetFromPosition(double x)
        {
            _value = Clamp(x / Math.Max(1, ActualWidth));
            Refresh();
            ValueChanged?.Invoke(_value);
        }

        private void Refresh()
        {
            _fill.Width = Math.Max(0, ActualWidth * _value);
        }

        private static double Clamp(double v) => v < 0 ? 0 : v > 1 ? 1 : v;
    }

    /// <summary>Small line icons (16 x 16), drawn with geometry so they look crisp at any size.</summary>
    internal static class Glyphs
    {
        public const string Music = "M6,12.6 V3.6 L13.5,1.8 V10.8";
        public const string MusicHeads = "M6,12.6 A2,1.7 0 1 1 2,12.6 A2,1.7 0 1 1 6,12.6 Z M13.5,10.8 A2,1.7 0 1 1 9.5,10.8 A2,1.7 0 1 1 13.5,10.8 Z";
        public const string Widgets = "M2.5,2.5 H7 V7 H2.5 Z M9,2.5 H13.5 V7 H9 Z M2.5,9 H7 V13.5 H2.5 Z M9,9 H13.5 V13.5 H9 Z";
        public const string Shelf = "M1.8,9 L3.8,3 H12.2 L14.2,9 V13.6 H1.8 Z M1.8,9 H5.4 L6.4,10.6 H9.6 L10.6,9 H14.2";
        public const string Clipboard = "M5.2,3 H3.4 V14.6 H12.6 V3 H10.8 M5.6,1.6 H10.4 V4.2 H5.6 Z";
        public const string Bell = "M8,1.8 C5.6,1.8 4.1,3.7 4.1,6.2 V9.3 L2.6,11.6 H13.4 L11.9,9.3 V6.2 C11.9,3.7 10.4,1.8 8,1.8 Z M6.4,13.4 C6.9,14.5 9.1,14.5 9.6,13.4";
        public const string Sliders = "M1.8,4.6 H14.2 M1.8,11.4 H14.2";
        public const string SlidersKnobs = "M12,4.6 A2,2 0 1 1 8,4.6 A2,2 0 1 1 12,4.6 Z M8,11.4 A2,2 0 1 1 4,11.4 A2,2 0 1 1 8,11.4 Z";
        public const string Palette = "M8,1.8 A6.2,6.2 0 1 0 8,14.2 C9,14.2 9.5,13.5 9.2,12.6 C8.8,11.6 9.4,10.6 10.5,10.6 H12 C13.3,10.6 14.2,9.6 14.2,8 C14.2,4.6 11.4,1.8 8,1.8 Z";
        public const string PaletteDots = "M5.6,6.6 A1,1 0 1 1 3.6,6.6 A1,1 0 1 1 5.6,6.6 Z M8.8,4.4 A1,1 0 1 1 6.8,4.4 A1,1 0 1 1 8.8,4.4 Z M12,6.4 A1,1 0 1 1 10,6.4 A1,1 0 1 1 12,6.4 Z";
        public const string Speaker = "M1.5,5.6 H4.3 L8.4,2.2 V13.8 L4.3,10.4 H1.5 Z";
        public const string SpeakerWaves = "M10.6,5.4 A3.6,3.6 0 0 1 10.6,10.6 M12.8,3.2 A6.6,6.6 0 0 1 12.8,12.8";
        public const string Sun = "M10.6,8 A2.6,2.6 0 1 1 5.4,8 A2.6,2.6 0 1 1 10.6,8 Z M8,1.4 V2.8 M8,13.2 V14.6 M1.4,8 H2.8 M13.2,8 H14.6 M3.3,3.3 L4.3,4.3 M11.7,11.7 L12.7,12.7 M3.3,12.7 L4.3,11.7 M11.7,4.3 L12.7,3.3";
        public const string Mic = "M8,1.6 C9.2,1.6 10,2.5 10,3.6 V7.8 C10,9 9.2,9.8 8,9.8 C6.8,9.8 6,9 6,7.8 V3.6 C6,2.5 6.8,1.6 8,1.6 Z M3.8,7.4 C3.8,10 5.7,12 8,12 C10.3,12 12.2,10 12.2,7.4 M8,12 V14.4 M5.8,14.4 H10.2";
        public const string Slash = "M2.4,2.4 L13.6,13.6";
        public const string Dock = "M1.8,10 H14.2 V14 H1.8 Z M3.6,4.6 H6.4 V7.4 H3.6 Z M9.6,4.6 H12.4 V7.4 H9.6 Z";
        public const string Taskbar = "M1.8,2.6 H14.2 V13.4 H1.8 Z M1.8,10.8 H14.2";
        public const string Cursor = "M3,1.8 L12.6,9.2 L8.4,9.8 L10.8,14.2 L9,15 L6.6,10.6 L3.6,13.4 Z";
        public const string Plus = "M8,3 V13 M3,8 H13";
        public const string Close = "M4,4 L12,12 M12,4 L4,12";
        public const string Check = "M3.6,8.4 L6.6,11.2 L12.4,4.8";
        public const string Timer = "M12.6,9 A4.6,4.6 0 1 1 3.4,9 A4.6,4.6 0 1 1 12.6,9 Z M8,9 V6.4 M6.4,2 H9.6";
        public const string Copy = "M5.4,5.4 H13.6 V14.2 H5.4 Z M2.4,10.6 V1.8 H10.6";
        public const string Gear = "M12.8,8 A4.8,4.8 0 1 1 3.2,8 A4.8,4.8 0 1 1 12.8,8 Z M9.9,8 A1.9,1.9 0 1 1 6.1,8 A1.9,1.9 0 1 1 9.9,8 Z M8,1.2 V3.2 M8,12.8 V14.8 M1.2,8 H3.2 M12.8,8 H14.8 M3.2,3.2 L4.6,4.6 M11.4,11.4 L12.8,12.8 M3.2,12.8 L4.6,11.4 M11.4,4.6 L12.8,3.2";
        public const string Wifi = "M1.6,6.4 A9.2,9.2 0 0 1 14.4,6.4 M4,9 A5.8,5.8 0 0 1 12,9 M6.4,11.6 A2.4,2.4 0 0 1 9.6,11.6";
        public const string WifiDot = "M9.1,13.6 A1.1,1.1 0 1 1 6.9,13.6 A1.1,1.1 0 1 1 9.1,13.6 Z";
        public const string Ethernet = "M2,3.4 H14 V10.6 H2 Z M6,13.4 H10 M8,10.6 V13.4";
        public const string Globe = "M14.2,8 A6.2,6.2 0 1 1 1.8,8 A6.2,6.2 0 1 1 14.2,8 Z M1.8,8 H14.2 M8,1.8 C5.6,4.2 5.6,11.8 8,14.2 C10.4,11.8 10.4,4.2 8,1.8 Z";
        public const string Moon = "M12.8,9.8 A5.6,5.6 0 1 1 6.2,3.2 A4.4,4.4 0 0 0 12.8,9.8 Z";
        public const string Info = "M14.2,8 A6.2,6.2 0 1 1 1.8,8 A6.2,6.2 0 1 1 14.2,8 Z M8,7.2 V11.4 M8,4.7 V5.1";
        public const string Pill = "M5.2,4.8 H10.8 A3.2,3.2 0 0 1 10.8,11.2 H5.2 A3.2,3.2 0 0 1 5.2,4.8 Z";
        public const string Apps = "M3,5.6 V5.7 M8,5.6 V5.7 M13,5.6 V5.7 M3,10.3 V10.4 M8,10.3 V10.4 M13,10.3 V10.4";
        public const string Phone = "M5.4,1.6 H10.6 A1.4,1.4 0 0 1 12,3 V13 A1.4,1.4 0 0 1 10.6,14.4 H5.4 A1.4,1.4 0 0 1 4,13 V3 A1.4,1.4 0 0 1 5.4,1.6 Z M7.2,12.2 H8.8";
        public const string Headphones = "M2.4,11 V8 A5.6,5.6 0 0 1 13.6,8 V11 M2.4,9.4 H4.8 V13.8 H3.8 A1.4,1.4 0 0 1 2.4,12.4 Z M13.6,9.4 H11.2 V13.8 H12.2 A1.4,1.4 0 0 0 13.6,12.4 Z";
        public const string Camera = "M1.8,5 H4.6 L5.8,3 H10.2 L11.4,5 H14.2 V13 H1.8 Z M10.4,8.8 A2.4,2.4 0 1 1 5.6,8.8 A2.4,2.4 0 1 1 10.4,8.8 Z";
        public const string Scissors = "M5.8,4 A2,2 0 1 1 1.8,4 A2,2 0 1 1 5.8,4 Z M5.8,12 A2,2 0 1 1 1.8,12 A2,2 0 1 1 5.8,12 Z M5.4,5.4 L14,12.8 M5.4,10.6 L14,3.2";
        public const string ChevronUp = "M3.6,10 L8,5.6 L12.4,10";
        public const string Picture = "M1.8,2.8 H14.2 V13.2 H1.8 Z M1.8,11 L5.6,7.2 L8.6,10.2 L10.6,8.4 L14.2,11.6 M11.2,5.8 V5.9";
        public const string Clock = "M14.2,8 A6.2,6.2 0 1 1 1.8,8 A6.2,6.2 0 1 1 14.2,8 Z M8,4.6 V8 L10.4,9.6";

        public static Grid Icon(string stroke, string fill, Brush brush, double size = 16, double thickness = 1.5)
        {
            var grid = new Grid { Width = size, Height = size, IsHitTestVisible = false };
            var scale = new ScaleTransform(size / 16.0, size / 16.0);
            if (stroke != null)
            {
                grid.Children.Add(new Path
                {
                    Data = Geometry.Parse(stroke),
                    Stroke = brush,
                    StrokeThickness = thickness,
                    StrokeStartLineCap = PenLineCap.Round,
                    StrokeEndLineCap = PenLineCap.Round,
                    StrokeLineJoin = PenLineJoin.Round,
                    RenderTransform = scale
                });
            }
            if (fill != null)
            {
                grid.Children.Add(new Path { Data = Geometry.Parse(fill), Fill = brush, RenderTransform = scale });
            }
            return grid;
        }
    }

    /// <summary>Dark, rounded right-click menus that match the island.</summary>
    internal sealed class DarkMenuColors : WF.ProfessionalColorTable
    {
        public static readonly SD.Color Back = SD.Color.FromArgb(32, 32, 35);
        private static readonly SD.Color Hover = SD.Color.FromArgb(62, 62, 68);
        private static readonly SD.Color Edge = SD.Color.FromArgb(72, 72, 78);
        private static readonly SD.Color Blue = SD.Color.FromArgb(10, 132, 255);

        public override SD.Color MenuItemSelected => Hover;
        public override SD.Color MenuItemBorder => Hover;
        public override SD.Color MenuBorder => Edge;
        public override SD.Color ToolStripDropDownBackground => Back;
        public override SD.Color ImageMarginGradientBegin => Back;
        public override SD.Color ImageMarginGradientMiddle => Back;
        public override SD.Color ImageMarginGradientEnd => Back;
        public override SD.Color SeparatorDark => Edge;
        public override SD.Color SeparatorLight => Back;
        public override SD.Color MenuItemSelectedGradientBegin => Hover;
        public override SD.Color MenuItemSelectedGradientEnd => Hover;
        public override SD.Color MenuItemPressedGradientBegin => Hover;
        public override SD.Color MenuItemPressedGradientMiddle => Hover;
        public override SD.Color MenuItemPressedGradientEnd => Hover;
        public override SD.Color CheckBackground => Blue;
        public override SD.Color CheckSelectedBackground => Blue;
        public override SD.Color CheckPressedBackground => Blue;

        public static WF.ContextMenuStrip CreateMenu()
        {
            var menu = new WF.ContextMenuStrip
            {
                Renderer = new WF.ToolStripProfessionalRenderer(new DarkMenuColors()) { RoundedEdges = true },
                BackColor = Back,
                ForeColor = SD.Color.White,
                ShowImageMargin = true,
                Font = new SD.Font("Segoe UI", 9.5f)
            };
            return menu;
        }

        public static WF.ToolStripMenuItem Item(string text, Action click, bool isChecked = false, bool enabled = true)
        {
            var item = new WF.ToolStripMenuItem(text) { Checked = isChecked, Enabled = enabled, ForeColor = SD.Color.White };
            if (click != null) item.Click += (s, e) => click();
            return item;
        }

        public static void StyleDropDown(WF.ToolStripMenuItem parent)
        {
            parent.DropDown.BackColor = Back;
            parent.DropDown.ForeColor = SD.Color.White;
            parent.DropDown.Renderer = new WF.ToolStripProfessionalRenderer(new DarkMenuColors()) { RoundedEdges = true };
        }

        /// <summary>Shows a menu at the mouse and makes sure it closes when you click elsewhere.</summary>
        public static void ShowAtCursor(WF.ContextMenuStrip menu)
        {
            menu.Show(WF.Cursor.Position);
            try { Native.SetForegroundWindow(menu.Handle); } catch { }
        }
    }

    /// <summary>A big vertical slider like the video's brightness and volume (fills from the bottom).</summary>
    public sealed class TallSlider : Grid
    {
        private readonly Border _track;
        private readonly Border _fill;
        private readonly TextBlock _label;
        private readonly ContentControl _icon;
        private double _value;
        private bool _dragging;
        private string _stroke;
        private string _fillGlyph;
        private bool _enabled = true;
        private static readonly Brush Dark = Frozen(Color.FromRgb(0x1C, 0x1C, 0x1E));

        public event Action<double> ValueChanged;

        public TallSlider()
        {
            Cursor = Cursors.Hand;
            Background = Brushes.Transparent;
            _track = new Border
            {
                CornerRadius = new CornerRadius(20),
                Background = new SolidColorBrush(Color.FromArgb(0x26, 0xFF, 0xFF, 0xFF)),
                IsHitTestVisible = false
            };
            _fill = new Border { VerticalAlignment = VerticalAlignment.Bottom, Background = new SolidColorBrush(Color.FromRgb(0xEE, 0xEE, 0xF0)), Height = 0 };
            _track.Child = _fill;
            _label = new TextBlock
            {
                FontSize = 12,
                FontWeight = FontWeights.SemiBold,
                HorizontalAlignment = HorizontalAlignment.Center,
                VerticalAlignment = VerticalAlignment.Top,
                Margin = new Thickness(0, 12, 0, 0),
                IsHitTestVisible = false
            };
            _icon = new ContentControl { HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Bottom, Margin = new Thickness(0, 0, 0, 12), IsHitTestVisible = false };
            Children.Add(_track);
            Children.Add(_label);
            Children.Add(_icon);

            _track.SizeChanged += (s, e) => _track.Clip = new RectangleGeometry(new Rect(e.NewSize), 20, 20);
            SizeChanged += (s, e) => Refresh();
            MouseLeftButtonDown += (s, e) =>
            {
                if (!_enabled) return;
                _dragging = true;
                CaptureMouse();
                SetFromPosition(e.GetPosition(this).Y);
                e.Handled = true;
            };
            MouseMove += (s, e) => { if (_dragging) SetFromPosition(e.GetPosition(this).Y); };
            MouseLeftButtonUp += (s, e) =>
            {
                if (!_dragging) return;
                _dragging = false;
                ReleaseMouseCapture();
                e.Handled = true;
            };
            LostMouseCapture += (s, e) => _dragging = false;
            MouseWheel += (s, e) =>
            {
                if (!_enabled) return;
                _value = Clamp(_value + (e.Delta > 0 ? 0.04 : -0.04));
                Refresh();
                ValueChanged?.Invoke(_value);
                e.Handled = true;
            };
        }

        public bool IsDragging => _dragging;

        public double Value
        {
            get => _value;
            set { _value = Clamp(value); Refresh(); }
        }

        /// <summary>Greys the slider out when the feature isn't available (e.g. brightness on a desktop monitor).</summary>
        public void SetAvailable(bool available)
        {
            _enabled = available;
            Opacity = available ? 1 : 0.4;
            Refresh();
        }

        public void SetIcon(string stroke, string fill)
        {
            _stroke = stroke;
            _fillGlyph = fill;
            Refresh();
        }

        private void SetFromPosition(double y)
        {
            _value = Clamp(1 - y / Math.Max(1, ActualHeight));
            Refresh();
            ValueChanged?.Invoke(_value);
        }

        private void Refresh()
        {
            double height = ActualHeight * _value;
            _fill.Height = Math.Max(0, height);
            _label.Text = _enabled ? (int)Math.Round(_value * 100) + "%" : "n/a";
            _label.Foreground = height > ActualHeight - 34 ? Dark : Brushes.White;
            if (_stroke != null || _fillGlyph != null)
                _icon.Content = Glyphs.Icon(_stroke, _fillGlyph, height > 38 ? Dark : Brushes.White, 18, 1.6);
        }

        private static double Clamp(double v) => v < 0 ? 0 : v > 1 ? 1 : v;

        private static Brush Frozen(Color c)
        {
            var b = new SolidColorBrush(c);
            b.Freeze();
            return b;
        }
    }
}
