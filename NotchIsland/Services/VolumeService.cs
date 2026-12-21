using System;
using System.Windows.Threading;
using NAudio.CoreAudioApi;

namespace NotchIsland.Services
{
    /// <summary>Reads and sets the speaker volume, and tells the island when it changes.</summary>
    public sealed class VolumeService
    {
        private readonly Dispatcher _dispatcher;
        private MMDeviceEnumerator _enumerator;
        private MMDevice _device;
        private AudioEndpointVolume _endpoint;
        private string _deviceId;

        public event Action<float, bool> Changed;

        public float Level { get; private set; }
        public bool Muted { get; private set; }

        public VolumeService(Dispatcher dispatcher)
        {
            _dispatcher = dispatcher;
        }

        public void Start()
        {
            try
            {
                _enumerator = new MMDeviceEnumerator();
                CheckDefaultDevice();
            }
            catch (Exception ex)
            {
                Log.Write(ex);
            }
        }

        /// <summary>Follows the default speaker when it changes (headphones plugged in, Bluetooth, ...).</summary>
        public void CheckDefaultDevice()
        {
            if (_enumerator == null) return;
            try
            {
                MMDevice device = _enumerator.GetDefaultAudioEndpoint(DataFlow.Render, Role.Multimedia);
                if (device == null || device.ID == _deviceId) return;

                if (_endpoint != null) _endpoint.OnVolumeNotification -= OnVolumeNotification;

                _device = device;
                _deviceId = device.ID;
                _endpoint = device.AudioEndpointVolume;
                Level = _endpoint.MasterVolumeLevelScalar;
                Muted = _endpoint.Mute;
                _endpoint.OnVolumeNotification += OnVolumeNotification;
            }
            catch
            {
                // No speaker right now; try again on the next check.
            }
        }

        public void SetLevel(float level)
        {
            if (_endpoint == null) return;
            try
            {
                level = Math.Max(0f, Math.Min(1f, level));
                _endpoint.MasterVolumeLevelScalar = level;
                if (_endpoint.Mute && level > 0) _endpoint.Mute = false;
                Level = level;
            }
            catch (Exception ex)
            {
                Log.Write(ex);
            }
        }

        private void OnVolumeNotification(AudioVolumeNotificationData data)
        {
            float level = data.MasterVolume;
            bool muted = data.Muted;
            _dispatcher.BeginInvoke(new Action(() =>
            {
                Level = level;
                Muted = muted;
                Changed?.Invoke(level, muted);
            }));
        }
    }
}
