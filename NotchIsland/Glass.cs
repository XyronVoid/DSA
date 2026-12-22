using System;
using System.Runtime.InteropServices;
using System.Windows;
using System.Windows.Media;
using System.Windows.Media.Imaging;

namespace NotchIsland
{
    /// <summary>
    /// Takes a small, fast picture of the screen behind a window, which is then blurred to make "liquid glass".
    /// The island and dock are left out of screen copies (Native.HideFromCapture), so the glass never sees itself.
    /// </summary>
    internal sealed class ScreenSampler : IDisposable
    {
        [StructLayout(LayoutKind.Sequential)]
        private struct BITMAPINFOHEADER
        {
            public int biSize;
            public int biWidth;
            public int biHeight;
            public short biPlanes;
            public short biBitCount;
            public int biCompression;
            public int biSizeImage;
            public int biXPelsPerMeter;
            public int biYPelsPerMeter;
            public int biClrUsed;
            public int biClrImportant;
        }

        [StructLayout(LayoutKind.Sequential)]
        private struct BITMAPINFO
        {
            public BITMAPINFOHEADER bmiHeader;
            public int bmiColors;
        }

        [DllImport("user32.dll")] private static extern IntPtr GetDC(IntPtr hwnd);
        [DllImport("user32.dll")] private static extern int ReleaseDC(IntPtr hwnd, IntPtr hdc);
        [DllImport("gdi32.dll")] private static extern IntPtr CreateCompatibleDC(IntPtr hdc);
        [DllImport("gdi32.dll")] private static extern bool DeleteDC(IntPtr hdc);
        [DllImport("gdi32.dll")] private static extern IntPtr SelectObject(IntPtr hdc, IntPtr obj);
        [DllImport("gdi32.dll")] private static extern bool DeleteObject(IntPtr obj);
        [DllImport("gdi32.dll")] private static extern IntPtr CreateDIBSection(IntPtr hdc, ref BITMAPINFO bmi, uint usage, out IntPtr bits, IntPtr section, uint offset);
        [DllImport("gdi32.dll")] private static extern bool StretchBlt(IntPtr dest, int x, int y, int w, int h, IntPtr src, int sx, int sy, int sw, int sh, uint rop);
        [DllImport("gdi32.dll")] private static extern int SetStretchBltMode(IntPtr hdc, int mode);
        [DllImport("gdi32.dll")] private static extern bool SetBrushOrgEx(IntPtr hdc, int x, int y, IntPtr previous);
        [DllImport("gdi32.dll")] private static extern bool GdiFlush();

        private const uint SRCCOPY = 0x00CC0020;
        private const int HALFTONE = 4;

        private IntPtr _memDC;
        private IntPtr _dib;
        private IntPtr _oldBitmap;
        private IntPtr _bits;
        private int _width;
        private int _height;
        private byte[] _buffer;
        private long _lastHash;
        private volatile bool _capturing;
        private bool _disposed;

        public WriteableBitmap Bitmap { get; private set; }

        /// <summary>
        /// How much of the glass picture to show over black. Bright pages behind the glass are dimmed,
        /// so the white icons and text on it stay readable.
        /// </summary>
        public double Exposure { get; private set; } = 1;

        /// <summary>Blur done on the CPU on the tiny captured picture (in captured pixels). Much cheaper than a GPU blur effect
        /// on a see-through window, which made everything lag.</summary>
        public int BlurRadius { get; set; } = 3;

        /// <summary>Copies a screen rectangle (in real pixels), shrunk by <paramref name="factor"/>. Returns true when the picture changed.</summary>
        public bool Capture(int x, int y, int width, int height, int factor)
        {
            if (width <= 0 || height <= 0 || _capturing) return false;
            bool changed = Grab(x, y, width, height, factor);
            if (changed) Publish();
            return changed;
        }

