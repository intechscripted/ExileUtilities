# Build on Windows

Use 64-bit Windows, Python 3.10 or later, a JDK 25 installation with `javac` and `jar` on PATH, and the 64-bit .NET Framework 4.x compiler. The embedded wiki and map use the Windows WebView2 runtime and the WebView2 desktop assemblies from Visual Studio 2022. The reference build uses Temurin 25.0.5 and WebView2 SDK 1.0.2903.40.

The runtime page host also looks for `Microsoft.Web.WebView2.Core.dll` and `WebView2Loader.dll` in Visual Studio 2022's desktop SDK `Common7/IDE/PrivateAssemblies` directory. Install the WebView2 Runtime separately. Neither Microsoft DLL is bundled; if the helper cannot open a wiki or map panel, check these files and the runtime first.

From the repository root, supply the three local paths for your installation. The Minecraft install directory must contain `versions/26.4.1` and the dependencies listed in `compile-libraries.txt`. The mods directory must contain `fabric-api-0.170.0-26.4.1.jar` and `charted-fabric-0.4.2-26.4.jar`. Charted is a compile-time dependency for the optional hooks.

```powershell
python build.py --install "D:\Minecraft\Install" --mods "D:\Minecraft\ExampleInstance\mods" --webview "C:\Program Files\Microsoft Visual Studio\2022\Community\Common7\IDE\PrivateAssemblies\Microsoft.Web.WebView2.Core.dll"
```

The script builds the Java client, nested waypoint helper and Windows page host. The output is `build/ExileUtilities-1.11.8.jar`.
