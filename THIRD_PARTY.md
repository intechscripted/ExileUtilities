# Third-party and compatibility notes

ExileUtilities is an independent community client mod maintained by Scr1ptd. It is not affiliated with Mojang, Microsoft, MineBounds, Charted or Xaero's mods.

The [MIT licence](LICENSE) applies to the original ExileUtilities source code and documentation. Minecraft, MineBounds and Charted names, branding, game content, server-specific data and screenshots illustrating their interfaces remain subject to their respective owners' rights. The mod does not grant a licence to those materials.

The game, Fabric Loader, Fabric API, optional Charted and Xaero's mods and Microsoft Edge WebView2 Runtime are separately installed dependencies. The mod JAR includes the Microsoft.Web.WebView2.Core.dll and x64 WebView2Loader.dll support libraries from the Microsoft Edge WebView2 SDK 1.0.2903.40. These Microsoft components are distributed under their own SDK licence; they are not covered by the project's MIT licence. See the [SDK package and licence](https://www.nuget.org/packages/Microsoft.Web.WebView2/1.0.2903.40), [Microsoft's distribution documentation](https://learn.microsoft.com/microsoft-edge/webview2/concepts/distribution) and the bundled [third-party notice](src/main/resources/WebView2-NOTICE.txt). `src/pagehost/` contains the source for the Windows page host bundled in the mod JAR; `src/waypoints/` contains the source for the bundled waypoint helper. See [BUILDING.md](BUILDING.md) for their build requirements.

Gameplay previews illustrate how ExileUtilities works in-game; they do not imply endorsement. If you use this mod, follow the rules of the server you join.
