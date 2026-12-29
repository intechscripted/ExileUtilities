# ExileUtilities 1.12.0

## What's new

### Xaero's Minimap support

The Exiles world-map locations and one-click navigation now work with **Xaero's Minimap**, not only Charted.

- All 336 locations are added automatically when you join Exiles, in nine waypoint sets such as **Exiles Mines** and **Exiles Bosses**. Pins within 100 blocks show on the minimap and in the world, and Xaero's World Map shows them all.
- Mines A to Z and their flight points show the mine's letter. Other pins show the initials of their name, coloured by group.
- **Copy & navigate in Xaero's** on the F7 map sets a destination in one click. It is removed when you reach it.
- A beacon beam marks destinations and temporary waypoints in the world.
- Chat coordinates can be saved as Xaero's waypoints, and **Open map here** opens Xaero's World Map at that spot.
- Switch groups on or off in **/eu settings > Map pins** (previously the Charted tab).

Choose a set from Xaero's waypoint set menu, or turn on **Render All Waypoint Sets** to see every group at once. Your **Default** set is left alone.

Other players are locked off on Xaero's Minimap and World Map **on every server**, as they already are in Charted. This covers the entity radar and tracked players. A Xaero's version that the lock does not support stops the game at startup with a message.

### Direction arrow

An on-screen arrow with the name and distance now leads you to your destination, with **Xaero's Minimap** and with **Charted**. It turns green when you face the right way. Switch it on or off in **/eu settings > Map pins**, or type **/eu cancel** to stop navigating.

### Move the timers

Drag the timers anywhere on the screen with **/eu settings > Timers > Move timers** or **/eu position move**. Until you do, they move clear of Xaero's minimap when both use the same corner.

Tested against Xaero's Minimap 26.6.4 and Xaero's World Map 1.47.5. The World Map is optional. Charted 0.4.2+26.4 works as before, and both can be installed together.

## Updating

Download `ExileUtilities-1.12.0.jar` under Assets, close Minecraft and replace the previous ExileUtilities JAR in your instance's `mods` folder.

The embedded wiki and map require 64-bit Windows and the [Microsoft Edge WebView2 Runtime (Evergreen x64)](https://developer.microsoft.com/microsoft-edge/webview2/consumer/). Other requirements are unchanged.

[Full player guide](https://github.com/intechscripted/ExileUtilities/blob/main/docs/PLAYER_GUIDE.md). The SHA-256 checksum is included in `SHA256SUMS.txt`.
