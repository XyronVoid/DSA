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
    internal sealed class IslandTheme
    {
        public string Name { get; private set; }
        public Brush Background { get; private set; }
        public bool Glass { get; private set; }
        public bool Shine { get; private set; }

        private IslandTheme() { }

        public static readonly IslandTheme[] All =
        {
            new IslandTheme { Name = "Pure Black", Background = Solid(0xFF, 0, 0, 0) },
            new IslandTheme { Name = "Liquid Glass", Background = Solid(0x70, 0x12, 0x12, 0x18), Glass = true, Shine = true },
            new IslandTheme { Name = "Graphite", Background = Gradient("#46464C", "#1F1F23"), Shine = true },
            new IslandTheme { Name = "Rosé", Background = Gradient("#9A3D93", "#561B62"), Shine = true },
            new IslandTheme { Name = "Lavender", Background = Gradient("#5458EA", "#2A2398"), Shine = true },
            new IslandTheme { Name = "Sakura", Background = Gradient("#E47DAC", "#B14682"), Shine = true },
        };

        public static IslandTheme Find(string name)
        {
            foreach (IslandTheme theme in All)
                if (theme.Name == name) return theme;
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
