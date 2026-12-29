# ExileUtilities 1.13.0

## What's new

### Item list

Every Exiles item is now listed beside your inventory and containers, with a search box and pages. Click an item for its stats, its recipe with what you already carry, where to get it, what it is needed for and where to make it. Crafting tables and merchants show their distance and direction; click one to set a waypoint.

- Search by name, `@bow` or `@rare` for a kind or rarity, `#boomer` for a merchant, mob or material, or `@craftable`.
- **U** (wiki) and **J** (auctions) work on listed items, and the new **R** key opens the recipe of any item you hover.

### Pinned crafts

Right-click a craftable item, or type `/eu craft Heavy Bow`, to track it on your screen. The whole chain is shown in order, such as material + material = part, then part + material = final item, with counts that follow your inventory. Pin up to five.

### Move and resize

The timers and pinned crafts can each be placed anywhere and resized from 50% to 200%. Open **/eu settings > Mine timers > Place and size**, or type `/eu position move`, then drag a panel to move it, or the square at its corner to resize it. Click the x beside a pinned craft in your inventory to unpin it. In your inventory you can drag and resize the timers, the pinned crafts and the item card directly.

### Join button

The title screen has a normal **Join MineBounds Exiles** button above Singleplayer. It connects straight away. Switch it off in **/eu settings > General**.

### Auto reconnect

When MineBounds closes, restarts or the connection is lost, the disconnect screen has **Reconnect now** and an **Auto reconnect** switch with your own wait of 5 to 3600 seconds. It is off until you switch it on, there or in **/eu settings > General**. It does not rejoin after a ban, an AFK kick or a login from another place.

### Item tooltips

Tooltips can now show the **runed crafting recipe** and what an item is **needed for**, next to the mobs that drop it. Set each one to **Shown**, **Toggled** or **Hidden** in **/eu settings > Item tooltips**.

### All six Elder Mine timers

Lair of Anubis, Magma Chamber, Warden's Sanctum and Depths of Despair join Lakeside Grotto and Oceanic Cavern. Switch each one on or off in **/eu settings > Mine timers**.

### Tidier settings

**/eu settings** now has its sections on the left and one setting per row. **Map pins** is now **Waypoints**, and **Loot** is now **Item tooltips**.

## Updating

Download `ExileUtilities-1.13.0.jar` under Assets, close Minecraft and replace the previous ExileUtilities JAR in your instance's `mods` folder.

The embedded wiki and map require 64-bit Windows and the [Microsoft Edge WebView2 Runtime (Evergreen x64)](https://developer.microsoft.com/microsoft-edge/webview2/consumer/). Other requirements are unchanged.

[Full player guide](https://github.com/intechscripted/ExileUtilities/blob/main/docs/PLAYER_GUIDE.md). The SHA-256 checksum is included in `SHA256SUMS.txt`.
