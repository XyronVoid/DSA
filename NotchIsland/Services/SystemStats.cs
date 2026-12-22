using System;
using System.Collections.Generic;
using System.Net.NetworkInformation;
using System.Runtime.InteropServices;

namespace NotchIsland.Services
{
    /// <summary>CPU and RAM use with a short history for the little graphs.</summary>
    public sealed class SystemStats
    {
        [DllImport("kernel32.dll")]
        [return: MarshalAs(UnmanagedType.Bool)]
        private static extern bool GetSystemTimes(out long idle, out long kernel, out long user);

        [StructLayout(LayoutKind.Sequential)]
        private struct MEMORYSTATUSEX
        {
            public uint dwLength;
            public uint dwMemoryLoad;
            public ulong ullTotalPhys;
            public ulong ullAvailPhys;
            public ulong ullTotalPageFile;
            public ulong ullAvailPageFile;
            public ulong ullTotalVirtual;
            public ulong ullAvailVirtual;
            public ulong ullAvailExtendedVirtual;
        }

        [DllImport("kernel32.dll")]
        [return: MarshalAs(UnmanagedType.Bool)]
        private static extern bool GlobalMemoryStatusEx(ref MEMORYSTATUSEX status);

        private long _idle, _kernel, _user;
        private bool _hasSample;

        public readonly List<double> CpuHistory = new List<double>();
        public readonly List<double> RamHistory = new List<double>();
        public double Cpu { get; private set; }
        public double Ram { get; private set; }

        public void Sample()
        {
            try
            {
                if (GetSystemTimes(out long idle, out long kernel, out long user))
                {
                    if (_hasSample)
                    {
                        long idleDelta = idle - _idle;
                        long total = (kernel - _kernel) + (user - _user); // kernel time includes idle time
                        Cpu = total > 0 ? Math.Max(0, Math.Min(100, 100.0 * (total - idleDelta) / total)) : 0;
                    }
                    _idle = idle;
                    _kernel = kernel;
                    _user = user;
                    _hasSample = true;
                }

                var memory = new MEMORYSTATUSEX { dwLength = (uint)Marshal.SizeOf<MEMORYSTATUSEX>() };
                if (GlobalMemoryStatusEx(ref memory)) Ram = memory.dwMemoryLoad;
            }
            catch { }

            Push(CpuHistory, Cpu);
            Push(RamHistory, Ram);
        }

        private static void Push(List<double> list, double value)
        {
            list.Add(value);
            while (list.Count > 30) list.RemoveAt(0);
        }
    }

    /// <summary>Is the PC online, and over Wi-Fi or cable?</summary>
    public static class NetworkStatus
    {
        private static volatile bool _connected = true, _wifi = true, _checking;
        private static long _checkedAt = long.MinValue;

        /// <summary>Answers straight away with the last known state; Windows is asked in the background (that can take a while).</summary>
        public static void Get(out bool connected, out bool wifi)
        {
            connected = _connected;
            wifi = _wifi;
            if (_checking || (_checkedAt != long.MinValue && Environment.TickCount64 - _checkedAt < 3000)) return;
            _checking = true;
            System.Threading.Tasks.Task.Run(() =>
            {
                Read(out bool c, out bool w);
                _connected = c;
                _wifi = w;
                _checkedAt = Environment.TickCount64;
                _checking = false;
            });
        }

        private static void Read(out bool connected, out bool wifi)
        {
            connected = false;
            wifi = false;
            try
            {
                foreach (NetworkInterface adapter in NetworkInterface.GetAllNetworkInterfaces())
                {
                    if (adapter.OperationalStatus != OperationalStatus.Up) continue;
                    NetworkInterfaceType type = adapter.NetworkInterfaceType;
                    if (type == NetworkInterfaceType.Loopback || type == NetworkInterfaceType.Tunnel) continue;
                    string description = adapter.Description ?? "";
                    if (description.IndexOf("virtual", StringComparison.OrdinalIgnoreCase) >= 0 ||
                        description.IndexOf("vpn", StringComparison.OrdinalIgnoreCase) >= 0 ||
                        description.IndexOf("bluetooth", StringComparison.OrdinalIgnoreCase) >= 0) continue;
                    connected = true;
                    if (type == NetworkInterfaceType.Wireless80211) wifi = true;
                }
            }
            catch { }
        }
    }
}
