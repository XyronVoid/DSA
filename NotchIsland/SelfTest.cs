using System;
using System.IO;
using System.Runtime.InteropServices;
using System.Threading.Tasks;
using SD = System.Drawing;

namespace NotchIsland
{
    /// <summary>
    /// Runs only in the build (NotchIsland.exe --selftest): opens everything once, saves pictures of the screen
    /// for checking, then exits. Problems end up in the error log, which fails the build.
    /// </summary>
    internal sealed class SelfTest
    {
        [DllImport("user32.dll")] private static extern IntPtr GetDC(IntPtr hwnd);
        [DllImport("user32.dll")] private static extern int ReleaseDC(IntPtr hwnd, IntPtr hdc);
        [DllImport("gdi32.dll")] private static extern bool BitBlt(IntPtr dest, int x, int y, int w, int h, IntPtr src, int sx, int sy, uint rop);

        private readonly App _app;
        private readonly string _folder = Path.Combine(Settings.Folder, "shots");

        public SelfTest(App app) { _app = app; }

        public async void Run()
        {
            try
            {
                Directory.CreateDirectory(_folder);
                Settings settings = _app.Settings;
                foreach (Services.AppWindow window in Services.AppWindows.List()) Native.ShowWindow(window.Handle, Native.SW_MINIMIZE);
                await Task.Delay(1500);
                Save("01-start");

                _app.SetTaskbarAutoHide(false);
                _app.SetWallpaper(true);
                await Task.Delay(4000);
                using (SD.Bitmap first = Save("02-wallpaper"))
                {
                    await Task.Delay(1500);
                    using SD.Bitmap second = Grab();
                    Log.Write($"Self test: wallpaper problem '{_app.Wallpaper?.Problem ?? "none"}', moving {_app.WallpaperMoving}, changed pixels {Difference(first, second):0.0}%");
                }

                Log.Write(_app.Wallpaper?.Describe());
                for (int v = 0; v <= 3; v++)
                {
                    _app.SetWallpaper(false);
                    LiveWallpaper.TestVariant = v;
                    _app.SetWallpaper(true);
                    await Task.Delay(2500);
                    if (v == 3)
                    {
                        using SD.Graphics g = SD.Graphics.FromHwnd(_app.Wallpaper.TestHost);
                        g.FillRectangle(SD.Brushes.Red, 0, 0, 2000, 2000);
                        await Task.Delay(300);
                    }
                    Save("9" + v + "-variant")?.Dispose();
                    Log.Write("Variant " + v + ": " + _app.Wallpaper.Describe());
                }
                LiveWallpaper.TestVariant = 0;

                int number = 3;
                foreach (string tab in new[] { "Web", "Reminders", "Shelf", "Clipboard", "Widgets", "Controls", "Apps", "Phone", "Sound", "Music" })
                {
                    _app.Island.OpenForTest(tab);
                    await Task.Delay(number == 3 ? 2600 : 1100);
                    Save($"{number++:00}-{tab}")?.Dispose();
                }
                _app.Island.OpenForTest(null);

                settings.ShowInCaptures = true;
                _app.Island.ApplyGlassMode();
                _app.Island.OpenForTest("Apps");
                await Task.Delay(1200);
                Save("19-see-through")?.Dispose();
                settings.ShowInCaptures = false;
                _app.Island.OpenForTest(null);

                settings.TaskbarShape = "Notch";
                _app.Dock?.ApplyShape();
                _app.Island.SetTheme("Glass");
                await Task.Delay(1200);
                Save("20-glass-notch-taskbar")?.Dispose();
                settings.TaskbarShape = "Floating";
                _app.Dock?.ApplyShape();
                _app.Island.SetTheme("Clear glass");

                string picture = Path.Combine(_folder, "test-picture.png");
                using (var bitmap = new SD.Bitmap(640, 360))
                {
                    using (SD.Graphics g = SD.Graphics.FromImage(bitmap)) g.Clear(SD.Color.White);
                    bitmap.Save(picture);
                    bitmap.Save(Path.ChangeExtension(picture, ".gif"), SD.Imaging.ImageFormat.Gif);
                }
                _app.PlayWallpaper(Path.ChangeExtension(picture, ".gif"));
                await Task.Delay(800);
                _app.PlayWallpaper(picture);
                await Task.Delay(1500);
                Save("21-white-picture")?.Dispose();

                _app.PlayWallpaper(WallpaperLibrary.BuiltIns()[1]);
                _app.ShowSettings("Wallpaper");
                await Task.Delay(3000);
                Save("22-settings")?.Dispose();
                _app.CloseSettings();

                _app.SetWallpaper(false);
                await Task.Delay(1500);
                Save("23-wallpaper-off")?.Dispose();
                File.Delete(picture);
                File.Delete(Path.ChangeExtension(picture, ".gif"));
            }
            catch (Exception ex) { Log.Write(ex); }
            _app.ExitApp();
        }

        private SD.Bitmap Save(string name)
        {
            SD.Bitmap bitmap = Grab();
            bitmap.Save(Path.Combine(_folder, name + ".png"));
            return bitmap;
        }

        private static SD.Bitmap Grab()
        {
            SD.Rectangle screen = System.Windows.Forms.Screen.PrimaryScreen.Bounds;
            var bitmap = new SD.Bitmap(screen.Width, screen.Height);
            using SD.Graphics g = SD.Graphics.FromImage(bitmap);
            IntPtr source = GetDC(IntPtr.Zero), target = g.GetHdc();
            BitBlt(target, 0, 0, screen.Width, screen.Height, source, 0, 0, 0x00CC0020 | 0x40000000); // with see-through windows
            g.ReleaseHdc(target);
            ReleaseDC(IntPtr.Zero, source);
            if (!App.Instance.Settings.ShowInCaptures)
            {
                // Blurred glass is left out of screen copies: draw those windows on top ourselves.
                Draw(bitmap, App.Instance.Island);
                Draw(bitmap, App.Instance.Dock);
            }
            return bitmap;
        }

        private static void Draw(SD.Bitmap target, System.Windows.Window window)
        {
            if (window == null || !window.IsVisible) return;
            var render = new System.Windows.Media.Imaging.RenderTargetBitmap((int)window.ActualWidth, (int)window.ActualHeight, 96, 96, System.Windows.Media.PixelFormats.Pbgra32);
            render.Render(window);
            var encoder = new System.Windows.Media.Imaging.PngBitmapEncoder();
            encoder.Frames.Add(System.Windows.Media.Imaging.BitmapFrame.Create(render));
            using var stream = new MemoryStream();
            encoder.Save(stream);
            using var picture = new SD.Bitmap(stream);
            using SD.Graphics g = SD.Graphics.FromImage(target);
            g.DrawImage(picture, (int)window.Left, (int)window.Top, picture.Width, picture.Height);
        }

        private static double Difference(SD.Bitmap a, SD.Bitmap b)
        {
            int changed = 0, total = 0;
            for (int y = 100; y < a.Height - 120; y += 12)
                for (int x = 10; x < a.Width - 10; x += 12, total++)
                {
                    SD.Color p = a.GetPixel(x, y), q = b.GetPixel(x, y);
                    if (Math.Abs(p.R - q.R) + Math.Abs(p.G - q.G) + Math.Abs(p.B - q.B) > 6) changed++;
                }
            return 100.0 * changed / Math.Max(1, total);
        }
    }
}
