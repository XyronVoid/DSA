using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Net.Http;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Windows.Shapes;
using System.Windows.Threading;
using NotchIsland.Services;

namespace NotchIsland
{
    /// <summary>The Web, Apps, Phone and Sound tabs of the open island.</summary>
    public partial class MainWindow
    {
        private static readonly Brush TileBrush = Frozen(Color.FromArgb(0x30, 0x9C, 0xB8, 0xFF));
        private static readonly Brush TileHover = Frozen(Color.FromArgb(0x4C, 0x9C, 0xB8, 0xFF));
        private static readonly Brush SoftText = Frozen(Color.FromArgb(0xC8, 0xFF, 0xFF, 0xFF));
        private const int AppSlots = 6;
        private const int MaxSites = 12;

        // ---------------------------------------------------------------- shared pieces

        private static Border HoverTile(UIElement child, Brush normal, Brush hover, double radius, Action click)
        {
            var tile = new Border { CornerRadius = new CornerRadius(radius), Background = normal, Cursor = Cursors.Hand, Child = child };
            tile.MouseEnter += (s, e) => tile.Background = hover;
            tile.MouseLeave += (s, e) => tile.Background = normal;
            tile.MouseLeftButtonUp += (s, e) =>
            {
                e.Handled = true;
                try { click(); } catch (Exception ex) { Log.Write(ex); }
            };
            return tile;
        }

        /// <summary>A dashed "+" tile, like an empty slot.</summary>
        private static Grid DashedTile(UIElement child, double radius, Action click)
        {
            var outline = new Rectangle { RadiusX = radius, RadiusY = radius, Stroke = SoftText, StrokeThickness = 1.1, StrokeDashArray = new DoubleCollection { 4, 3 }, Opacity = 0.7 };
            var tile = new Grid { Background = Brushes.Transparent, Cursor = Cursors.Hand };
            tile.Children.Add(outline);
            tile.Children.Add(child);
            tile.MouseEnter += (s, e) => outline.Opacity = 1;
            tile.MouseLeave += (s, e) => outline.Opacity = 0.7;
            tile.MouseLeftButtonUp += (s, e) =>
            {
                e.Handled = true;
                try { click(); } catch (Exception ex) { Log.Write(ex); }
            };
            return tile;
        }

        private static TextBlock Label(string text, double size, bool bold, Brush brush = null) => new TextBlock
        {
            Text = text,
            FontSize = size,
            FontWeight = bold ? FontWeights.SemiBold : FontWeights.Normal,
            Foreground = brush ?? Brushes.White,
            TextTrimming = TextTrimming.CharacterEllipsis
        };

        private void After(int milliseconds, Action action)
        {
            DispatcherTimer timer = null;
            timer = MakeTimer(milliseconds, () => { timer.Stop(); action(); });
            timer.Start();
        }

        /// <summary>Used by the build's self test. Null closes the island.</summary>
        internal void OpenForTest(string tab)
        {
            SetExpanded(tab != null);
            _leaveTimer.Stop();
            if (tab != null) SelectTab((Tab)Enum.Parse(typeof(Tab), tab));
            UpdateVisual();
        }

        // ---------------------------------------------------------------- web

        private static readonly Dictionary<string, ImageSource> SiteIcons = new Dictionary<string, ImageSource>();
        private static readonly HttpClient Http = new HttpClient { Timeout = TimeSpan.FromSeconds(8), MaxResponseContentBufferSize = 512 * 1024 };

        private static readonly (string Top, string Bottom)[] SiteColors =
        {
            ("#8C8A2C8C", "#8C2B2E8F"), ("#8C0E7C66", "#8C143B78"), ("#8C2563C9", "#8C2A2A8C"), ("#8CB0502E", "#8C6A2470"), ("#8C6B3FC4", "#8C2A3C96")
        };

        private void RefreshWeb()
        {
            WebList.Children.Clear();
            foreach (SiteItem site in _settings.Sites) WebList.Children.Add(MakeSiteTile(site));
            if (_settings.Sites.Count < MaxSites)
            {
                var row = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center, IsHitTestVisible = false };
                Grid plus = Glyphs.Icon(Glyphs.Plus, null, Brushes.White, 13, 1.7);
                plus.VerticalAlignment = VerticalAlignment.Center;
                row.Children.Add(plus);
                TextBlock text = Label("Add a site", 12, true);
                text.Margin = new Thickness(8, 0, 0, 1);
                row.Children.Add(text);
                Grid add = DashedTile(row, 14, ShowSiteInput);
                add.Height = 48;
                add.Margin = new Thickness(3);
                WebList.Children.Add(add);
            }
            WebHint.Text = "Add a site: any page, signed in, one click away.";
        }

