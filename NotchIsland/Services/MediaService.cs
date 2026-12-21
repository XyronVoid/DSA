using System;
using System.IO;
using System.Threading.Tasks;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Windows.Threading;
using Windows.Media.Control;
using Windows.Storage.Streams;

namespace NotchIsland.Services
{
    /// <summary>
    /// Reads "what's playing" from Windows (Spotify, YouTube in Chrome/Edge, Apple Music, VLC, ...)
    /// through the same media controls Windows shows in its volume flyout.
    /// </summary>
    public sealed class MediaService
    {
        private readonly Dispatcher _dispatcher;
        private GlobalSystemMediaTransportControlsSessionManager _manager;
        private GlobalSystemMediaTransportControlsSession _session;
        private int _version;
        private string _artKey;

        public event Action Changed;

        public string Title { get; private set; } = "";
        public string Artist { get; private set; } = "";
        public ImageSource Art { get; private set; }
        public Color Accent { get; private set; } = Color.FromRgb(235, 235, 245);
        public bool IsPlaying { get; private set; }
        public TimeSpan Position { get; private set; }
        public TimeSpan Duration { get; private set; }
        public DateTimeOffset LastUpdated { get; private set; }

        public bool HasSession => _session != null && !string.IsNullOrWhiteSpace(Title);

        public MediaService(Dispatcher dispatcher)
        {
            _dispatcher = dispatcher;
        }

        /// <summary>Where the song is right now, moving forward while it plays.</summary>
        public TimeSpan CurrentPosition
        {
            get
            {
                TimeSpan p = Position;
                if (IsPlaying && LastUpdated != default)
                {
                    TimeSpan delta = DateTimeOffset.Now - LastUpdated;
                    if (delta > TimeSpan.Zero) p += delta;
                }
                if (Duration > TimeSpan.Zero && p > Duration) p = Duration;
                if (p < TimeSpan.Zero) p = TimeSpan.Zero;
                return p;
            }
        }

        public async Task StartAsync()
        {
            try
            {
                _manager = await GlobalSystemMediaTransportControlsSessionManager.RequestAsync();
                _manager.CurrentSessionChanged += OnCurrentSessionChanged;
                _manager.SessionsChanged += OnSessionsChanged;
                Attach(_manager.GetCurrentSession());
                await RefreshAsync();
            }
            catch (Exception ex)
            {
                Log.Write(ex);
            }
        }

        public async void TogglePlayPause()
        {
            try { if (_session != null) await _session.TryTogglePlayPauseAsync(); } catch { }
        }

        public async void Next()
        {
            try { if (_session != null) await _session.TrySkipNextAsync(); } catch { }
        }

        public async void Previous()
        {
            try { if (_session != null) await _session.TrySkipPreviousAsync(); } catch { }
        }

        public async void Seek(double fraction)
        {
            try
            {
                if (_session == null || Duration <= TimeSpan.Zero) return;
                var timeline = _session.GetTimelineProperties();
                TimeSpan target = timeline.StartTime + TimeSpan.FromTicks((long)(Duration.Ticks * fraction));
                Position = target - timeline.StartTime;
                LastUpdated = DateTimeOffset.Now;
                Changed?.Invoke();
                await _session.TryChangePlaybackPositionAsync(target.Ticks);
            }
            catch { }
        }

        // ---------------------------------------------------------------- events from Windows

        private void Post(Action action)
        {
            _dispatcher.BeginInvoke(new Action(() =>
            {
                try { action(); } catch (Exception ex) { Log.Write(ex); }
            }));
        }

        private void OnCurrentSessionChanged(GlobalSystemMediaTransportControlsSessionManager sender, CurrentSessionChangedEventArgs args)
        {
            Post(() => { Attach(_manager?.GetCurrentSession()); _ = RefreshAsync(); });
        }

        private void OnSessionsChanged(GlobalSystemMediaTransportControlsSessionManager sender, SessionsChangedEventArgs args)
        {
            Post(() => { Attach(_manager?.GetCurrentSession()); _ = RefreshAsync(); });
        }

