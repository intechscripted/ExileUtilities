# Build on Windows

Use 64-bit Windows, Python 3.10 or later, a JDK 25 installation with `javac` and `jar` on PATH, and the 64-bit .NET Framework 4.x compiler. The embedded wiki and map use the Windows WebView2 Runtime and the WebView2 SDK assemblies. Developers can obtain the SDK from the Microsoft.Web.WebView2 NuGet package or a compatible Visual Studio installation. The reference build uses Temurin 25.0.5 and WebView2 SDK 1.0.2903.40.

The build packages the managed SDK assembly and x64 loader beside the host. Players only need the Windows Evergreen WebView2 Runtime. For a NuGet SDK build, pass the .NET Framework variant of Microsoft.Web.WebView2.Core.dll to `--webview` and the matching x64 WebView2Loader.dll to `--webview-loader`. When the two DLLs are in one folder the second argument is optional.

From the repository root, supply the three local paths for your installation. The Minecraft install directory must contain `versions/26.4.1` and the dependencies listed in `compile-libraries.txt`. The mods directory must contain `fabric-api-0.170.0-26.4.1.jar` and `charted-fabric-0.4.2-26.4.jar`. Charted and Xaero's mods are compile-time dependencies for the optional hooks.

Download `xaerominimap-fabric-26.4-26.6.4.jar` and `xaeroworldmap-fabric-26.4-1.47.5.jar` from their official Modrinth or CurseForge pages. Put them in the mods directory, or pass another folder with `--xaero`. Do not commit them.

```powershell
python build.py --install "D:\Minecraft\Install" --mods "D:\Minecraft\ExampleInstance\mods" --webview "C:\Program Files\Microsoft Visual Studio\2022\Community\Common7\IDE\PrivateAssemblies\Microsoft.Web.WebView2.Core.dll"
```

The script builds the Java client, nested waypoint helper and Windows page host. The output is `build/ExileUtilities-1.12.0.jar`.