        private FrameworkElement MakeSiteTile(SiteItem site)
        {
            string host = HostOf(site.Url);
            var iconHost = new Border { Width = 32, Height = 32, CornerRadius = new CornerRadius(9), Background = new SolidColorBrush(Color.FromArgb(0x70, 0x0A, 0x0A, 0x14)), VerticalAlignment = VerticalAlignment.Center };
            TextBlock letter = Label(site.Name.Length > 0 ? site.Name.Substring(0, 1).ToUpperInvariant() : "?", 15, true);
            letter.HorizontalAlignment = HorizontalAlignment.Center;
            letter.VerticalAlignment = VerticalAlignment.Center;
            iconHost.Child = letter;
            LoadSiteIcon(host, icon =>
            {
                var image = new Image { Source = icon, Width = 20, Height = 20, Stretch = Stretch.Uniform };
                RenderOptions.SetBitmapScalingMode(image, BitmapScalingMode.HighQuality);
                iconHost.Child = image;
            });

            var texts = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(9, 0, 0, 0) };
            texts.Children.Add(Label(site.Name, 12, true));
            texts.Children.Add(Label(host, 10.5, false, SoftText));
            var row = new Grid { Margin = new Thickness(8, 0, 8, 0), IsHitTestVisible = false };
            row.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
            row.ColumnDefinitions.Add(new ColumnDefinition());
            row.Children.Add(iconHost);
            Grid.SetColumn(texts, 1);
            row.Children.Add(texts);