        private void OnMediaPropertiesChanged(GlobalSystemMediaTransportControlsSession sender, MediaPropertiesChangedEventArgs args)
        {
            Post(() => { _ = RefreshAsync(); });
        }

        private void OnPlaybackInfoChanged(GlobalSystemMediaTransportControlsSession sender, PlaybackInfoChangedEventArgs args)
        {
            Post(() => { ReadPlayback(); Changed?.Invoke(); });
        }

        private void OnTimelinePropertiesChanged(GlobalSystemMediaTransportControlsSession sender, TimelinePropertiesChangedEventArgs args)
        {
            Post(() => { ReadTimeline(); Changed?.Invoke(); });
        }

        private void Attach(GlobalSystemMediaTransportControlsSession session)
        {
            if (_session != null)
            {
                try
                {
                    _session.MediaPropertiesChanged -= OnMediaPropertiesChanged;
                    _session.PlaybackInfoChanged -= OnPlaybackInfoChanged;
                    _session.TimelinePropertiesChanged -= OnTimelinePropertiesChanged;
                }
                catch { }
            }

            _session = session;

            if (_session != null)
            {
                _session.MediaPropertiesChanged += OnMediaPropertiesChanged;
                _session.PlaybackInfoChanged += OnPlaybackInfoChanged;
                _session.TimelinePropertiesChanged += OnTimelinePropertiesChanged;
            }
        }

        // ---------------------------------------------------------------- reading state

        private async Task RefreshAsync()
        {
            int version = ++_version;
            var session = _session;
            if (session == null)
            {
                Clear();
                Changed?.Invoke();
                return;
            }

            try
            {
                var props = await session.TryGetMediaPropertiesAsync();
                if (version != _version) return;

                string title = props?.Title ?? "";
                string artist = props?.Artist ?? "";
                if (string.IsNullOrWhiteSpace(artist)) artist = props?.AlbumArtist ?? "";
                if (string.IsNullOrWhiteSpace(artist)) artist = props?.AlbumTitle ?? "";

                string key = title + "\u0001" + artist;
                bool newTrack = key != _artKey;

                Title = title;
                Artist = artist;
                ReadPlayback();
                ReadTimeline();
                if (newTrack) Art = null;
                Changed?.Invoke();

                if (newTrack || Art == null)
                {
                    _artKey = key;
                    var (image, accent) = await LoadThumbnailAsync(props?.Thumbnail);
                    if (version != _version) return;
                    Art = image;
                    Accent = accent ?? Color.FromRgb(235, 235, 245);
                    Changed?.Invoke();
                }
            }
            catch (Exception ex)
            {
                Log.Write(ex);
            }
        }

        private void ReadPlayback()
        {
            try
            {
                var info = _session?.GetPlaybackInfo();
                IsPlaying = info != null && info.PlaybackStatus == GlobalSystemMediaTransportControlsSessionPlaybackStatus.Playing;
            }
            catch { IsPlaying = false; }
        }

        private void ReadTimeline()
        {
            try
            {
                var timeline = _session?.GetTimelineProperties();
                if (timeline == null) { Duration = TimeSpan.Zero; return; }
                Duration = timeline.EndTime - timeline.StartTime;
                Position = timeline.Position - timeline.StartTime;
                LastUpdated = timeline.LastUpdatedTime;
            }
            catch { Duration = TimeSpan.Zero; }
        }

        private void Clear()
        {
            Title = "";
            Artist = "";
            Art = null;
            _artKey = null;
            IsPlaying = false;
            Duration = TimeSpan.Zero;
            Position = TimeSpan.Zero;
        }

        // ---------------------------------------------------------------- album art + its colour

