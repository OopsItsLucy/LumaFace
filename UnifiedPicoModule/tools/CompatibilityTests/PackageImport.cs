using System.IO.Compression;
using Microsoft.Extensions.Logging.Abstractions;
using UnifiedPicoModule.Configuration;
using UnifiedPicoModule.Core;
using UnifiedPicoModule.Sdk;
using VRCFaceTracking.Core.Services;

namespace CompatibilityTests;

internal static partial class Program
{
    // Optional exercise of the host's actual local ZIP installer. The host can
    // replace existing module directories, so fail BEFORE creating it unless
    // both application data and temporary files point into a fresh sandbox.
    private static void PackageImport(string package)
    {
        string sandbox = Path.GetFullPath(Environment.CurrentDirectory) + Path.DirectorySeparatorChar;
        string libs = Path.GetFullPath(VRCFaceTracking.Core.Utils.CustomLibsDirectory);
        string temp = Path.GetFullPath(Path.GetTempPath());
        Check(libs.StartsWith(sandbox, StringComparison.Ordinal), "Isolate ApplicationData first");
        Check(temp.StartsWith(sandbox, StringComparison.Ordinal), "Isolate the temp directory first");
        Check(!Directory.Exists(libs), "Use an empty test profile");
        Check(!Directory.Exists(Path.Combine(temp, Path.GetFileNameWithoutExtension(package))),
            "Use an empty temp directory");

        const string id = "985624b6-9919-4f85-8b58-740c623de87e";
        using (var zip = ZipFile.OpenRead(package))
        {
            Check(zip.Entries.All(e => e.FullName == e.Name), "Only flat ZIPs are expected");
            Check(zip.GetEntry("module.json") != null, "Missing manifest");
        }
#if NATIVE_HOST
        // InstallLocalModule does not use the remote library manager.
        var installer = new ModuleInstaller(NullLogger<ModuleInstaller>.Instance, null!);
#else
        var installer = new ModuleInstaller(NullLogger<ModuleInstaller>.Instance);
#endif
        string? dll = installer.InstallLocalModule(package).GetAwaiter().GetResult();
        var expected = Path.Combine(libs, id, "UnifiedPicoModule.dll");
        Check(dll != null && File.Exists(expected) && Path.GetFileName(dll) == "UnifiedPicoModule.dll",
              "The host did not find the receiver in the ZIP");
        Check(File.ReadAllBytes(expected).SequenceEqual(File.ReadAllBytes(typeof(UnifiedPicoTrackingModule).Assembly.Location)),
              "Use the same module DLL in the suite and the package");
        var logs = new List<string>();
        var config = ConfigStore.ReadOnly(Path.Combine(libs,id,"UnifiedPicoModule.json"), logs.Add);
        Check(config.Source == SourceSelection.Bridge && !config.Tongue.Enabled &&
              config.Stale.NeutralizeOnTimeout && !config.DisableEyeTracking && !config.DisableFaceTracking,
              "The imported module has unexpected settings");
        Check(config.CombineFastTongueOut && config.EnhanceFastDiagonals && config.GuardFastTongueLip &&
              config.FastUpStartPercent == 8 && config.FastUpFullPercent == 28 && config.FastUpSmoothingMs == 42,
              "The ZIP must ship with the tested Fast profile response");
    }
}
