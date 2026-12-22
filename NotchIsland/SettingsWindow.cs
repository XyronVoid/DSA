using System;
using System.Collections.Generic;
using System.Reflection;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Media.Effects;
using System.Windows.Shapes;
using System.Windows.Threading;

namespace NotchIsland
{
    /// <summary>
    /// NotchPixel-style settings: a frosted-glass window with a sidebar
    /// (General, Appearance, Island, Taskbar, Widgets, About).
    /// </summary>
    public sealed class SettingsWindow : Window
    {
        private static readonly Brush Gray = Frozen(Color.FromRgb(0x9C, 0x9C, 0xA6));
        private static readonly Brush DimGray = Frozen(Color.FromRgb(0x78, 0x78, 0x82));
        private static readonly Brush Divider = Frozen(Color.FromArgb(0x16, 0xFF, 0xFF, 0xFF));
        private static readonly Brush NavSelected = Frozen(Color.FromArgb(0x1C, 0xFF, 0xFF, 0xFF));

        private static readonly string[] Pages = { "General", "Appearance", "Island", "Taskbar", "Wallpaper", "Widgets", "About" };

        private readonly Settings _settings;
        private readonly ScreenSampler _sampler = new ScreenSampler();
        private readonly Image _glass = new Image { Stretch = Stretch.Fill, IsHitTestVisible = false };
        private readonly Border _frame;
        private readonly Border _tint;
        private readonly StackPanel _nav = new StackPanel();
        private readonly StackPanel _page = new StackPanel { Margin = new Thickness(28, 18, 30, 30) };
        private readonly ScrollViewer _scroll;
        private readonly Dictionary<string, Border> _navItems = new Dictionary<string, Border>();
        private readonly DispatcherTimer _glassTimer, _saveTimer;
        private Grid _preview;
        private string _current = "General";
        private bool _glassOk = true;
        private DateTime _lastCapture = DateTime.MinValue;

