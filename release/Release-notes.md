# ExileUtilities 1.13.2

## Fixed

- **Windows Defender no longer has our own program to flag.** Some players could not download 1.13.1 because Defender reported a trojan. It was reacting to `PageHost.exe`, a small unsigned program inside the mod that showed the F7 map and F8 wiki. The mod now does this in Java and contains no program of ours. The only Windows file left is `WebView2Loader.dll`, made and signed by Microsoft.

The map and wiki look and work the same as before.

## Updating

Download `ExileUtilities-1.13.2.jar` under Assets, close Minecraft and replace the previous ExileUtilities JAR in your instance's `mods` folder.

The embedded wiki and map require 64-bit Windows and the [Microsoft Edge WebView2 Runtime (Evergreen x64)](https://developer.microsoft.com/microsoft-edge/webview2/consumer/). Other requirements are unchanged.

[Full player guide](https://github.com/intechscripted/ExileUtilities/blob/main/docs/PLAYER_GUIDE.md). The SHA-256 checksum is included in `SHA256SUMS.txt`.
