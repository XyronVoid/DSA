using System;
using WF = System.Windows.Forms;

namespace NotchIsland
{
    /// <summary>The icon next to the clock in the taskbar, with the island's settings.</summary>
    internal sealed class Tray : IDisposable
    {
        private readonly MainWindow _window;
        private readonly WF.NotifyIcon _icon;
        private readonly WF.ToolStripMenuItem _islandItem;
        private readonly WF.ToolStripMenuItem _notchItem;
        private readonly WF.ToolStripMenuItem _startupItem;
        private readonly WF.ToolStripMenuItem _hideItem;

        public Tray(MainWindow window, Settings settings)
        {
            _window = window;

            var title = new WF.ToolStripMenuItem("Notch Island") { Enabled = false };
            _islandItem = new WF.ToolStripMenuItem("Island style (iPhone)", null, (s, e) => SetStyle(false));
            _notchItem = new WF.ToolStripMenuItem("Notch style (MacBook)", null, (s, e) => SetStyle(true));
            _startupItem = new WF.ToolStripMenuItem("Start with Windows", null, (s, e) => ToggleStartup());
            _hideItem = new WF.ToolStripMenuItem("Hide island", null, (s, e) => ToggleHidden());
            var exit = new WF.ToolStripMenuItem("Exit", null, (s, e) => System.Windows.Application.Current.Shutdown());

            var menu = new WF.ContextMenuStrip();
            menu.Items.Add(title);
            menu.Items.Add(new WF.ToolStripSeparator());
            menu.Items.Add(_islandItem);
            menu.Items.Add(_notchItem);
            menu.Items.Add(new WF.ToolStripSeparator());
            menu.Items.Add(_startupItem);
            menu.Items.Add(_hideItem);
            menu.Items.Add(new WF.ToolStripSeparator());
            menu.Items.Add(exit);
            menu.Opening += (s, e) => Refresh();

            _icon = new WF.NotifyIcon
            {
                Icon = LoadIcon(),
                Text = "Notch Island",
                ContextMenuStrip = menu,
                Visible = true
            };
            _icon.MouseClick += (s, e) =>
            {
                if (e.Button == WF.MouseButtons.Left) ToggleHidden();
            };

            Refresh();
        }

        private void SetStyle(bool notch)
        {
            _window.SetNotchStyle(notch);
            Refresh();
        }

        private void ToggleStartup()
        {
            AutoStart.Set(!AutoStart.IsEnabled);
            Refresh();
        }

        private void ToggleHidden()
        {
            _window.UserHidden = !_window.UserHidden;
            Refresh();
        }

        private void Refresh()
        {
            _islandItem.Checked = !_window.NotchStyle;
            _notchItem.Checked = _window.NotchStyle;
            _startupItem.Checked = AutoStart.IsEnabled;
            _hideItem.Text = _window.UserHidden ? "Show island" : "Hide island";
        }

        private static System.Drawing.Icon LoadIcon()
        {
            try
            {
                string path = Environment.ProcessPath;
                if (!string.IsNullOrEmpty(path))
                {
                    System.Drawing.Icon icon = System.Drawing.Icon.ExtractAssociatedIcon(path);
                    if (icon != null) return icon;
                }
            }
            catch { }
            return System.Drawing.SystemIcons.Application;
        }

        public void Dispose()
        {
            _icon.Visible = false;
            _icon.Dispose();
        }
    }
}
