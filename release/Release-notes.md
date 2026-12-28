# ExileUtilities 1.11.11

## Hotfix: in-game wiki and world map

The embedded wiki and map could fail to start on PCs without the Visual Studio 2022 WebView2 desktop SDK installed.

- The mod now includes the two Microsoft WebView2 support libraries required by its Windows page host.
- Visual Studio is no longer required to use the embedded wiki or map.
- If the WebView2 Runtime is missing, the mod displays a clearer installation message.

## Updating

Download `ExileUtilities-1.11.11.jar` under Assets, close Minecraft and replace the previous ExileUtilities JAR in your instance's `mods` folder.

The embedded wiki and map still require 64-bit Windows and the [Microsoft Edge WebView2 Runtime (Evergreen x64)](https://developer.microsoft.com/microsoft-edge/webview2/consumer/). Other mod requirements are unchanged.

The checksum is included in `SHA256SUMS.txt`. [Installation and player guide](https://github.com/intechscripted/ExileUtilities/blob/main/docs/PLAYER_GUIDE.md).
