# Build on Windows

Use 64-bit Windows, Python 3.10 or later and a JDK 25 installation with `javac` and `jar` on PATH. The embedded wiki and map use the Windows WebView2 Runtime and the loader from the WebView2 SDK. Developers can obtain the SDK from the Microsoft.Web.WebView2 NuGet package or a compatible Visual Studio installation. The reference build uses Temurin 25.0.5 and WebView2 SDK 1.0.2903.40.

The page host is Java code in `src/main/java/exiles/pagehost`. The mod starts it from its own JAR with the game's Java, so the JAR contains no program of ours. The only Windows file in it is Microsoft's signed x64 `WebView2Loader.dll`; pass its path to `--webview-loader`. In the NuGet package it is under `runtimes/win-x64/native`. Players only need the Windows Evergreen WebView2 Runtime.

From the repository root, supply the three local paths for your installation. The Minecraft install directory must contain `versions/26.4.1` and the dependencies listed in `compile-libraries.txt`. The mods directory must contain `fabric-api-0.170.0-26.4.1.jar` and `charted-fabric-0.4.2-26.4.jar`. Charted and Xaero's mods are compile-time dependencies for the optional hooks.

Download `xaerominimap-fabric-26.4-26.6.4.jar` and `xaeroworldmap-fabric-26.4-1.47.5.jar` from their official Modrinth or CurseForge pages. Put them in the mods directory, or pass another folder with `--xaero`. Do not commit them.

```powershell
python build.py --install "D:\Minecraft\Install" --mods "D:\Minecraft\ExampleInstance\mods" --webview-loader "D:\WebView2\runtimes\win-x64\native\WebView2Loader.dll"
```

The script builds the Java client with the page host, and the nested waypoint helper. The output is `build/ExileUtilities-1.14.0.jar`.