            int hash = 0;
            foreach (char c in host) hash = hash * 31 + c;
            (string top, string bottom) = SiteColors[(hash & 0x7FFFFFFF) % SiteColors.Length];
            Brush Shade(byte extra)
            {
                Color a = (Color)ColorConverter.ConvertFromString(top), b = (Color)ColorConverter.ConvertFromString(bottom);
                a.A += extra;
                b.A += extra;
                var brush = new LinearGradientBrush(a, b, 0);
                brush.Freeze();
                return brush;
            }
            Border tile = HoverTile(row, Shade(0), Shade(0x40), 14, () =>
            {
                SetExpanded(false);
                Shell.Open(site.Url);
            });
            tile.Height = 48;
            tile.Margin = new Thickness(3);
            tile.ToolTip = "Right-click to remove";
            tile.MouseRightButtonUp += (s, e) =>
            {
                e.Handled = true;
                _settings.Sites.Remove(site);
                _settings.Save();
                RefreshWeb();
            };
            return tile;
        }

        private void ShowSiteInput()
        {
            WebScroll.Visibility = Visibility.Collapsed;
            WebHint.Visibility = Visibility.Collapsed;
            WebAdd.Visibility = Visibility.Visible;
            WebInput.Text = "";
            WebError.Text = "Type an address, then press Enter. Esc cancels.";
            EnableKeyboard(WebInput);
        }

        private void HideSiteInput()
        {
            WebAdd.Visibility = Visibility.Collapsed;
            WebScroll.Visibility = Visibility.Visible;
            WebHint.Visibility = Visibility.Visible;
        }

        private void WebInput_KeyDown(object sender, KeyEventArgs e)
        {
            if (e.Key == Key.Escape)
            {
                HideSiteInput();
                DisableKeyboard();
                e.Handled = true;
            }
            else if (e.Key == Key.Enter)
            {
                AddSite();
                e.Handled = true;
            }
        }

        private void WebAdd_Click(object sender, RoutedEventArgs e) => AddSite();

        private void AddSite()
        {
            SiteItem site = SiteItem.FromText(WebInput.Text);
            if (site == null)
            {
                WebError.Text = "That doesn't look like a web address. Try something like github.com";
                return;
            }
            if (!_settings.Sites.Any(s => string.Equals(s.Url, site.Url, StringComparison.OrdinalIgnoreCase)))
            {
                _settings.Sites.Add(site);
                _settings.Save();
            }
            HideSiteInput();
            DisableKeyboard();
            RefreshWeb();
        }

        private static string HostOf(string url)
        {
            return Uri.TryCreate(url, UriKind.Absolute, out Uri uri)
                ? (uri.Host.StartsWith("www.", StringComparison.OrdinalIgnoreCase) ? uri.Host.Substring(4) : uri.Host)
                : url;
        }

        /// <summary>The site's own icon, from the site itself. Kept on disk; the first letter shows until (or unless) it arrives.</summary>
        private async void LoadSiteIcon(string host, Action<ImageSource> done)
        {
            try
            {
                if (SiteIcons.TryGetValue(host, out ImageSource known))
                {
                    if (known != null) done(known);
                    return;
                }
                string folder = System.IO.Path.Combine(Settings.Folder, "sites");
                string file = System.IO.Path.Combine(folder, string.Concat(host.Select(c => char.IsLetterOrDigit(c) || c == '.' || c == '-' ? c : '_')) + ".ico");
                byte[] bytes = await Task.Run(async () =>
                {
                    if (File.Exists(file)) return File.ReadAllBytes(file);
                    byte[] fetched = await Http.GetByteArrayAsync("https://" + host + "/favicon.ico").ConfigureAwait(false);
                    Directory.CreateDirectory(folder);
                    File.WriteAllBytes(file, fetched);
                    return fetched;
                });
                BitmapDecoder decoder = BitmapDecoder.Create(new MemoryStream(bytes), BitmapCreateOptions.None, BitmapCacheOption.OnLoad);
                BitmapSource icon = decoder.Frames.OrderByDescending(f => f.PixelWidth).First();
                icon.Freeze();
                SiteIcons[host] = icon;
                done(icon);
            }
            catch
            {
                SiteIcons[host] = null; // offline, or the site has no icon there: the letter stays
            }
        }

        // ---------------------------------------------------------------- apps and capture

        private void RefreshApps()
        {
            if (CaptureRow.Children.Count == 0)
            {
                CaptureRow.Children.Add(CaptureButton("Screenshot", Glyphs.Camera, Brushes.White, () => Native.Press(Native.VK_LWIN, 0x2C)));
                CaptureRow.Children.Add(CaptureButton("Snip", Glyphs.Scissors, Brushes.White, () => Native.Press(Native.VK_LWIN, 0x10, 0x53)));
                CaptureRow.Children.Add(CaptureButton("Record", null, Frozen(Color.FromRgb(0xFF, 0x6B, 0x70)), () =>
                {
                    // Windows 11's Snipping Tool records any part of the screen; Windows 10 only has the Game Bar recorder.
                    if (Environment.OSVersion.Version.Build >= 22621) Native.Press(Native.VK_LWIN, 0x10, 0x52);
                    else Native.Press(Native.VK_LWIN, 0x12, 0x52);
                }));
            }

            AppList.Children.Clear();
            List<string> apps = _settings.AppShortcuts;
            for (int i = 0; i < AppSlots; i++)
                AppList.Children.Add(i < apps.Count ? MakeAppSlot(apps[i]) : MakeEmptySlot());
        }

        private Border CaptureButton(string text, string glyph, Brush brush, Action action)
        {
            var row = new StackPanel { Orientation = Orientation.Horizontal, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center, IsHitTestVisible = false };
            FrameworkElement icon = glyph != null ? Glyphs.Icon(glyph, null, brush, 16, 1.5) : new Ellipse { Width = 12, Height = 12, Fill = brush };
            icon.VerticalAlignment = VerticalAlignment.Center;
            row.Children.Add(icon);
            TextBlock label = Label(text, 12.5, true);
            label.Margin = new Thickness(7, 0, 0, 1);
            row.Children.Add(label);
            Border button = HoverTile(row, TileBrush, TileHover, 15, () =>
            {
                SetExpanded(false);          // get the island out of the picture first
                After(550, action);
            });
            button.Height = 42;
            button.Margin = new Thickness(3, 0, 3, 0);
            return button;
        }

        private static StackPanel Slot(UIElement box, string name)
        {
            var slot = new StackPanel { Margin = new Thickness(0, 0, 0, 0) };
            slot.Children.Add(box);
            TextBlock label = Label(name, 11, true, SoftText);
            label.HorizontalAlignment = HorizontalAlignment.Center;
            label.MaxWidth = 66;
            label.Margin = new Thickness(0, 5, 0, 0);
            slot.Children.Add(label);
            return slot;
        }

        private StackPanel MakeAppSlot(string path)
        {
            var image = new Image { Source = Shell.GetImage(path, 64, true), Width = 30, Height = 30, IsHitTestVisible = false };
            RenderOptions.SetBitmapScalingMode(image, BitmapScalingMode.HighQuality);
            string name = path.EndsWith(".exe", StringComparison.OrdinalIgnoreCase) ? Shell.FriendlyName(path) : System.IO.Path.GetFileNameWithoutExtension(path);
            Border box = HoverTile(image, TileBrush, TileHover, 14, () =>
            {
                SetExpanded(false);
                Shell.Open(path);
            });
            box.Width = box.Height = 50;
            box.ToolTip = name + "\nRight-click to remove";
            box.MouseRightButtonUp += (s, e) =>
            {
                e.Handled = true;
                _settings.AppShortcuts.Remove(path);
                _settings.Save();
                RefreshApps();
            };
            return Slot(box, name);
        }

        private StackPanel MakeEmptySlot()
        {
            Grid plus = Glyphs.Icon(Glyphs.Plus, null, Brushes.White, 14, 1.6);
            plus.HorizontalAlignment = HorizontalAlignment.Center;
            plus.VerticalAlignment = VerticalAlignment.Center;
            Grid box = DashedTile(plus, 14, AddAppShortcut);
            box.Width = box.Height = 50;
            return Slot(box, "Add");
        }

        private void AddAppShortcut()
        {
            SetExpanded(false);
            var dialog = new Microsoft.Win32.OpenFileDialog
            {
                Title = "Pick an app for the island",
                Filter = "Apps and shortcuts|*.exe;*.lnk;*.url|All files|*.*",
                DereferenceLinks = false,
                InitialDirectory = System.IO.Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.CommonStartMenu), "Programs")
            };
            if (dialog.ShowDialog() != true) return;
            if (!_settings.AppShortcuts.Contains(dialog.FileName, StringComparer.OrdinalIgnoreCase) && _settings.AppShortcuts.Count < AppSlots)
            {
                _settings.AppShortcuts.Add(dialog.FileName);
                _settings.Save();
            }
            RefreshApps();
        }

        // ---------------------------------------------------------------- phone

        private void RefreshPhone()
        {
            if (PhoneList.Children.Count > 0) return;
            PhoneList.Children.Add(LinkCard("Phone Link", "Calls, messages and photos", Glyphs.Phone, "ms-phone:"));
            PhoneList.Children.Add(LinkCard("Send a file", "By Bluetooth", Glyphs.Shelf, "fsquirt.exe"));
            PhoneList.Children.Add(LinkCard("Mobile hotspot", "Share this PC's internet", Glyphs.Wifi, "ms-settings:network-mobilehotspot"));
            PhoneList.Children.Add(LinkCard("Nearby sharing", "Send to PCs around you", Glyphs.Globe, "ms-settings:crossdevice"));
        }

        private Border LinkCard(string title, string text, string glyph, string target)
        {
            var row = new StackPanel { Orientation = Orientation.Horizontal, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(13, 0, 8, 0), IsHitTestVisible = false };
            Grid icon = Glyphs.Icon(glyph, null, Brushes.White, 20, 1.4);
            icon.VerticalAlignment = VerticalAlignment.Center;
            row.Children.Add(icon);
            var texts = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(12, 0, 0, 0) };
            texts.Children.Add(Label(title, 13, true));
            texts.Children.Add(Label(text, 11, false, SoftText));
            row.Children.Add(texts);
            Border card = HoverTile(row, TileBrush, TileHover, 16, () =>
            {
                SetExpanded(false);
                Shell.Open(target);
            });
            card.Margin = new Thickness(3);
            return card;
        }

        // ---------------------------------------------------------------- sound output

        private async void RefreshSound()
        {
            try
            {
                List<AudioOutput> outputs = await Task.Run(AudioOutputs.List);
                SoundList.Children.Clear();
                SoundEmpty.Visibility = outputs.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
                foreach (AudioOutput output in outputs)
                {
                    var row = new Grid { Margin = new Thickness(12, 0, 12, 0), IsHitTestVisible = false };
                    Grid icon = Glyphs.Icon(output.IsHeadphones ? Glyphs.Headphones : Glyphs.SpeakerWaves, output.IsHeadphones ? null : Glyphs.Speaker, Brushes.White, 16, 1.5);
                    icon.HorizontalAlignment = HorizontalAlignment.Left;
                    row.Children.Add(icon);
                    TextBlock name = Label(output.Name, 12.5, true);
                    name.VerticalAlignment = VerticalAlignment.Center;
                    name.Margin = new Thickness(28, 0, 70, 1);
                    row.Children.Add(name);
                    if (output.IsDefault)
                    {
                        TextBlock on = Label("Playing", 11, true, GreenBrush);
                        on.HorizontalAlignment = HorizontalAlignment.Right;
                        on.VerticalAlignment = VerticalAlignment.Center;
                        row.Children.Add(on);
                    }
                    string id = output.Id;
                    Border tile = HoverTile(row, output.IsDefault ? TileHover : TileBrush, TileHover, 12, async () =>
                    {
                        await Task.Run(() => AudioOutputs.Use(id));
                        RefreshSound();
                    });
                    tile.Height = 34;
                    tile.Margin = new Thickness(0, 0, 0, 5);
                    SoundList.Children.Add(tile);
                }
            }
            catch (Exception ex) { Log.Write(ex); }
        }

        private void SoundConnect_Click(object sender, RoutedEventArgs e)
        {
            SetExpanded(false);
            Shell.Open("ms-settings:bluetooth");
        }
    }
}
