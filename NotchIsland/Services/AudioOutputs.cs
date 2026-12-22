using System;
using System.Collections.Generic;
using System.Runtime.InteropServices;
using NAudio.CoreAudioApi;

namespace NotchIsland.Services
{
    public sealed class AudioOutput
    {
        public string Id;
        public string Name;
        public bool IsDefault;
        public bool IsHeadphones;
    }

    /// <summary>Lists speakers and headphones, and switches Windows to one of them.</summary>
    public static class AudioOutputs
    {
        [ComImport, Guid("870af99c-171d-4f9e-af0d-e63df40c2bc9")]
        private class PolicyConfigClient { }

        // Only SetDefaultEndpoint is used; the others keep its place in the interface.
        [ComImport, Guid("f8679f50-850a-41cf-9c72-430f290290c8"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
        private interface IPolicyConfig
        {
            [PreserveSig] int GetMixFormat();
            [PreserveSig] int GetDeviceFormat();
            [PreserveSig] int ResetDeviceFormat();
            [PreserveSig] int SetDeviceFormat();
            [PreserveSig] int GetProcessingPeriod();
            [PreserveSig] int SetProcessingPeriod();
            [PreserveSig] int GetShareMode();
            [PreserveSig] int SetShareMode();
            [PreserveSig] int GetPropertyValue();
            [PreserveSig] int SetPropertyValue();
            [PreserveSig] int SetDefaultEndpoint([MarshalAs(UnmanagedType.LPWStr)] string deviceId, int role);
        }

        public static List<AudioOutput> List()
        {
            var result = new List<AudioOutput>();
            using var devices = new MMDeviceEnumerator();
            string current = null;
            if (devices.HasDefaultAudioEndpoint(DataFlow.Render, Role.Multimedia))
            {
                using MMDevice device = devices.GetDefaultAudioEndpoint(DataFlow.Render, Role.Multimedia);
                current = device.ID;
            }
            foreach (MMDevice device in devices.EnumerateAudioEndPoints(DataFlow.Render, DeviceState.Active))
            {
                using (device)
                {
                    string name = device.FriendlyName;
                    result.Add(new AudioOutput
                    {
                        Id = device.ID,
                        Name = name,
                        IsDefault = device.ID == current,
                        IsHeadphones = Has(name, "head") || Has(name, "ear") || Has(name, "buds") || Has(name, "airpods")
                    });
                }
            }
            return result;
        }

        public static void Use(string id)
        {
            object client = null;
            try
            {
                client = new PolicyConfigClient();
                var policy = (IPolicyConfig)client;
                for (int role = 0; role < 3; role++) policy.SetDefaultEndpoint(id, role); // console, multimedia, calls
            }
            catch (Exception ex) { Log.Write(ex); }
            finally { if (client != null) Marshal.ReleaseComObject(client); }
        }

        private static bool Has(string text, string part) => text.IndexOf(part, StringComparison.OrdinalIgnoreCase) >= 0;
    }
}
