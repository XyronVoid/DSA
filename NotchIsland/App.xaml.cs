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

        protected override void OnStartup(StartupEventArgs e)
        {
            _mutex = new Mutex(true, "NotchIsland.SingleInstance.v1", out _ownsMutex);
            if (!_ownsMutex)
            {
                // Already running: the island is at the top of the screen.
                Shutdown();
                return;
            }

            base.OnStartup(e);

            DispatcherUnhandledException += (s, args) =>
            {
                Log.Write(args.Exception);
                args.Handled = true;
            };
            AppDomain.CurrentDomain.UnhandledException += (s, args) => Log.Write(args.ExceptionObject);
            TaskScheduler.UnobservedTaskException += (s, args) =>
            {
                Log.Write(args.Exception);
                args.SetObserved();
            };

            try
            {
                var settings = Settings.Load();
                var window = new MainWindow(settings);
                window.Show();
                _tray = new Tray(window, settings);
            }
            catch (Exception ex)
            {
                Log.Write(ex);
                MessageBox.Show("Notch Island could not start:\n\n" + ex.Message, "Notch Island");
                Shutdown();
            }
        }

        protected override void OnExit(ExitEventArgs e)
        {
            _tray?.Dispose();
            if (_ownsMutex)
            {
                try { _mutex.ReleaseMutex(); } catch { }
            }
            base.OnExit(e);
        }
    }
}
