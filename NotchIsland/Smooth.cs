using System;
using System.Windows;
using System.Windows.Interop;

namespace NotchIsland
{
    /// <summary>
    /// Keeps the island's animation smooth: background chores wait while <see cref="Busy"/> is set, and the frame times
    /// of real animations decide whether this PC draws the see-through window faster on the graphics chip or the processor.
    /// </summary>
    internal static class Smooth
    {
        private const int Sample = 90;          // frames per measurement
        private const double GoodFrameMs = 19;  // about 55 fps: nothing to improve

        /// <summary>True while the island is changing shape. Timers skip their work until it has settled.</summary>
        public static bool Busy;

        private static int _frames;
        private static double _total, _worst;
        private static double _hardwareMs;
        private static bool _done;

        public static void Apply(Window window, bool software)
        {
            if (PresentationSource.FromVisual(window) is HwndSource source && source.CompositionTarget != null)
                source.CompositionTarget.RenderMode = software ? RenderMode.SoftwareOnly : RenderMode.Default;
        }

        public static void Frame(double seconds, Window window, Settings settings)
        {
            if (_done) return;
            double ms = seconds * 1000;
            _frames++;
            _total += ms;
            _worst = Math.Max(_worst, ms);
            if (_frames < Sample) return;

            double average = _total / _frames;
            bool software = settings.SoftwareDrawing == true;
            Log.Write($"Animation: {average:0.0} ms per frame, worst {_worst:0} ms, drawn by the {(software ? "processor" : "graphics chip")}");
            _frames = 0;
            _total = _worst = 0;

            if (settings.SoftwareDrawing.HasValue && _hardwareMs == 0) { _done = true; return; } // chosen on an earlier run
            if (!software)
            {
                if (average <= GoodFrameMs) { _done = true; return; }
                _hardwareMs = average;
                settings.SoftwareDrawing = true; // too slow: try the processor and compare
                Apply(window, true);
                return;
            }
            settings.SoftwareDrawing = average < _hardwareMs;
            settings.Save();
            Apply(window, settings.SoftwareDrawing.Value);
            _done = true;
        }
    }
}
