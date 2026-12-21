using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Runtime.InteropServices;
using System.Text;
using System.Windows.Media;
using System.Windows.Media.Imaging;

namespace NotchIsland
{
    // ------------------------------------------------------------------ COM interfaces from the Windows shell

    [StructLayout(LayoutKind.Sequential)]
    internal struct ShellSize { public int cx; public int cy; }

    [ComImport, Guid("bcc18b79-ba16-442f-80c4-8a59c30c463b"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    internal interface IShellItemImageFactory
    {
        [PreserveSig]
        int GetImage(ShellSize size, int flags, out IntPtr phbm);
    }

    [StructLayout(LayoutKind.Sequential, Pack = 4)]
    internal struct PropertyKey
    {
        public Guid fmtid;
        public uint pid;
        public PropertyKey(Guid id, uint p) { fmtid = id; pid = p; }
    }

    [StructLayout(LayoutKind.Explicit, Size = 24)]
    internal struct PropVariant
    {
        [FieldOffset(0)] public ushort vt;
        [FieldOffset(8)] public IntPtr pointer;
    }

    [ComImport, Guid("886D8EEB-8CF2-4446-8D02-CDBA1DBDCF99"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    internal interface IPropertyStore
    {
        [PreserveSig] int GetCount(out uint count);
        [PreserveSig] int GetAt(uint index, out PropertyKey key);
        [PreserveSig] int GetValue(ref PropertyKey key, out PropVariant value);
        [PreserveSig] int SetValue(ref PropertyKey key, ref PropVariant value);
        [PreserveSig] int Commit();
    }

    [ComImport, Guid("00021401-0000-0000-C000-000000000046")]
    internal class CShellLink { }

    [ComImport, Guid("000214F9-0000-0000-C000-000000000046"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    internal interface IShellLinkW
    {
        [PreserveSig]
        int GetPath([Out, MarshalAs(UnmanagedType.LPWStr)] StringBuilder file, int maxPath, IntPtr findData, uint flags);
    }

    internal static class Shell
    {
        [DllImport("shell32.dll", CharSet = CharSet.Unicode, PreserveSig = false)]
        private static extern void SHCreateItemFromParsingName(
            [MarshalAs(UnmanagedType.LPWStr)] string path,
            IntPtr bindContext,
            [MarshalAs(UnmanagedType.LPStruct)] Guid riid,
            [MarshalAs(UnmanagedType.Interface, IidParameterIndex = 2)] out IShellItemImageFactory factory);

        [DllImport("shell32.dll")]
        private static extern int SHGetPropertyStoreForWindow(IntPtr hwnd, ref Guid iid, [MarshalAs(UnmanagedType.Interface)] out IPropertyStore store);

        [DllImport("ole32.dll")]
        private static extern int PropVariantClear(ref PropVariant value);

        [DllImport("gdi32.dll")] private static extern bool DeleteObject(IntPtr obj);
        [DllImport("gdi32.dll", EntryPoint = "GetObjectW")] private static extern int GetObject(IntPtr obj, int size, out BITMAP bitmap);
        [DllImport("gdi32.dll")] private static extern int GetDIBits(IntPtr hdc, IntPtr bitmap, uint start, uint lines, [Out] byte[] bits, ref BITMAPINFO info, uint usage);
        [DllImport("user32.dll")] private static extern IntPtr GetDC(IntPtr hwnd);
        [DllImport("user32.dll")] private static extern int ReleaseDC(IntPtr hwnd, IntPtr hdc);

        [StructLayout(LayoutKind.Sequential)]
        private struct BITMAP
        {
            public int bmType;
            public int bmWidth;
            public int bmHeight;
            public int bmWidthBytes;
            public ushort bmPlanes;
            public ushort bmBitsPixel;
            public IntPtr bmBits;
        }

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

        private const int SIIGBF_BIGGERSIZEOK = 0x1;
        private const int SIIGBF_ICONONLY = 0x4;
        private static readonly PropertyKey AppUserModelId = new PropertyKey(new Guid("9F4C2855-9F79-4B39-A8D0-E1D42DE1D5F3"), 5);
        private const ushort VT_LPWSTR = 31;

        private static readonly Dictionary<string, BitmapSource> IconCache = new Dictionary<string, BitmapSource>(StringComparer.OrdinalIgnoreCase);

        /// <summary>The high-quality icon (or picture thumbnail) Windows Explorer shows for a file, app or shell item.</summary>
        public static BitmapSource GetImage(string parsingName, int size, bool iconOnly)
        {
            if (string.IsNullOrEmpty(parsingName)) return null;
            string key = parsingName + "|" + size + "|" + iconOnly;
            if (IconCache.TryGetValue(key, out BitmapSource cached)) return cached;

            IShellItemImageFactory factory = null;
            IntPtr hbitmap = IntPtr.Zero;
            BitmapSource result = null;
            try
            {
                SHCreateItemFromParsingName(parsingName, IntPtr.Zero, typeof(IShellItemImageFactory).GUID, out factory);
                var shellSize = new ShellSize { cx = size, cy = size };
                int flags = SIIGBF_BIGGERSIZEOK | (iconOnly ? SIIGBF_ICONONLY : 0);
                if (factory.GetImage(shellSize, flags, out hbitmap) == 0 && hbitmap != IntPtr.Zero)
                    result = FromHBitmap(hbitmap);
            }
            catch
            {
                result = null;
            }
            finally
            {
                if (hbitmap != IntPtr.Zero) DeleteObject(hbitmap);
                if (factory != null) Marshal.ReleaseComObject(factory);
            }

            if (result != null) IconCache[key] = result;
            return result;
        }

        private static BitmapSource FromHBitmap(IntPtr hbitmap)
        {
            if (GetObject(hbitmap, Marshal.SizeOf<BITMAP>(), out BITMAP bm) == 0) return null;
            int w = bm.bmWidth, h = Math.Abs(bm.bmHeight);
            if (w <= 0 || h <= 0) return null;

            var info = new BITMAPINFO
            {
                bmiHeader = new BITMAPINFOHEADER
                {
                    biSize = Marshal.SizeOf<BITMAPINFOHEADER>(),
                    biWidth = w,
                    biHeight = -h,
                    biPlanes = 1,
                    biBitCount = 32,
                    biCompression = 0
                }
            };
            var pixels = new byte[w * h * 4];
            IntPtr hdc = GetDC(IntPtr.Zero);
            try { GetDIBits(hdc, hbitmap, 0, (uint)h, pixels, ref info, 0); }
            finally { ReleaseDC(IntPtr.Zero, hdc); }

            // Thumbnails can come back with no alpha at all: make them opaque.
            bool anyAlpha = false;
            for (int i = 3; i < pixels.Length; i += 4)
            {
                if (pixels[i] != 0) { anyAlpha = true; break; }
            }
            if (!anyAlpha)
                for (int i = 3; i < pixels.Length; i += 4) pixels[i] = 255;

            BitmapSource source = BitmapSource.Create(w, h, 96, 96, PixelFormats.Pbgra32, null, pixels, w * 4);
            source.Freeze();
            return source;
        }

        /// <summary>The "AppUserModelID" Windows uses to group taskbar buttons (also how Store apps are identified).</summary>
        public static string GetWindowAppId(IntPtr hwnd)
        {
            IPropertyStore store = null;
            try
            {
                Guid iid = typeof(IPropertyStore).GUID;
                if (SHGetPropertyStoreForWindow(hwnd, ref iid, out store) != 0 || store == null) return null;
                return ReadString(store, AppUserModelId);
            }
            catch { return null; }
            finally { if (store != null) Marshal.ReleaseComObject(store); }
        }

        /// <summary>Reads a .lnk shortcut: the program it starts and its AppUserModelID (if any).</summary>
        public static void ReadShortcut(string lnkPath, out string target, out string appId)
        {
            target = null;
            appId = null;
            object link = null;
            try
            {
                link = new CShellLink();
                ((System.Runtime.InteropServices.ComTypes.IPersistFile)link).Load(lnkPath, 0);
                var sb = new StringBuilder(1024);
                if (((IShellLinkW)link).GetPath(sb, sb.Capacity, IntPtr.Zero, 0) == 0)
                {
                    string path = sb.ToString();
                    if (!string.IsNullOrWhiteSpace(path)) target = Environment.ExpandEnvironmentVariables(path);
                }
                if (link is IPropertyStore store) appId = ReadString(store, AppUserModelId);
            }
            catch (Exception ex)
            {
                Log.Write("Shortcut " + lnkPath + ": " + ex.Message);
            }
            finally
            {
                if (link != null) Marshal.ReleaseComObject(link);
            }
        }

        private static string ReadString(IPropertyStore store, PropertyKey key)
        {
            PropVariant value;
            if (store.GetValue(ref key, out value) != 0) return null;
            try
            {
                if (value.vt == VT_LPWSTR && value.pointer != IntPtr.Zero)
                {
                    string text = Marshal.PtrToStringUni(value.pointer);
                    return string.IsNullOrWhiteSpace(text) ? null : text;
                }
                return null;
            }
            finally
            {
                PropVariantClear(ref value);
            }
        }

        public static string ProcessPathOf(IntPtr hwnd, out uint processId)
        {
            Native.GetWindowThreadProcessId(hwnd, out processId);
            IntPtr process = Native.OpenProcess(Native.PROCESS_QUERY_LIMITED_INFORMATION, false, processId);
            if (process == IntPtr.Zero) return null;
            try
            {
                var sb = new StringBuilder(1024);
                int size = sb.Capacity;
                return Native.QueryFullProcessImageName(process, 0, sb, ref size) ? sb.ToString() : null;
            }
            finally
            {
                Native.CloseHandle(process);
            }
        }

        public static void Open(string path)
        {
            try
            {
                if (path.StartsWith("shell:", StringComparison.OrdinalIgnoreCase) || path.StartsWith("::", StringComparison.Ordinal))
                    Process.Start(new ProcessStartInfo("explorer.exe", path) { UseShellExecute = true });
                else
                    Process.Start(new ProcessStartInfo(path) { UseShellExecute = true });
            }
            catch (Exception ex)
            {
                Log.Write("Open " + path + ": " + ex.Message);
            }
        }

        public static string FriendlyName(string exePath)
        {
            try
            {
                var info = FileVersionInfo.GetVersionInfo(exePath);
                if (!string.IsNullOrWhiteSpace(info.FileDescription)) return info.FileDescription.Trim();
            }
            catch { }
            return Path.GetFileNameWithoutExtension(exePath);
        }
    }
}