        /// <summary>
        /// Same as <see cref="Capture"/>, but copies and blurs on a background thread: reading the screen can take
        /// a whole frame or more, which made the island stutter. <paramref name="done"/> runs on the window's thread.
        /// </summary>
        public void CaptureAsync(System.Windows.Threading.Dispatcher dispatcher, int x, int y, int width, int height, int factor, Action<bool> done)
        {
            if (width <= 0 || height <= 0 || _capturing || _disposed) return;
            _capturing = true;
            System.Threading.Tasks.Task.Run(() =>
            {
                bool changed = false;
                try { changed = Grab(x, y, width, height, factor); }
                catch (Exception ex) { Log.Write(ex); }
                dispatcher.BeginInvoke(new Action(() =>
                {
                    _capturing = false;
                    if (_disposed) { Free(); return; }
                    try
                    {
                        if (changed) Publish();
                        if (Bitmap != null) done(changed);
                    }
                    catch (Exception ex) { Log.Write(ex); }
                }));
            });
        }

        /// <summary>Shows the captured picture. Only on the window's thread.</summary>
        private void Publish()
        {
            if (Bitmap == null || Bitmap.PixelWidth != _width || Bitmap.PixelHeight != _height)
                Bitmap = new WriteableBitmap(_width, _height, 96, 96, PixelFormats.Bgr32, null);
            Bitmap.WritePixels(new Int32Rect(0, 0, _width, _height), _buffer, _width * 4, 0);
        }

        private bool Grab(int x, int y, int width, int height, int factor)
        {
            int w = Math.Max(1, width / factor);
            int h = Math.Max(1, height / factor);
            if (w != _width || h != _height || _memDC == IntPtr.Zero) Allocate(w, h);

            IntPtr screen = GetDC(IntPtr.Zero);
            try
            {
                SetStretchBltMode(_memDC, HALFTONE);
                SetBrushOrgEx(_memDC, 0, 0, IntPtr.Zero);
                StretchBlt(_memDC, 0, 0, w, h, screen, x, y, width, height, SRCCOPY);
            }
            finally
            {
                ReleaseDC(IntPtr.Zero, screen);
            }
            GdiFlush();

            int length = w * h * 4;
            Marshal.Copy(_bits, _buffer, 0, length);

            long hash = 1469598103934665603L;
            for (int i = 0; i < length; i += 12)
            {
                hash ^= _buffer[i];
                hash *= 1099511628211L;
            }
            bool changed = hash != _lastHash;
            _lastHash = hash;

            if (changed)
            {
                long light = 0;
                int samples = 0;
                for (int i = 0; i + 2 < length; i += 28, samples++) light += _buffer[i] * 29 + _buffer[i + 1] * 150 + _buffer[i + 2] * 77;
                double average = samples > 0 ? light / 256.0 / samples : 0;
                Exposure = average <= 105 ? 1 : 1 - Math.Min(0.62, (average - 105) / 150 * 0.62);
                BoxBlur.Apply(_buffer, w, h, BlurRadius, 2);
            }
            return changed;
        }

        private void Allocate(int w, int h)
        {
            Free();
            _width = w;
            _height = h;
            _memDC = CreateCompatibleDC(IntPtr.Zero);
            var info = new BITMAPINFO
            {
                bmiHeader = new BITMAPINFOHEADER
                {
                    biSize = Marshal.SizeOf<BITMAPINFOHEADER>(),
                    biWidth = w,
                    biHeight = -h, // top-down rows
                    biPlanes = 1,
                    biBitCount = 32,
                    biCompression = 0
                }
            };
            _dib = CreateDIBSection(_memDC, ref info, 0, out _bits, IntPtr.Zero, 0);
            _oldBitmap = SelectObject(_memDC, _dib);
            _buffer = new byte[w * h * 4];
            _lastHash = 0;
        }

        private void Free()
        {
            if (_memDC != IntPtr.Zero)
            {
                SelectObject(_memDC, _oldBitmap);
                DeleteObject(_dib);
                DeleteDC(_memDC);
            }
            _memDC = IntPtr.Zero;
            _dib = IntPtr.Zero;
            _bits = IntPtr.Zero;
        }

        public void Dispose()
        {
            _disposed = true;
            if (!_capturing) Free(); // otherwise the running capture cleans up when it finishes
        }
    }

    /// <summary>Fast box blur on a small BGRA picture (two passes look like a soft Gaussian).</summary>
    internal static class BoxBlur
    {
        [ThreadStatic] private static byte[] _scratch;

