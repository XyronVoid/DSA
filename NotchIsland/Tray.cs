using System;
using WF = System.Windows.Forms;
using SD = System.Drawing;

namespace NotchIsland
{
    /// <summary>The icon next to the clock in the taskbar, with every setting in one dark menu.</summary>
    internal sealed class Tray : IDisposable
    {
        private readonly App _app;
        private readonly WF.NotifyIcon _icon;
        private readonly WF.ContextMenuStrip _menu;

        public Tray(App app)
        {
            _app = app;
            WF.ContextMenuStrip menu = DarkMenuColors.CreateMenu();
            _menu = menu;
            menu.Opening += (s, e) => Build(menu);
            Build(menu);

            _icon = new WF.NotifyIcon
            {
                Icon = LoadIcon(),
                Text = "Notch Island",
                ContextMenuStrip = menu,
                Visible = true
            };
            _icon.MouseClick += (s, e) =>
            {
                if (e.Button == WF.MouseButtons.Left) _app.Island.UserHidden = !_app.Island.UserHidden;
            };
        }

        private void Build(WF.ContextMenuStrip menu)
        {
            MainWindow island = _app.Island;
            Settings settings = _app.Settings;
            menu.Items.Clear();

            menu.Items.Add(DarkMenuColors.Item("Notch Island", null, false, false));
            menu.Items.Add(new WF.ToolStripSeparator());
            menu.Items.Add(DarkMenuColors.Item("Settings…", () => _app.ShowSettings()));
            menu.Items.Add(new WF.ToolStripSeparator());

            var themes = new WF.ToolStripMenuItem("Surface") { ForeColor = SD.Color.White };
            foreach (IslandTheme theme in IslandTheme.All)
            {
                string name = theme.Name;
                themes.DropDownItems.Add(DarkMenuColors.Item(name, () => island.SetTheme(name), island.ThemeTitle == name));
            }
            DarkMenuColors.StyleDropDown(themes);
            menu.Items.Add(themes);

            menu.Items.Add(DarkMenuColors.Item("Island style (iPhone)", () => island.SetNotchStyle(false), !island.NotchStyle));
            menu.Items.Add(DarkMenuColors.Item("Notch style (MacBook)", () => island.SetNotchStyle(true), island.NotchStyle));
            menu.Items.Add(new WF.ToolStripSeparator());

            menu.Items.Add(DarkMenuColors.Item("Open on hover", () =>
            {
                settings.OpenOnHover = !settings.OpenOnHover;
                settings.Save();
                island.RefreshTiles();
            }, settings.OpenOnHover));
            menu.Items.Add(DarkMenuColors.Item("Hide over open apps", () =>
            {
                settings.AutoHide = !settings.AutoHide;
                settings.Save();
            }, settings.AutoHide));
            menu.Items.Add(new WF.ToolStripSeparator());

            menu.Items.Add(DarkMenuColors.Item("Notch taskbar at the bottom", () => _app.SetDockEnabled(!settings.DockEnabled), settings.DockEnabled));
            menu.Items.Add(DarkMenuColors.Item("Hide Windows taskbar", () => _app.SetTaskbarHidden(!settings.HideTaskbar), settings.HideTaskbar));
            menu.Items.Add(DarkMenuColors.Item("Live wallpaper", () => _app.SetWallpaper(!settings.WallpaperEnabled), settings.WallpaperEnabled));
            menu.Items.Add(DarkMenuColors.Item("Choose or add wallpaper…", () => _app.ShowSettings("Wallpaper")));
            menu.Items.Add(DarkMenuColors.Item("Day clock on desktop", () => _app.SetDayClock(!settings.DayClockEnabled), settings.DayClockEnabled));
            menu.Items.Add(new WF.ToolStripSeparator());

            menu.Items.Add(DarkMenuColors.Item("Start with Windows", () => AutoStart.Set(!AutoStart.IsEnabled), AutoStart.IsEnabled));
            menu.Items.Add(DarkMenuColors.Item(island.UserHidden ? "Show island" : "Hide island", () => island.UserHidden = !island.UserHidden));
            menu.Items.Add(new WF.ToolStripSeparator());
            menu.Items.Add(DarkMenuColors.Item("Exit Notch Island", () => App.Instance.ExitApp()));
        }

        private static SD.Icon LoadIcon()
        {
            try
            {
                string path = Environment.ProcessPath;
                if (!string.IsNullOrEmpty(path))
                {
                    SD.Icon icon = SD.Icon.ExtractAssociatedIcon(path);
                    if (icon != null) return icon;
                }
            }
            catch { }
            return SD.SystemIcons.Application;
        }

        /// <summary>Shows the same menu (with Exit) at the mouse, e.g. when the island is right-clicked.</summary>
        public void ShowMenu()
        {
            Build(_menu);
            DarkMenuColors.ShowAtCursor(_menu);
        }

        public void Dispose()
        {
            _icon.Visible = false;
            _icon.Dispose();
        }
    }
}
