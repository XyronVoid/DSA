using System;
using System.Windows.Threading;
using Microsoft.Win32;
using WF = System.Windows.Forms;

namespace NotchIsland.Services
{
    /// <summary>Battery percentage and whether the charger is plugged in.</summary>
    public sealed class PowerService
    {
        private readonly Dispatcher _dispatcher;
        private bool _hasReading;

        public event Action Changed;

        public bool HasBattery { get; private set; }
        public int Percent { get; private set; }
        public bool PluggedIn { get; private set; }

        public PowerService(Dispatcher dispatcher)
        {
            _dispatcher = dispatcher;
        }

        public void Start()
        {
            SystemEvents.PowerModeChanged += OnPowerModeChanged;
            Poll();
        }

        private void OnPowerModeChanged(object sender, PowerModeChangedEventArgs e)
        {
            _dispatcher.BeginInvoke(new Action(Poll));
        }

        public void Poll()
        {
            try
            {
                WF.PowerStatus status = WF.SystemInformation.PowerStatus;
                bool hasBattery = (status.BatteryChargeStatus & WF.BatteryChargeStatus.NoSystemBattery) == 0;
                int percent = (int)Math.Round(Math.Max(0f, Math.Min(1f, status.BatteryLifePercent)) * 100);
                bool plugged = status.PowerLineStatus == WF.PowerLineStatus.Online;

                if (!_hasReading || hasBattery != HasBattery || percent != Percent || plugged != PluggedIn)
                {
                    _hasReading = true;
                    HasBattery = hasBattery;
                    Percent = percent;
                    PluggedIn = plugged;
                    Changed?.Invoke();
                }
            }
            catch (Exception ex)
            {
                Log.Write(ex);
            }
        }
    }
}