        public static void Apply(byte[] pixels, int w, int h, int radius, int passes)
        {
            if (radius < 1 || w < 2 || h < 2) return;
            int length = w * h * 4;
            if (_scratch == null || _scratch.Length < length) _scratch = new byte[length];
            for (int p = 0; p < passes; p++)
            {
                Horizontal(pixels, _scratch, w, h, radius);
                Vertical(_scratch, pixels, w, h, radius);
            }
        }

        private static void Horizontal(byte[] src, byte[] dst, int w, int h, int r)
        {
            int div = 2 * r + 1;
            for (int y = 0; y < h; y++)
            {
                int row = y * w * 4;
                for (int c = 0; c < 4; c++)
                {
                    int sum = 0;
                    for (int i = -r; i <= r; i++) sum += src[row + Math.Max(0, Math.Min(w - 1, i)) * 4 + c];
                    for (int x = 0; x < w; x++)
                    {
                        dst[row + x * 4 + c] = (byte)(sum / div);
                        int add = Math.Min(x + r + 1, w - 1);
                        int remove = Math.Max(x - r, 0);
                        sum += src[row + add * 4 + c] - src[row + remove * 4 + c];
                    }
                }
            }
        }

        private static void Vertical(byte[] src, byte[] dst, int w, int h, int r)
        {
            int div = 2 * r + 1;
            int stride = w * 4;
            for (int x = 0; x < w; x++)
            {
                for (int c = 0; c < 4; c++)
                {
                    int column = x * 4 + c;
                    int sum = 0;
                    for (int i = -r; i <= r; i++) sum += src[Math.Max(0, Math.Min(h - 1, i)) * stride + column];
                    for (int y = 0; y < h; y++)
                    {
                        dst[y * stride + column] = (byte)(sum / div);
                        int add = Math.Min(y + r + 1, h - 1);
                        int remove = Math.Max(y - r, 0);
                        sum += src[add * stride + column] - src[remove * stride + column];
                    }
                }
            }
        }

        /// <summary>A tiny, pre-blurred copy of a picture (for the album-art glow), so no live blur effect is needed.</summary>
        public static BitmapSource SoftCopy(BitmapSource source, int size, int radius)
        {
            try
            {
                if (source == null || source.PixelWidth < 1 || source.PixelHeight < 1) return null;
                var converted = new FormatConvertedBitmap(source, PixelFormats.Bgra32, null, 0);
                var scaled = new TransformedBitmap(converted, new ScaleTransform((double)size / converted.PixelWidth, (double)size / converted.PixelHeight));
                int w = scaled.PixelWidth, h = scaled.PixelHeight;
                var pixels = new byte[w * h * 4];
                scaled.CopyPixels(pixels, w * 4, 0);
                Apply(pixels, w, h, radius, 2);
                BitmapSource result = BitmapSource.Create(w, h, 96, 96, PixelFormats.Bgra32, null, pixels, w * 4);
                result.Freeze();
                return result;
            }
            catch (Exception ex)
            {
                Log.Write(ex);
                return null;
            }
        }
    }

    /// <summary>The island's looks.</summary>
    /// <summary>
    /// Island / taskbar surfaces, the same list as NotchPixel's Appearance page.
    /// Glass, Acrylic and Candy glass read the screen behind them and blur it.
    /// </summary>
    public sealed class IslandTheme
    {
        public string Name { get; private set; }
        public string Hint { get; private set; }
        public Brush Background { get; private set; }
        public Brush Card { get; private set; }
        public Brush DockFill { get; private set; }
        public bool Glass { get; private set; }
        public bool Shine { get; private set; }
        public bool Rim { get; private set; }
        /// <summary>A crisp white outline instead of a faint one.</summary>
        public bool BrightRim { get; private set; }
        public double Blur { get; private set; } = 16;

        private IslandTheme() { }

        private static readonly Brush DarkCard = Solid(0xFF, 0x1F, 0x1F, 0x23);
        private static readonly Brush FrostCard = Solid(0x24, 0xFF, 0xFF, 0xFF);