        private static async Task<(ImageSource, Color?)> LoadThumbnailAsync(IRandomAccessStreamReference reference)
        {
            if (reference == null) return (null, null);
            try
            {
                byte[] bytes;
                using (IRandomAccessStreamWithContentType stream = await reference.OpenReadAsync())
                {
                    ulong size = stream.Size;
                    if (size == 0 || size > 20_000_000) return (null, null);
                    bytes = new byte[(int)size];
                    using (var reader = new DataReader(stream.GetInputStreamAt(0)))
                    {
                        await reader.LoadAsync((uint)size);
                        reader.ReadBytes(bytes);
                    }
                }

                BitmapSource image = Decode(bytes, 240);
                if (image == null) return (null, null);
                BitmapSource tiny = Decode(bytes, 20);
                return (image, DominantColor(tiny));
            }
            catch
            {
                return (null, null);
            }
        }

        private static BitmapSource Decode(byte[] bytes, int width)
        {
            try
            {
                var bitmap = new BitmapImage();
                bitmap.BeginInit();
                bitmap.CacheOption = BitmapCacheOption.OnLoad;
                bitmap.CreateOptions = BitmapCreateOptions.IgnoreColorProfile;
                bitmap.StreamSource = new MemoryStream(bytes);
                bitmap.DecodePixelWidth = width;
                bitmap.EndInit();
                bitmap.Freeze();
                return bitmap;
            }
            catch
            {
                return null;
            }
        }

        /// <summary>The vivid colour of the cover, made bright enough to glow on black (like the iPhone's bars).</summary>
        private static Color? DominantColor(BitmapSource source)
        {
            if (source == null) return null;
            try
            {
                var converted = new FormatConvertedBitmap(source, PixelFormats.Bgra32, null, 0);
                int w = converted.PixelWidth, h = converted.PixelHeight, stride = w * 4;
                var px = new byte[h * stride];
                converted.CopyPixels(px, stride, 0);

                double r = 0, g = 0, b = 0, total = 0;
                for (int i = 0; i + 3 < px.Length; i += 4)
                {
                    double bb = px[i] / 255.0, gg = px[i + 1] / 255.0, rr = px[i + 2] / 255.0;
                    double max = Math.Max(rr, Math.Max(gg, bb)), min = Math.Min(rr, Math.Min(gg, bb));
                    double sat = max <= 0 ? 0 : (max - min) / max;
                    double weight = 0.04 + sat * sat * max;
                    r += rr * weight; g += gg * weight; b += bb * weight; total += weight;
                }
                if (total <= 0) return null;
                r /= total; g /= total; b /= total;

                RgbToHsv(r, g, b, out double hue, out double s, out double v);
                if (s < 0.14) return Color.FromRgb(235, 235, 245); // black-and-white cover -> white bars
                s = Math.Min(1, s * 1.25);
                v = Math.Max(v, 0.88);
                HsvToRgb(hue, s, v, out r, out g, out b);
                return Color.FromRgb((byte)(r * 255), (byte)(g * 255), (byte)(b * 255));
            }
            catch
            {
                return null;
            }
        }

        private static void RgbToHsv(double r, double g, double b, out double h, out double s, out double v)
        {
            double max = Math.Max(r, Math.Max(g, b)), min = Math.Min(r, Math.Min(g, b)), d = max - min;
            v = max;
            s = max <= 0 ? 0 : d / max;
            if (d <= 0) { h = 0; return; }
            if (max == r) h = (g - b) / d % 6;
            else if (max == g) h = (b - r) / d + 2;
            else h = (r - g) / d + 4;
            h *= 60;
            if (h < 0) h += 360;
        }

        private static void HsvToRgb(double h, double s, double v, out double r, out double g, out double b)
        {
            double c = v * s, x = c * (1 - Math.Abs(h / 60 % 2 - 1)), m = v - c;
            if (h < 60) { r = c; g = x; b = 0; }
            else if (h < 120) { r = x; g = c; b = 0; }
            else if (h < 180) { r = 0; g = c; b = x; }
            else if (h < 240) { r = 0; g = x; b = c; }
            else if (h < 300) { r = x; g = 0; b = c; }
            else { r = c; g = 0; b = x; }
            r += m; g += m; b += m;
        }
    }
}
