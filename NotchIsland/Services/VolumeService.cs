using System;
using System.Windows.Threading;
using NAudio.CoreAudioApi;

namespace NotchIsland.Services
{
    /// <summary>Speaker volume and microphone mute, with change notifications.</summary>
    public sealed class VolumeService
    {
        private readonly Dispatcher _dispatcher;
        private MMDeviceEnumerator _enumerator;
        private MMDevice _speaker;
        private AudioEndpointVolume _speakerVolume;
        private string _speakerId;
        private MMDevice _mic;
        private AudioEndpointVolume _micVolume;
        private string _micId;

        public event Action<float, bool> Changed;
        public event Action<bool> MicChanged;

        public float Level { get; private set; }
        public bool Muted { get; private set; }
        public bool MicAvailable => _micVolume != null;
        public bool MicMuted { get; private set; }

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

        /// <summary>Follows the default speaker and microphone when they change (headphones, Bluetooth...).</summary>
        public void CheckDefaultDevice()
        {
            if (_enumerator == null) return;

            try
            {
                MMDevice speaker = _enumerator.GetDefaultAudioEndpoint(DataFlow.Render, Role.Multimedia);
                if (speaker != null && speaker.ID != _speakerId)
                {
                    if (_speakerVolume != null) _speakerVolume.OnVolumeNotification -= OnSpeakerNotification;
                    _speaker = speaker;
                    _speakerId = speaker.ID;
                    _speakerVolume = speaker.AudioEndpointVolume;
                    Level = _speakerVolume.MasterVolumeLevelScalar;
                    Muted = _speakerVolume.Mute;
                    _speakerVolume.OnVolumeNotification += OnSpeakerNotification;
                }
            }
            catch { }

            try
            {
                MMDevice mic = _enumerator.GetDefaultAudioEndpoint(DataFlow.Capture, Role.Communications);
                if (mic != null && mic.ID != _micId)
                {
                    if (_micVolume != null) _micVolume.OnVolumeNotification -= OnMicNotification;
                    _mic = mic;
                    _micId = mic.ID;
                    _micVolume = mic.AudioEndpointVolume;
                    MicMuted = _micVolume.Mute;
                    _micVolume.OnVolumeNotification += OnMicNotification;
                }
            }
            catch { }
        }

        public void SetLevel(float level)
        {
            if (_speakerVolume == null) return;
            try
            {
                level = Math.Max(0f, Math.Min(1f, level));
                _speakerVolume.MasterVolumeLevelScalar = level;
                if (_speakerVolume.Mute && level > 0) _speakerVolume.Mute = false;
                Level = level;
            }
            catch (Exception ex) { Log.Write(ex); }
        }

        public void ToggleMute()
        {
            if (_speakerVolume == null) return;
            try { _speakerVolume.Mute = !_speakerVolume.Mute; } catch (Exception ex) { Log.Write(ex); }
        }

        public void ToggleMic()
        {
            if (_micVolume == null) return;
            try { _micVolume.Mute = !_micVolume.Mute; } catch (Exception ex) { Log.Write(ex); }
        }

        private void OnSpeakerNotification(AudioVolumeNotificationData data)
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

        private void OnMicNotification(AudioVolumeNotificationData data)
        {
            bool muted = data.Muted;
            _dispatcher.BeginInvoke(new Action(() =>
            {
                if (muted == MicMuted) return;
                MicMuted = muted;
                MicChanged?.Invoke(muted);
            }));
        }
    }
}