        public static readonly IslandTheme[] All =
        {
            new IslandTheme { Name = "Clear glass", Hint = "Almost see-through, with a thin bright edge. Best on a live wallpaper.", Background = Gradient("#1A0A1028", "#400A1028"), Card = Solid(0x26, 0x9C, 0xB8, 0xFF), DockFill = Gradient("#380C1226", "#560C1226"), Glass = true, Rim = true, BrightRim = true, Blur = 5 },
            new IslandTheme { Name = "Black", Hint = "Soft black with a thin edge.", Background = Solid(0xFF, 0x0D, 0x0D, 0x0F), Card = DarkCard, DockFill = Solid(0xF4, 0x0D, 0x0D, 0x0F), Rim = true },
            new IslandTheme { Name = "Pure black", Hint = "True black for OLED screens: the pixels stay off.", Background = Solid(0xFF, 0, 0, 0), Card = Solid(0xFF, 0x1A, 0x1A, 0x1C), DockFill = Solid(0xFF, 0, 0, 0) },
            new IslandTheme { Name = "Graphite", Hint = "A lighter, brushed black.", Background = Gradient("#46464C", "#1F1F23"), Card = FrostCard, DockFill = Gradient("#F0313136", "#F01B1B1F"), Shine = true, Rim = true },
            new IslandTheme { Name = "Glass", Hint = "Liquid glass: bends and softly blurs what's behind it.", Background = Solid(0x5A, 0x0E, 0x12, 0x1A), Card = Solid(0x22, 0xFF, 0xFF, 0xFF), DockFill = Solid(0x78, 0x0E, 0x12, 0x1A), Glass = true, Shine = true, Rim = true, Blur = 14 },
            new IslandTheme { Name = "Acrylic", Hint = "The desktop shows through, heavily blurred, like Windows 11 menus.", Background = Solid(0xA6, 0x1E, 0x1E, 0x24), Card = Solid(0x1C, 0xFF, 0xFF, 0xFF), DockFill = Solid(0xB4, 0x1E, 0x1E, 0x24), Glass = true, Rim = true, Blur = 34 },
            new IslandTheme { Name = "Rosé", Hint = "Deep rosé with a soft shine.", Background = Gradient("#9A3D93", "#561B62"), Card = FrostCard, DockFill = Gradient("#F09A3D93", "#F0561B62"), Shine = true, Rim = true },
            new IslandTheme { Name = "Lavender", Hint = "Electric lavender blue.", Background = Gradient("#5458EA", "#2A2398"), Card = FrostCard, DockFill = Gradient("#F05458EA", "#F02A2398"), Shine = true, Rim = true },
            new IslandTheme { Name = "Peach", Hint = "Warm peach and amber.", Background = Gradient("#F09A64", "#B8502F"), Card = FrostCard, DockFill = Gradient("#F0F09A64", "#F0B8502F"), Shine = true, Rim = true },
            new IslandTheme { Name = "Sakura", Hint = "Cherry-blossom pink.", Background = Gradient("#E47DAC", "#B14682"), Card = FrostCard, DockFill = Gradient("#F0E47DAC", "#F0B14682"), Shine = true, Rim = true },
            new IslandTheme { Name = "Candy glass", Hint = "Glass tinted pink to violet.", Background = Gradient("#7AD2468F", "#7A5B3BC4"), Card = Solid(0x26, 0xFF, 0xFF, 0xFF), DockFill = Gradient("#96D2468F", "#965B3BC4"), Glass = true, Shine = true, Rim = true, Blur = 16 },
        };

        public static IslandTheme Find(string name)
        {
            if (name == "Pure Black") name = "Pure black";
            else if (name == "Liquid Glass") name = "Glass";
            foreach (IslandTheme theme in All)
                if (string.Equals(theme.Name, name, StringComparison.OrdinalIgnoreCase)) return theme;
            return All[0];
        }

        public IslandTheme Next()
        {
            int index = Array.IndexOf(All, this);
            return All[(index + 1) % All.Length];
        }

        private static Brush Solid(byte a, byte r, byte g, byte b)
        {
            var brush = new SolidColorBrush(Color.FromArgb(a, r, g, b));
            brush.Freeze();
            return brush;
        }

        private static Brush Gradient(string top, string bottom)
        {
            var brush = new LinearGradientBrush(
                (Color)ColorConverter.ConvertFromString(top),
                (Color)ColorConverter.ConvertFromString(bottom),
                new Point(0, 0), new Point(0, 1));
            brush.Freeze();
            return brush;
        }
    }
}