        public SettingsWindow(Settings settings)
        {
            _settings = settings;
            Title = "Notch Island Settings";
            WindowStyle = WindowStyle.None;
            AllowsTransparency = true;
            Background = Brushes.Transparent;
            ResizeMode = ResizeMode.NoResize;
            ShowInTaskbar = true;
            Width = 820;
            Height = 620;
            WindowStartupLocation = WindowStartupLocation.CenterScreen;
            FontFamily = new FontFamily("Segoe UI Variable Text, Segoe UI");
            Foreground = Brushes.White;
            TextOptions.SetTextFormattingMode(this, TextFormattingMode.Display);
            UseLayoutRounding = true;

            // ---- frosted glass: a blurred copy of the screen behind, with a deep blue tint over it
            RenderOptions.SetBitmapScalingMode(_glass, BitmapScalingMode.Linear);
            _sampler.BlurRadius = 4; // blurred on the CPU at low resolution: no costly live blur effect
            var tint = new LinearGradientBrush { StartPoint = new Point(0, 0), EndPoint = new Point(1, 1) };
            tint.GradientStops.Add(new GradientStop(Color.FromArgb(0xA8, 0x0E, 0x16, 0x26), 0));
            tint.GradientStops.Add(new GradientStop(Color.FromArgb(0xC0, 0x08, 0x0C, 0x16), 1));
            _tint = new Border { Background = tint, IsHitTestVisible = false };
            var sheen = new Border
            {
                IsHitTestVisible = false,
                Background = new LinearGradientBrush(Color.FromArgb(0x14, 0xFF, 0xFF, 0xFF), Color.FromArgb(0x00, 0xFF, 0xFF, 0xFF), 90)
            };

            // ---- title bar
            var logo = new Border
            {
                Width = 22,
                Height = 22,
                CornerRadius = new CornerRadius(6),
                Background = new SolidColorBrush(Color.FromRgb(0x10, 0x10, 0x12)),
                BorderBrush = new SolidColorBrush(Color.FromArgb(0x40, 0xFF, 0xFF, 0xFF)),
                BorderThickness = new Thickness(1),
                Child = new Border { Width = 11, Height = 5, CornerRadius = new CornerRadius(2.5), Background = Brushes.White, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center }
            };
            var titleRow = new StackPanel { Orientation = Orientation.Horizontal, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(18, 0, 0, 0) };
            titleRow.Children.Add(logo);
            titleRow.Children.Add(new TextBlock { Text = "Notch Island", FontSize = 13.5, FontWeight = FontWeights.Bold, Margin = new Thickness(10, 0, 0, 1), VerticalAlignment = VerticalAlignment.Center });
            titleRow.Children.Add(new TextBlock { Text = VersionText(), FontSize = 11, Foreground = DimGray, FontFamily = new FontFamily("Consolas"), Margin = new Thickness(10, 1, 0, 0), VerticalAlignment = VerticalAlignment.Center });
            var close = new Border { Width = 34, Height = 30, CornerRadius = new CornerRadius(8), Background = Brushes.Transparent, Cursor = Cursors.Hand, HorizontalAlignment = HorizontalAlignment.Right, Margin = new Thickness(0, 0, 10, 0), Child = Glyphs.Icon(Glyphs.Close, null, Brushes.White, 14, 1.4) };
            close.MouseEnter += (s, e) => close.Background = new SolidColorBrush(Color.FromArgb(0x28, 0xFF, 0xFF, 0xFF));
            close.MouseLeave += (s, e) => close.Background = Brushes.Transparent;
            close.MouseLeftButtonUp += (s, e) => { Close(); e.Handled = true; };
            var titleBar = new Grid { Height = 52, Background = Brushes.Transparent };
            titleBar.Children.Add(titleRow);
            titleBar.Children.Add(close);
            titleBar.MouseLeftButtonDown += (s, e) =>
            {
                if (e.ClickCount == 1)
                {
                    try { DragMove(); } catch { }
                    CaptureGlass();
                }
            };

            // ---- sidebar
            foreach (string page in Pages) _nav.Children.Add(MakeNavItem(page));
            _nav.Margin = new Thickness(12, 4, 12, 12);

            // ---- page
            _scroll = new ScrollViewer { VerticalScrollBarVisibility = ScrollBarVisibility.Hidden, HorizontalScrollBarVisibility = ScrollBarVisibility.Disabled, Content = _page, Focusable = false };

            var body = new Grid();
            body.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(206) });
            body.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1) });
            body.ColumnDefinitions.Add(new ColumnDefinition());
            body.Children.Add(_nav);
            var line = new Rectangle { Fill = Divider };
            Grid.SetColumn(line, 1);
            body.Children.Add(line);
            Grid.SetColumn(_scroll, 2);
            body.Children.Add(_scroll);

            var layout = new Grid();
            layout.RowDefinitions.Add(new RowDefinition { Height = GridLength.Auto });
            layout.RowDefinitions.Add(new RowDefinition());
            layout.Children.Add(titleBar);
            Grid.SetRow(body, 1);
            layout.Children.Add(body);

            var inner = new Grid();
            inner.Children.Add(_glass);
            inner.Children.Add(_tint);
            inner.Children.Add(sheen);
            inner.Children.Add(layout);

            _frame = new Border
            {
                CornerRadius = new CornerRadius(16),
                BorderBrush = new SolidColorBrush(Color.FromArgb(0x2E, 0xFF, 0xFF, 0xFF)),
                BorderThickness = new Thickness(1),
                Child = inner,
                Background = new SolidColorBrush(Color.FromArgb(0x20, 0x08, 0x0A, 0x10))
            };
            inner.SizeChanged += (s, e) => inner.Clip = new RectangleGeometry(new Rect(0, 0, inner.ActualWidth, inner.ActualHeight), 15, 15);

            var shadow = new Border { CornerRadius = new CornerRadius(18), Background = new SolidColorBrush(Color.FromArgb(0x38, 0, 0, 0)), Margin = new Thickness(-2), IsHitTestVisible = false };
            var root = new Grid { Margin = new Thickness(18) };
            root.Children.Add(shadow);
            root.Children.Add(_frame);
            Content = root;

            _glassTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(600) };
            _glassTimer.Tick += (s, e) => CaptureGlass();
            _saveTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(400) };
            _saveTimer.Tick += (s, e) =>
            {
                _saveTimer.Stop();
                _settings.Save();
            };

            SourceInitialized += (s, e) => CaptureGlass();
            Loaded += (s, e) =>
            {
                CaptureGlass();
                _glassTimer.Start();
            };
            LocationChanged += (s, e) =>
            {
                if ((DateTime.Now - _lastCapture).TotalMilliseconds > 90) CaptureGlass();
            };
            Activated += (s, e) => CaptureGlass();
            KeyDown += (s, e) => { if (e.Key == Key.Escape) Close(); };
            Closed += (s, e) =>
            {
                _glassTimer.Stop();
                if (_saveTimer.IsEnabled) _settings.Save();
                _saveTimer.Stop();
                _sampler.Dispose();
            };

            ShowPage("General");
        }

        // ================================================================= glass

        private void CaptureGlass()
        {
            if (!_glassOk || !IsVisible && !IsLoaded) return;
            _lastCapture = DateTime.Now;
            try
            {
                double s = DpiScale();
                const double inset = 19; // the shadow margin around the frame
                bool changed = _sampler.Capture((int)Math.Round((Left + inset) * s), (int)Math.Round((Top + inset) * s),
                    (int)Math.Round((ActualWidthOr(Width) - 2 * inset) * s), (int)Math.Round((ActualHeightOr(Height) - 2 * inset) * s), 8);
                if (!ReferenceEquals(_glass.Source, _sampler.Bitmap)) _glass.Source = _sampler.Bitmap;
                _glassTimer.Interval = TimeSpan.FromMilliseconds(changed ? 500 : 900);
            }
            catch (Exception ex)
            {
                Log.Write(ex);
                _glassOk = false;
                _glassTimer.Stop();
                _frame.Background = new SolidColorBrush(Color.FromArgb(0xF4, 0x0E, 0x10, 0x16));
            }
        }

        private double ActualWidthOr(double fallback) => ActualWidth > 0 ? ActualWidth : fallback;
        private double ActualHeightOr(double fallback) => ActualHeight > 0 ? ActualHeight : fallback;

        private double DpiScale()
        {
            PresentationSource source = PresentationSource.FromVisual(this);
            return source?.CompositionTarget != null ? source.CompositionTarget.TransformToDevice.M11 : 1.0;
        }

        // ================================================================= navigation

        private Border MakeNavItem(string page)
        {
            string icon = page switch
            {
                "General" => Glyphs.Sliders,
                "Appearance" => Glyphs.Palette,
                "Island" => Glyphs.Pill,
                "Taskbar" => Glyphs.Taskbar,
                "Wallpaper" => Glyphs.Picture,
                "Widgets" => Glyphs.Widgets,
                _ => Glyphs.Info
            };
            string fill = page switch
            {
                "General" => Glyphs.SlidersKnobs,
                "Appearance" => Glyphs.PaletteDots,
                _ => null
            };
            var row = new StackPanel { Orientation = Orientation.Horizontal, VerticalAlignment = VerticalAlignment.Center };
            row.Children.Add(Glyphs.Icon(icon, fill, new SolidColorBrush(Color.FromRgb(0xD8, 0xD8, 0xDE)), 15, 1.3));
            row.Children.Add(new TextBlock { Text = page, FontSize = 13.5, Margin = new Thickness(12, 0, 0, 1), VerticalAlignment = VerticalAlignment.Center });
            var dot = new Rectangle { Width = 4, Height = 4, Fill = Brushes.White, HorizontalAlignment = HorizontalAlignment.Right, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(0, 0, 10, 0), Visibility = Visibility.Collapsed };
            var grid = new Grid();
            grid.Children.Add(row);
            grid.Children.Add(dot);
            var item = new Border { Height = 34, CornerRadius = new CornerRadius(9), Padding = new Thickness(12, 0, 0, 0), Margin = new Thickness(0, 1, 0, 1), Background = Brushes.Transparent, Cursor = Cursors.Hand, Child = grid, Tag = dot };
            item.MouseEnter += (s, e) => { if (_current != page) item.Background = new SolidColorBrush(Color.FromArgb(0x10, 0xFF, 0xFF, 0xFF)); };
            item.MouseLeave += (s, e) => { if (_current != page) item.Background = Brushes.Transparent; };
            item.MouseLeftButtonUp += (s, e) => { ShowPage(page); e.Handled = true; };
            _navItems[page] = item;
            return item;
        }

        public void ShowPage(string page)
        {
            if (string.IsNullOrEmpty(page) || !_navItems.ContainsKey(page)) page = "General";
            _current = page;
            foreach (KeyValuePair<string, Border> pair in _navItems)
            {
                bool on = pair.Key == page;
                pair.Value.Background = on ? NavSelected : Brushes.Transparent;
                ((Rectangle)pair.Value.Tag).Visibility = on ? Visibility.Visible : Visibility.Collapsed;
                ((TextBlock)((StackPanel)((Grid)pair.Value.Child).Children[0]).Children[1]).FontWeight = on ? FontWeights.SemiBold : FontWeights.Normal;
            }
            _page.Children.Clear();
            _preview = null;
            try
            {
                switch (page)
                {
                    case "Appearance": BuildAppearance(); break;
                    case "Island": BuildIsland(); break;
                    case "Taskbar": BuildTaskbar(); break;
                    case "Wallpaper": BuildWallpaper(); break;
                    case "Widgets": BuildWidgets(); break;
                    case "About": BuildAbout(); break;
                    default: BuildGeneral(); break;
                }
            }
            catch (Exception ex) { Log.Write(ex); }
            _scroll.ScrollToTop();
        }

        // ================================================================= building blocks

        private void Header(string title)
        {
            _page.Children.Add(new TextBlock { Text = "SETTINGS", FontSize = 10.5, FontWeight = FontWeights.SemiBold, Foreground = DimGray, Margin = new Thickness(0, 0, 0, 2) });
            _page.Children.Add(new TextBlock { Text = title, FontSize = 26, FontWeight = FontWeights.Bold, Margin = new Thickness(0, 0, 0, 6) });
        }

        private void Section(string text)
        {
            _page.Children.Add(new TextBlock { Text = text.ToUpperInvariant(), FontSize = 10.5, FontWeight = FontWeights.SemiBold, Foreground = DimGray, Margin = new Thickness(0, 20, 0, 6) });
            _page.Children.Add(new Rectangle { Height = 1, Fill = Divider });
        }

        private static StackPanel Texts(string title, string description)
        {
            var texts = new StackPanel { VerticalAlignment = VerticalAlignment.Center };
            texts.Children.Add(new TextBlock { Text = title, FontSize = 13.5, FontWeight = FontWeights.SemiBold });
            if (!string.IsNullOrEmpty(description))
                texts.Children.Add(new TextBlock { Text = description, FontSize = 12, Foreground = Gray, TextWrapping = TextWrapping.Wrap, Margin = new Thickness(0, 2, 0, 0), LineHeight = 16 });
            return texts;
        }

        /// <summary>Title and description on the left, the control on the right.</summary>
        private void Row(string title, string description, FrameworkElement control)
        {
            var grid = new Grid { Margin = new Thickness(0, 12, 0, 12) };
            grid.ColumnDefinitions.Add(new ColumnDefinition());
            grid.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            StackPanel texts = Texts(title, description);
            texts.Margin = new Thickness(0, 0, 24, 0);
            grid.Children.Add(texts);
            if (control != null)
            {
                Grid.SetColumn(control, 1);
                grid.Children.Add(control);
            }
            _page.Children.Add(grid);
            _page.Children.Add(new Rectangle { Height = 1, Fill = Divider });
        }

        /// <summary>Title and description, with a wide control underneath.</summary>
        private void Block(string title, string description, FrameworkElement control)
        {
            var panel = new StackPanel { Margin = new Thickness(0, 12, 0, 14) };
            panel.Children.Add(Texts(title, description));
            control.Margin = new Thickness(0, 10, 0, 0);
            panel.Children.Add(control);
            _page.Children.Add(panel);
            _page.Children.Add(new Rectangle { Height = 1, Fill = Divider });
        }

        private ToggleSwitch Toggle(bool on, Action<bool> changed)
        {
            var toggle = new ToggleSwitch(on);
            toggle.Toggled += value =>
            {
                try { changed(value); } catch (Exception ex) { Log.Write(ex); }
            };
            return toggle;
        }

        private ValueSlider Slider(double min, double max, double value, Func<double, string> format, Action<double> changed)
        {
            var slider = new ValueSlider(min, max, value, format);
            slider.ValueChanged += v =>
            {
                try { changed(v); } catch (Exception ex) { Log.Write(ex); }
                SaveSoon();
            };
            return slider;
        }

        private ChipGroup Chips(IEnumerable<string> options, string selected, Action<string> changed)
        {
            var chips = new ChipGroup(options, selected);
            chips.Changed += value =>
            {
                try { changed(value); } catch (Exception ex) { Log.Write(ex); }
            };
            return chips;
        }

        private static string Percent(double v) => Math.Round(v * 100) + "%";

        private void SaveSoon()
        {
            _saveTimer.Stop();
            _saveTimer.Start();
        }

        private static FrameworkElement KeyCaps(params string[] keys)
        {
            var row = new StackPanel { Orientation = Orientation.Horizontal, VerticalAlignment = VerticalAlignment.Center };
            foreach (string key in keys)
            {
                row.Children.Add(new Border
                {
                    CornerRadius = new CornerRadius(6),
                    BorderBrush = new SolidColorBrush(Color.FromArgb(0x40, 0xFF, 0xFF, 0xFF)),
                    BorderThickness = new Thickness(1, 1, 1, 2),
                    Background = new SolidColorBrush(Color.FromArgb(0x14, 0xFF, 0xFF, 0xFF)),
                    Padding = new Thickness(8, 2, 8, 3),
                    Margin = new Thickness(4, 0, 0, 0),
                    Child = new TextBlock { Text = key, FontSize = 11.5, FontWeight = FontWeights.SemiBold }
                });
            }
            return row;
        }

        // ================================================================= pages

        private void BuildGeneral()
        {
            Header("General");
            Section("Startup");
            Row("Run at startup", "Start Notch Island when you sign in to Windows.", Toggle(AutoStart.IsEnabled, on => AutoStart.Set(on)));

            Section("Shortcuts");
            Row("Mute the microphone", "Works in every app, even in games and calls.", KeyCaps("Ctrl", "Alt", "M"));
            Row("Close Notch Island", "Closes it straight away and brings Windows' taskbar back.", KeyCaps("Ctrl", "Alt", "Shift", "Q"));
            Row("Hide or show the island", "Opening Notch Island again also brings a hidden island back.", KeyCaps("Ctrl", "Alt", "I"));
            Row("Open these settings", "Click the gear in the open island, or right-click the taskbar.", null);

            Section("Files");
            Row("Settings folder", "Your settings, to-dos, reminders and the error log.", new PillButton("Open folder", () => Shell.Open(Settings.Folder)));
        }

        private void BuildAppearance()
        {
            Header("Appearance");
            _preview = new Grid();
            BuildPreview();
            var previewCard = new StackPanel { Margin = new Thickness(0, 8, 0, 4) };
            previewCard.Children.Add(_preview);
            previewCard.Children.Add(new TextBlock { Text = "Live preview. The island and the taskbar change as you pick.", FontSize = 11.5, Foreground = Gray, Margin = new Thickness(2, 8, 0, 0) });
            _page.Children.Add(previewCard);

            var names = new List<string>();
            foreach (IslandTheme theme in IslandTheme.All) names.Add(theme.Name);
            MainWindow island = App.Instance.Island;
            var hint = new TextBlock { Text = island.Theme.Hint, FontSize = 12, Foreground = Brushes.White, Margin = new Thickness(2, 8, 0, 0), TextWrapping = TextWrapping.Wrap };
            var block = new StackPanel();
            block.Children.Add(Chips(names, island.Theme.Name, name =>
            {
                island.SetTheme(name);
                hint.Text = island.Theme.Hint;
                BuildPreview();
            }));
            block.Children.Add(hint);
            Block("Surface",
                "Glass bends and softly blurs what's behind the island and the taskbar, like liquid glass. Acrylic blurs the desktop heavily, " +
                "like Windows 11's own menus. Pure black is true black for OLED screens. Rosé, Lavender, Peach, Sakura and Candy glass are soft colour themes.",
                block);

            Row("Show in screenshots and recordings",
                "Off: glass blurs what's behind it, and Windows leaves the island and the taskbar out of screenshots. On: they show up in them, and glass is clear without blur.",
                Toggle(_settings.ShowInCaptures, on =>
                {
                    _settings.ShowInCaptures = on;
                    _settings.Save();
                    island.ApplyGlassMode(); // the taskbar follows
                }));

            Row("Visualizer", "What plays beside the artwork on the pill while music plays: square pixels, or smooth rounded bars.",
                Chips(new[] { "Pixels", "Bars" }, _settings.Visualizer, value =>
                {
                    _settings.Visualizer = value;
                    _settings.Save();
                    App.Instance.Island.ApplyLook();
                }));

            Row("Corners", "How round the corners are, from square to fully round. The island and the taskbar follow it.",
                Slider(0, 1, _settings.Corners, Percent, v =>
                {
                    _settings.Corners = v;
                    App.Instance.Island.ApplyLook();
                    App.Instance.Dock?.ApplyTheme();
                    BuildPreview();
                }));
        }

        /// <summary>A small island over a colourful backdrop, drawn in the current surface.</summary>
        private void BuildPreview()
        {
            if (_preview == null) return;
            _preview.Children.Clear();
            IslandTheme theme = App.Instance.Island.Theme;
            var backdropBrush = new LinearGradientBrush { StartPoint = new Point(0, 0), EndPoint = new Point(1, 1) };
            backdropBrush.GradientStops.Add(new GradientStop(Color.FromRgb(0x1D, 0x5F, 0xE8), 0));
            backdropBrush.GradientStops.Add(new GradientStop(Color.FromRgb(0x7B, 0x3F, 0xD6), 0.5));
            backdropBrush.GradientStops.Add(new GradientStop(Color.FromRgb(0xF0, 0x6A, 0x5A), 1));

            var backdrop = new Border { Height = 150, CornerRadius = new CornerRadius(14), Background = backdropBrush, ClipToBounds = true };
            var scene = new Grid();
            // a few soft shapes so the glass has something to blur
            foreach (UIElement shape in CloneShapes()) scene.Children.Add(shape);

            double cornerScale = Math.Max(0, Math.Min(1, _settings.Corners));
            double radius = 30 * cornerScale;
            var island = new Grid { Width = 300, Height = 74, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Top, Margin = new Thickness(0, 14, 0, 0) };
            island.Clip = new RectangleGeometry(new Rect(0, 0, 300, 74), radius, radius);
            if (theme.Glass)
                island.Children.Add(new Border { Background = new SolidColorBrush(Color.FromArgb(0x30, 0xFF, 0xFF, 0xFF)) });
            island.Children.Add(new Border { Background = theme.Background, CornerRadius = new CornerRadius(radius) });
            if (theme.Shine)
                island.Children.Add(new Border { CornerRadius = new CornerRadius(radius), Background = new LinearGradientBrush(Color.FromArgb(0x30, 0xFF, 0xFF, 0xFF), Color.FromArgb(0x00, 0xFF, 0xFF, 0xFF), 90) });

            var content = new Grid { Margin = new Thickness(16, 0, 16, 0) };
            content.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            content.ColumnDefinitions.Add(new ColumnDefinition());
            content.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            var art = new Border { Width = 46, Height = 46, CornerRadius = new CornerRadius(10 * Math.Max(0.3, cornerScale)), VerticalAlignment = VerticalAlignment.Center, Background = new LinearGradientBrush(Color.FromRgb(0xFF, 0x5E, 0x62), Color.FromRgb(0xFF, 0xB3, 0x47), 90) };
            content.Children.Add(art);
            var texts = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(12, 0, 0, 0) };
            texts.Children.Add(new TextBlock { Text = "Neon Harbor", FontSize = 14, FontWeight = FontWeights.Bold });
            texts.Children.Add(new TextBlock { Text = "Kavi Rao", FontSize = 12, Foreground = new SolidColorBrush(Color.FromArgb(0xB0, 0xFF, 0xFF, 0xFF)) });
            Grid.SetColumn(texts, 1);
            content.Children.Add(texts);
            var controls = new StackPanel { Orientation = Orientation.Horizontal, VerticalAlignment = VerticalAlignment.Center };
            controls.Children.Add(new Path { Data = Geometry.Parse("M0,0 H3.6 V13 H0 Z M7.4,0 H11 V13 H7.4 Z"), Fill = Brushes.White, Margin = new Thickness(0, 0, 4, 0) });
            Grid.SetColumn(controls, 2);
            content.Children.Add(controls);
            island.Children.Add(content);
            if (theme.Rim)
                island.Children.Add(new Border { CornerRadius = new CornerRadius(radius), BorderThickness = new Thickness(1), BorderBrush = new SolidColorBrush(Color.FromArgb(0x38, 0xFF, 0xFF, 0xFF)), IsHitTestVisible = false });

            // mini taskbar underneath
            var bar = new Border
            {
                Width = 230,
                Height = 30,
                CornerRadius = new CornerRadius(10 * cornerScale, 10 * cornerScale, 0, 0),
                Background = theme.DockFill,
                VerticalAlignment = VerticalAlignment.Bottom,
                HorizontalAlignment = HorizontalAlignment.Center,
                BorderBrush = new SolidColorBrush(Color.FromArgb(0x30, 0xFF, 0xFF, 0xFF)),
                BorderThickness = new Thickness(1, 1, 1, 0)
            };
            var dots = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
            Color[] appColors = { Color.FromRgb(0xEC, 0xEC, 0xF2), Color.FromRgb(0xFF, 0xC8, 0x3C), Color.FromRgb(0x34, 0xA8, 0x53), Color.FromRgb(0x2A, 0x9D, 0xF4), Color.FromRgb(0xFF, 0x7A, 0x1A) };
            foreach (Color c in appColors)
                dots.Children.Add(new Border { Width = 14, Height = 14, CornerRadius = new CornerRadius(4), Background = new SolidColorBrush(c), Margin = new Thickness(5, 0, 5, 0) });
            bar.Child = dots;

            scene.Children.Add(island);
            scene.Children.Add(bar);
            backdrop.Child = scene;
            _preview.Children.Add(backdrop);

            IEnumerable<UIElement> CloneShapes()
            {
                yield return new Ellipse { Width = 150, Height = 150, Fill = new SolidColorBrush(Color.FromArgb(0xB0, 0xFF, 0xC8, 0x3C)), HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Top, Margin = new Thickness(-150, -40, 0, 0) };
                yield return new Ellipse { Width = 110, Height = 110, Fill = new SolidColorBrush(Color.FromArgb(0xC0, 0x22, 0xD3, 0xEE)), HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Top, Margin = new Thickness(150, 40, 0, 0) };
            }
        }

        private void BuildIsland()
        {
            Header("Island");
            MainWindow island = App.Instance.Island;
            Section("Island");
            Row("Show the island", "The pill at the top of the screen.", Toggle(!island.UserHidden, on => island.UserHidden = !on));
            Row("Shape", "Island floats under the top edge like an iPhone; Notch hangs from the edge like a MacBook.",
                Chips(new[] { "Island", "Notch" }, island.NotchStyle ? "Notch" : "Island", value => island.SetNotchStyle(value == "Notch")));
            Row("Open on hover", "Open the island when the pointer rests on it, instead of on a click.",
                Toggle(_settings.OpenOnHover, on =>
                {
                    _settings.OpenOnHover = on;
                    _settings.Save();
                    island.RefreshTiles();
                }));
            Row("Show what's playing over apps",
                "While a song or video plays, the island stays as a small pill with the artwork, even over full-screen YouTube, instead of shrinking to a thin line.",
                Toggle(_settings.MediaOverApps, on =>
                {
                    _settings.MediaOverApps = on;
                    _settings.Save();
                }));
            Row("Hide during full-screen apps",
                "Hides the island completely while a game or video is full screen. Off by default, so the island stays with your video.",
                Toggle(_settings.HideInFullscreen, on =>
                {
                    _settings.HideInFullscreen = on;
                    _settings.Save();
                }));
            Row("Thin line over open apps", "When an app fills the top of the screen, the island shrinks to a thin line so it never covers the address bar or tabs. Touch the top edge to bring it back.",
                Toggle(_settings.AutoHide, on =>
                {
                    _settings.AutoHide = on;
                    _settings.Save();
                }));
        }

        private void BuildTaskbar()
        {
            Header("Taskbar");
            Section("Notch Island taskbar");
            Row("Notch Island taskbar",
                "A notch along the bottom of the screen in place of Windows' taskbar: Start, your pinned and open apps, the song playing, " +
                "Wi-Fi, sound, battery, the clock and notifications. Right-click an app to pin it.",
                Toggle(_settings.DockEnabled, on => App.Instance.SetDockEnabled(on)));
            Row("Shape", "Floating is a rounded bar just above the edge; Notch hangs from the bottom edge.",
                Chips(new[] { "Floating", "Notch" }, _settings.TaskbarShape, value =>
                {
                    _settings.TaskbarShape = value;
                    _settings.Save();
                    App.Instance.Dock?.ApplyShape();
                }));
            Row("Auto-hide",
                "Apps get the full screen. The taskbar slides up when you push the pointer to the bottom edge, and slides away when you leave it.",
                Toggle(_settings.TaskbarAutoHide, on => App.Instance.SetTaskbarAutoHide(on)));

            Section("Windows' taskbar");
            Row("Hide the Windows taskbar",
                "Takes Windows' taskbar off the screen. Start still opens with the Windows key. It comes back as it was when you turn this off or close Notch Island.",
                Toggle(_settings.HideTaskbar, on => App.Instance.SetTaskbarHidden(on)));
        }

        // ---------------------------------------------------------------- live wallpaper

        private void BuildWallpaper()
        {
            Header("Wallpaper");
            Section("Live wallpaper");
            Row("Live wallpaper", "Plays a video, GIF or picture behind your desktop icons. Turning it off brings your normal wallpaper back.",
                Toggle(_settings.WallpaperEnabled, on => { App.Instance.SetWallpaper(on); ShowPage("Wallpaper"); }));

            LiveWallpaper playing = App.Instance.Wallpaper;
            if (playing != null)
            {
                var problem = new TextBlock { Foreground = new SolidColorBrush(Color.FromRgb(0xFF, 0x9F, 0x0A)), FontSize = 12.5, TextWrapping = TextWrapping.Wrap, Margin = new Thickness(0, 10, 0, 0) };
                void Refresh()
                {
                    problem.Text = playing.Problem ?? "";
                    problem.Visibility = playing.Problem == null ? Visibility.Collapsed : Visibility.Visible;
                }
                playing.StatusChanged += Refresh;
                problem.Unloaded += (s, e) => playing.StatusChanged -= Refresh;
                Refresh();
                _page.Children.Add(problem);
            }

            var gallery = new WrapPanel();
            foreach (string file in WallpaperLibrary.BuiltIns()) gallery.Children.Add(WallpaperCard(file, false));
            foreach (string file in _settings.Wallpapers) gallery.Children.Add(WallpaperCard(file, true));
            gallery.Children.Add(AddWallpaperCard());
            Block("Choose or add", "Click one to play it. Add your own with +, or drop files here. MP4 (H.264) works best. Right-click one you added to remove it.", gallery);

            Row("Fit", "Fill covers the screen, Fit shows the whole video, Stretch pulls it to the edges.",
                Chips(new[] { "Fill", "Fit", "Stretch" }, _settings.WallpaperFit, value =>
                {
                    _settings.WallpaperFit = value;
                    _settings.Save();
                    App.Instance.Wallpaper?.ApplyOptions();
                }));
            Row("Sound", "Plays the video's own sound.", Toggle(_settings.WallpaperSound, on =>
            {
                _settings.WallpaperSound = on;
                _settings.Save();
                App.Instance.Wallpaper?.ApplyOptions();
            }));

            Section("Battery and speed");
            Row("Pause behind full windows", "Stops the video while a maximised app or game covers the desktop, so it doesn't slow anything down.",
                Toggle(_settings.WallpaperPauseCovered, on => { _settings.WallpaperPauseCovered = on; _settings.Save(); }));
            Row("Pause on battery", "Only plays while the charger is plugged in.",
                Toggle(_settings.WallpaperPauseOnBattery, on => { _settings.WallpaperPauseOnBattery = on; _settings.Save(); }));

            _page.Background = Brushes.Transparent; // so files can be dropped anywhere on the page
            _page.AllowDrop = true;
            _page.Drop -= OnWallpaperDrop;
            _page.Drop += OnWallpaperDrop;
        }

        private FrameworkElement WallpaperCard(string file, bool own)
        {
            bool selected = _settings.WallpaperEnabled && string.Equals(file, _settings.WallpaperPath, StringComparison.OrdinalIgnoreCase);
            var picture = new Border { Width = 156, Height = 88, CornerRadius = new CornerRadius(10), Background = new SolidColorBrush(Color.FromArgb(0x30, 0xFF, 0xFF, 0xFF)) };
            Dispatcher.BeginInvoke(DispatcherPriority.Background, new Action(() =>
            {
                ImageSource thumbnail = WallpaperLibrary.Poster(file) ?? Shell.GetImage(file, 256, false);
                if (thumbnail != null) picture.Background = new ImageBrush(thumbnail) { Stretch = Stretch.UniformToFill };
            }));
            var ring = new Border
            {
                CornerRadius = new CornerRadius(13),
                BorderThickness = new Thickness(2),
                BorderBrush = selected ? Brushes.White : Brushes.Transparent,
                Padding = new Thickness(2),
                Child = picture,
                Cursor = Cursors.Hand
            };
            ring.MouseEnter += (s, e) => { if (!selected) ring.BorderBrush = new SolidColorBrush(Color.FromArgb(0x60, 0xFF, 0xFF, 0xFF)); };
            ring.MouseLeave += (s, e) => { if (!selected) ring.BorderBrush = Brushes.Transparent; };
            ring.MouseLeftButtonUp += (s, e) =>
            {
                e.Handled = true;
                App.Instance.PlayWallpaper(file);
                ShowPageKeepingPlace("Wallpaper");
            };
            if (own) ring.MouseRightButtonUp += (s, e) =>
            {
                e.Handled = true;
                _settings.Wallpapers.RemoveAll(w => string.Equals(w, file, StringComparison.OrdinalIgnoreCase));
                if (string.Equals(_settings.WallpaperPath, file, StringComparison.OrdinalIgnoreCase))
                {
                    _settings.WallpaperPath = null; // falls back to the first built-in one
                    App.Instance.Wallpaper?.Load();
                }
                _settings.Save();
                ShowPageKeepingPlace("Wallpaper");
            };
            var card = new StackPanel { Margin = new Thickness(0, 0, 8, 8) };
            card.Children.Add(ring);
            card.Children.Add(new TextBlock { Text = System.IO.Path.GetFileNameWithoutExtension(file), FontSize = 11.5, Foreground = selected ? Brushes.White : Gray, Margin = new Thickness(5, 4, 0, 0), MaxWidth = 150, TextTrimming = TextTrimming.CharacterEllipsis, HorizontalAlignment = HorizontalAlignment.Left });
            return card;
        }

        private FrameworkElement AddWallpaperCard()
        {
            var tile = new Grid { Width = 156, Height = 88, Background = Brushes.Transparent, Cursor = Cursors.Hand, Margin = new Thickness(4, 4, 12, 8), VerticalAlignment = VerticalAlignment.Top };
            var outline = new Rectangle { RadiusX = 10, RadiusY = 10, Stroke = Brushes.White, StrokeThickness = 1.2, StrokeDashArray = new DoubleCollection { 4, 3 }, Opacity = 0.5 };
            tile.Children.Add(outline);
            var texts = new StackPanel { HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
            Grid plus = Glyphs.Icon(Glyphs.Plus, null, Brushes.White, 18, 1.6);
            texts.Children.Add(plus);
            texts.Children.Add(new TextBlock { Text = "Add video or picture", FontSize = 12, FontWeight = FontWeights.SemiBold, Margin = new Thickness(0, 6, 0, 0) });
            tile.Children.Add(texts);
            tile.MouseEnter += (s, e) => outline.Opacity = 1;
            tile.MouseLeave += (s, e) => outline.Opacity = 0.5;
            tile.MouseLeftButtonUp += (s, e) =>
            {
                e.Handled = true;
                var dialog = new Microsoft.Win32.OpenFileDialog { Title = "Add a live wallpaper", Filter = WallpaperLibrary.OpenFilter, Multiselect = true };
                if (dialog.ShowDialog(this) == true) AddWallpapers(dialog.FileNames);
            };
            return tile;
        }

        private void OnWallpaperDrop(object sender, DragEventArgs e)
        {
            if (_current != "Wallpaper") return;
            if (e.Data.GetData(DataFormats.FileDrop) is string[] files) AddWallpapers(files);
            e.Handled = true;
        }

        private void AddWallpapers(string[] files)
        {
            string last = null;
            foreach (string file in files)
            {
                if (!WallpaperLibrary.IsSupported(file)) continue;
                last = file;
                if (!WallpaperLibrary.IsBuiltIn(file) && !_settings.Wallpapers.Exists(w => string.Equals(w, file, StringComparison.OrdinalIgnoreCase)))
                    _settings.Wallpapers.Add(file);
            }
            if (last == null)
            {
                MessageBox.Show(this, "Notch Island can play videos (MP4, MOV, WMV, MKV...), GIFs and pictures (JPG, PNG).", "Live wallpaper");
                return;
            }
            App.Instance.PlayWallpaper(last);
            ShowPageKeepingPlace("Wallpaper");
        }

        private void ShowPageKeepingPlace(string page)
        {
            double offset = _scroll.VerticalOffset;
            ShowPage(page);
            _scroll.ScrollToVerticalOffset(offset);
        }

        private void BuildWidgets()
        {
            Header("Widgets");
            Section("Day clock");
            Row("Day clock on the desktop",
                "The day, date and time in big spaced letters on your wallpaper. Drag it to move it; scroll on it to resize it; right-click it for more.",
                Toggle(_settings.DayClockEnabled, on => App.Instance.SetDayClock(on)));

            Block("Style", "The lettering of the clock.", Chips(new[] { "Futuristic", "Clean", "Bold", "Elegant", "Mono", "Handwritten" }, _settings.DayClockStyle, value =>
            {
                _settings.DayClockStyle = value;
                ApplyClock();
            }));

            Row("Size", null, Slider(0.5, 2.5, _settings.DayClockScale, Percent, v =>
            {
                _settings.DayClockScale = v;
                ApplyClock(false);
            }));

            // colour: wheel + brightness bar + quick swatches
            var wheel = new ColorWheel(ColorWheel.Parse(_settings.DayClockColor, Colors.White));
            wheel.ColorChanged += c =>
            {
                _settings.DayClockColor = ColorWheel.ToHex(c);
                ApplyClock(false);
                SaveSoon();
            };
            var swatches = new WrapPanel { Margin = new Thickness(0, 10, 0, 0), MaxWidth = 260 };
            string[] quick = { "#FFFFFF", "#111111", "#FF453A", "#FF9F0A", "#FFD60A", "#30D158", "#64D2FF", "#0A84FF", "#BF5AF2", "#FF6FB5" };
            foreach (string hex in quick)
            {
                Color color = ColorWheel.Parse(hex, Colors.White);
                var swatch = new Border { Width = 22, Height = 22, CornerRadius = new CornerRadius(11), Background = new SolidColorBrush(color), BorderBrush = new SolidColorBrush(Color.FromArgb(0x50, 0xFF, 0xFF, 0xFF)), BorderThickness = new Thickness(1), Margin = new Thickness(0, 0, 8, 8), Cursor = Cursors.Hand };
                swatch.MouseLeftButtonUp += (s, e) =>
                {
                    wheel.SetColor(color);
                    _settings.DayClockColor = hex;
                    ApplyClock();
                    e.Handled = true;
                };
                swatches.Children.Add(swatch);
            }
            var colourGrid = new Grid { Margin = new Thickness(0, 12, 0, 14) };
            colourGrid.ColumnDefinitions.Add(new ColumnDefinition());
            colourGrid.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            var colourTexts = Texts("Colour", "Pick anywhere on the wheel. The middle is white; the bar under it goes from black to full brightness.");
            colourTexts.VerticalAlignment = VerticalAlignment.Top;
            colourTexts.Margin = new Thickness(0, 0, 24, 0);
            colourTexts.Children.Add(swatches);
            colourGrid.Children.Add(colourTexts);
            Grid.SetColumn(wheel, 1);
            colourGrid.Children.Add(wheel);
            _page.Children.Add(colourGrid);
            _page.Children.Add(new Rectangle { Height = 1, Fill = Divider });

            Row("Letter spacing", "How far apart the letters of the day are.", Slider(0, 2, _settings.DayClockSpacing, Percent, v =>
            {
                _settings.DayClockSpacing = v;
                ApplyClock(false);
            }));
            Row("Opacity", null, Slider(0.2, 1, _settings.DayClockOpacity, Percent, v =>
            {
                _settings.DayClockOpacity = v;
                ApplyClock(false);
            }));
            Row("Alignment", null, Chips(new[] { "Left", "Center", "Right" }, _settings.DayClockAlign, value =>
            {
                _settings.DayClockAlign = value;
                ApplyClock();
            }));

            Section("What it shows");
            Row("Date", "12 NOVEMBER, 2026.", Toggle(_settings.DayClockShowDate, on => { _settings.DayClockShowDate = on; ApplyClock(); }));
            Row("Time", "- 11:33 AM -", Toggle(_settings.DayClockShowTime, on => { _settings.DayClockShowTime = on; ApplyClock(); }));
            Row("24-hour time", "23:33 instead of 11:33 PM.", Toggle(_settings.DayClock24h, on => { _settings.DayClock24h = on; ApplyClock(); }));
            Row("Capital letters", "THURSDAY instead of Thursday.", Toggle(_settings.DayClockUppercase, on => { _settings.DayClockUppercase = on; ApplyClock(); }));
            Row("Shadow", "A soft shadow so it stays readable on bright wallpapers.", Toggle(_settings.DayClockShadow, on => { _settings.DayClockShadow = on; ApplyClock(); }));
            Row("Position", "Put it back at the top-left of the screen.", new PillButton("Reset position", () =>
            {
                _settings.DayClockLeft = null;
                _settings.DayClockTop = null;
                _settings.Save();
                App.Instance.DayClock?.ResetPosition();
            }));
        }

        private void ApplyClock(bool save = true)
        {
            App.Instance.DayClock?.ApplySettings();
            if (save) _settings.Save();
        }

        private void BuildAbout()
        {
            Header("About");
            var card = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(0, 14, 0, 6) };
            card.Children.Add(new Border
            {
                Width = 64,
                Height = 64,
                CornerRadius = new CornerRadius(16),
                Background = new SolidColorBrush(Color.FromRgb(0x10, 0x10, 0x12)),
                BorderBrush = new SolidColorBrush(Color.FromArgb(0x40, 0xFF, 0xFF, 0xFF)),
                BorderThickness = new Thickness(1),
                Child = new Border { Width = 32, Height = 12, CornerRadius = new CornerRadius(6), Background = Brushes.White, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center }
            });
            var texts = new StackPanel { Margin = new Thickness(16, 0, 0, 0), VerticalAlignment = VerticalAlignment.Center };
            texts.Children.Add(new TextBlock { Text = "Notch Island", FontSize = 20, FontWeight = FontWeights.Bold });
            texts.Children.Add(new TextBlock { Text = "Version " + VersionText(), FontSize = 12.5, Foreground = Gray });
            texts.Children.Add(new TextBlock { Text = "A Dynamic Island and notch taskbar for your Windows laptop.", FontSize = 12.5, Foreground = Gray, Margin = new Thickness(0, 4, 0, 0) });
            card.Children.Add(texts);
            _page.Children.Add(card);

            Section("Close");
            Row("Exit Notch Island", "Closes the island, the taskbar and the day clock, and brings Windows' taskbar back.", new PillButton("Exit", () => App.Instance.ExitApp(), true));
        }

        // ================================================================= helpers

        private static string VersionText()
        {
            try
            {
                Version v = Assembly.GetEntryAssembly()?.GetName().Version;
                if (v != null) return $"{v.Major}.{v.Minor}.{v.Build}";
            }
            catch { }
            return "2.1.0";
        }

        private static Brush Frozen(Color color)
        {
            var brush = new SolidColorBrush(color);
            brush.Freeze();
            return brush;
        }
    }
}
