using System;
using System.Threading;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Threading;

namespace NotchIsland
{
    public partial class App : Application
    {
        private Mutex _mutex;
        private bool _ownsMutex;
        private Tray _tray;
        private DispatcherTimer _taskbarTimer;

        public static App Instance => (App)Current;
        public Settings Settings { get; private set; }
        public MainWindow Island { get; private set; }
        public DockWindow Dock { get; private set; }
        public DayClockWindow DayClock { get; private set; }
        private SettingsWindow _settingsWindow;

        protected override void OnStartup(StartupEventArgs e)
        {
            _mutex = new Mutex(true, "NotchIsland.SingleInstance.v1", out _ownsMutex);
            if (!_ownsMutex)
            {
                Shutdown();
                return;
            }

            base.OnStartup(e);

            DispatcherUnhandledException += (s, args) =>
            {
                Log.Write(args.Exception);
                args.Handled = true;
            };
            AppDomain.CurrentDomain.UnhandledException += (s, args) =>
            {
                Log.Write(args.ExceptionObject);
                TaskbarService.Restore();
            };
            TaskScheduler.UnobservedTaskException += (s, args) =>
            {
                Log.Write(args.Exception);
                args.SetObserved();
            };

            try
            {
                Settings = Settings.Load();
                Island = new MainWindow(Settings);
                Island.Show();

                if (Settings.DockEnabled) CreateDock();
                ApplyTaskbar();
                TaskbarService.RepairAfterCrash(Settings);
                if (Settings.DayClockEnabled) CreateDayClock();
                SessionEnding += (s, args) => TaskbarService.Restore();

                _tray = new Tray(this);
                if (Array.IndexOf(e.Args, "--selftest") >= 0) Island.RunSelfTest();
            }
            catch (Exception ex)
            {
                Log.Write(ex);
                MessageBox.Show("Notch Island could not start:\n\n" + ex.Message, "Notch Island");
                Shutdown();
            }
        }

        private void CreateDock()
        {
            try
            {
                Dock = new DockWindow(Settings, Island);
                Dock.Show();
            }
            catch (Exception ex)
            {
                Log.Write(ex);
                Dock = null;
            }
        }

        private void CreateDayClock()
        {
            try
            {
                DayClock = new DayClockWindow(Settings);
                DayClock.Show();
            }
            catch (Exception ex)
            {
                Log.Write(ex);
                DayClock = null;
            }
        }

        public void SetDayClock(bool enabled)
        {
            Settings.DayClockEnabled = enabled;
            Settings.Save();
            if (enabled && DayClock == null) CreateDayClock();
            else if (!enabled && DayClock != null)
            {
                DayClock.Close();
                DayClock = null;
            }
            Island?.RefreshTiles();
        }

        public void SetDockEnabled(bool enabled)
        {
            Settings.DockEnabled = enabled;
            Settings.Save();
            if (enabled && Dock == null) CreateDock();
            else if (!enabled && Dock != null)
            {
                Dock.Close();
                Dock = null;
            }
            ApplyTaskbar();
            Island?.RefreshTiles();
        }

        /// <summary>The Windows taskbar is hidden only while the dock is there to replace it.</summary>
        private void ApplyTaskbar()
        {
            bool hide = Settings.HideTaskbar && Settings.DockEnabled && Dock != null;
            TaskbarService.SetHidden(hide);
            if (hide)
            {
                if (_taskbarTimer == null)
                {
                    _taskbarTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(400) };
                    _taskbarTimer.Tick += (s, e) => { if (!Smooth.Busy) TaskbarService.Enforce(); };
                }
                _taskbarTimer.Start();
            }
            else _taskbarTimer?.Stop();
        }

        /// <summary>Opens the glass settings window (or brings it forward), optionally on a page.</summary>
        public void ShowSettings(string page = null)
        {
            try
            {
                if (_settingsWindow == null)
                {
                    _settingsWindow = new SettingsWindow(Settings);
                    _settingsWindow.Closed += (s, e) => _settingsWindow = null;
                    if (page != null) _settingsWindow.ShowPage(page);
                    _settingsWindow.Show();
                }
                else
                {
                    if (page != null) _settingsWindow.ShowPage(page);
                    if (_settingsWindow.WindowState == WindowState.Minimized) _settingsWindow.WindowState = WindowState.Normal;
                }
                _settingsWindow.Activate();
            }
            catch (Exception ex) { Log.Write(ex); }
        }

        public void SetTaskbarAutoHide(bool autoHide)
        {
            Settings.TaskbarAutoHide = autoHide;
            Settings.Save();
            Dock?.SetAutoHide(autoHide);
        }

        public void ShowMenu()
        {
            try { _tray?.ShowMenu(); } catch (Exception ex) { Log.Write(ex); }
        }

        public void SetTaskbarHidden(bool hidden)
        {
            Settings.HideTaskbar = hidden;
            Settings.Save();
            ApplyTaskbar();
            Island?.RefreshTiles();
        }

        /// <summary>
        /// Exit that always works: brings Windows' taskbar back first, closes normally,
        /// and if anything hangs, ends the process after two seconds anyway.
        /// </summary>
        public void ExitApp()
        {
            try { _taskbarTimer?.Stop(); } catch { }
            try { TaskbarService.Restore(); } catch (Exception ex) { Log.Write(ex); }
            var watchdog = new System.Threading.Thread(() =>
            {
                System.Threading.Thread.Sleep(2000);
                Environment.Exit(0);
            }) { IsBackground = true };
            watchdog.Start();
            try { Shutdown(); }
            catch (Exception ex)
            {
                Log.Write(ex);
                Environment.Exit(0);
            }
        }

        protected override void OnExit(ExitEventArgs e)
        {
            _tray?.Dispose();
            _taskbarTimer?.Stop();
            try { _settingsWindow?.Close(); } catch { }
            try { Dock?.Close(); } catch { }
            TaskbarService.Restore();
            if (_ownsMutex)
            {
                try { _mutex.ReleaseMutex(); } catch { }
            }
            base.OnExit(e);
        }
    }
}
