using System;
using System.Threading;
using System.Threading.Tasks;
using System.Windows;

namespace NotchIsland
{
    public partial class App : Application
    {
        private Mutex _mutex;
        private bool _ownsMutex;
        private Tray _tray;

        public static App Instance => (App)Current;
        public Settings Settings { get; private set; }
        public MainWindow Island { get; private set; }
        public DockWindow Dock { get; private set; }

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

                if (Settings.HideTaskbar) TaskbarService.SetAutoHide(true);
                if (Settings.DockEnabled) CreateDock();

                _tray = new Tray(this);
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
                Dock = new DockWindow(Settings, Island.Media);
                Dock.Show();
            }
            catch (Exception ex)
            {
                Log.Write(ex);
                Dock = null;
            }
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
            Island?.RefreshTiles();
        }

        public void ShowMenu()
        {
            try { _tray?.ShowMenu(); } catch (Exception ex) { Log.Write(ex); }
        }

        public void SetTaskbarHidden(bool hidden)
        {
            Settings.HideTaskbar = hidden;
            Settings.Save();
            TaskbarService.SetAutoHide(hidden);
            Island?.RefreshTiles();
        }

        protected override void OnExit(ExitEventArgs e)
        {
            _tray?.Dispose();
            if (Settings != null && Settings.HideTaskbar) TaskbarService.Restore();
            if (_ownsMutex)
            {
                try { _mutex.ReleaseMutex(); } catch { }
            }
            base.OnExit(e);
        }
    }
}
