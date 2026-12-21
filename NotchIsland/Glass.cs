using System;
using System.Runtime.InteropServices;
using System.Windows;
using System.Windows.Media;
using System.Windows.Media.Imaging;

namespace NotchIsland
{
    /// <summary>
    /// Takes a small, fast picture of the screen behind a window, which is then blurred to make "liquid glass".
    /// Plain GDI copies skip layered windows (our own island and dock), so the glass never sees itself.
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

        public WriteableBitmap Bitmap { get; private set; }

        /// <summary>Copies a screen rectangle (in real pixels), shrunk by <paramref name="factor"/>. Returns true when the picture changed.</summary>
        public bool Capture(int x, int y, int width, int height, int factor)
        {
            if (width <= 0 || height <= 0) return false;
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

            if (changed) Bitmap.WritePixels(new Int32Rect(0, 0, w, h), _buffer, w * 4, 0);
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
            Bitmap = new WriteableBitmap(w, h, 96, 96, PixelFormats.Bgr32, null);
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

        public void Dispose() => Free();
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
        public double Blur { get; private set; } = 16;

        private IslandTheme() { }

        private static readonly Brush DarkCard = Solid(0xFF, 0x1F, 0x1F, 0x23);
        private static readonly Brush FrostCard = Solid(0x24, 0xFF, 0xFF, 0xFF);

        public static readonly IslandTheme[] All =
        {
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
