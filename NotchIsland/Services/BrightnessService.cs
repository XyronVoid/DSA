using System;
using System.Management;
using System.Threading.Tasks;

namespace NotchIsland.Services
{
    /// <summary>Laptop screen brightness through Windows' WMI (built-in displays only).</summary>
    public static class BrightnessService
    {
        private static int _pending = -1;
        private static bool _working;

        public static Task<int?> GetAsync() => Task.Run(() =>
        {
            try
            {
                using var searcher = new ManagementObjectSearcher(new ManagementScope(@"root\WMI"), new SelectQuery("WmiMonitorBrightness"));
                foreach (ManagementObject item in searcher.Get())
                {
                    using (item) return (int?)Convert.ToInt32(item["CurrentBrightness"]);
                }
            }
            catch { }
            return (int?)null;
        });

        /// <summary>Sets brightness (0-100). Fast slider moves are merged so WMI isn't flooded.</summary>
        public static void Set(int percent)
        {
            _pending = Math.Max(0, Math.Min(100, percent));
            if (_working) return;
            _working = true;
            Task.Run(() =>
            {
                try
                {
                    while (true)
                    {
                        int value = _pending;
                        _pending = -1;
                        if (value < 0) break;
                        using var searcher = new ManagementObjectSearcher(new ManagementScope(@"root\WMI"), new SelectQuery("WmiMonitorBrightnessMethods"));
                        foreach (ManagementObject item in searcher.Get())
                        {
                            using (item) item.InvokeMethod("WmiSetBrightness", new object[] { (uint)1, (byte)value });
                            break;
                        }
                    }
                }
                catch { }
                finally
                {
                    _working = false;
                }
            });
        }
    }
}
