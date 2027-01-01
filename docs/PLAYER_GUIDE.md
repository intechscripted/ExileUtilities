# ExileUtilities player guide

> Version 1.16.0 · Minecraft 26.4.1 · Fabric client mod for MineBounds Exiles

[Installation](#installation) · [Keybinds](#keybinds) · [Wiki and auction](#wiki-and-auction) · [Items and crafting](#items-and-crafting) · [Timers](#timers) · [Chat and players](#chat-and-players) · [Map and waypoints](#map-and-waypoints) · [Commands](#command-reference)

## Installation

1. Install Minecraft **26.4.1**, Java **25+**, Fabric Loader **0.20.1+**, and Fabric API for this Minecraft version.
2. Download `ExileUtilities-1.16.0.jar` from the [release assets](https://github.com/intechscripted/ExileUtilities/releases). Close Minecraft, remove older ExileUtilities JARs and place the new JAR in your instance's `mods` folder. The waypoint helper is bundled; remove a separately installed `exiles-shared-waypoints-1.0.0.jar`.
3. Launch Fabric, press **Join MineBounds Exiles** on the title screen, and run `/eu settings`. The button connects straight away and can be switched off under **General**.

The embedded wiki and website map require 64-bit Windows and the [Microsoft Edge WebView2 Runtime (Evergreen x64)](https://developer.microsoft.com/microsoft-edge/webview2/consumer/). You do not need Visual Studio installed to use these features. The Exiles map and minimap are built in and need neither of these. Other map mods are optional. ExileUtilities supports **Xaero's Minimap 26.6.4** with or without **Xaero's World Map 1.47.5**, and **Charted 0.4.2+26.4**. If Charted is installed it must be that exact version.

## Keybinds

| Default | Action |
| --- | --- |
| `M` | Open the Exiles map (`N` with Xaero's World Map or Charted) |
| `K` | Quick pin: save a waypoint where you stand at once |
| `B` | Add a waypoint here, with a name, colour and icon (with Xaero's or Charted: while you use this mod's map) |
| `[` and `]` | Zoom the minimap out and in |
| `F7` | Open the website map |
| `F8` | Open the in-game wiki |
| `U` | Look up a hovered item in the wiki |
| `J` | Show the auction prices of a hovered item |
| `R` | Show the recipe of a hovered item in the item list |
| `A` | Add a hovered item to your favourites, or remove it |
| `Left Ctrl` | Hold to show tooltip parts set to **Hold a key** |
| Unbound | Utility settings, next chat tab, previous chat tab |

Rebind keys in `/eu settings` > **Keys**, which also tells you when a key is used for something else, or Minecraft **Options > Controls > Key Binds > ExileUtilities**.

## Wiki and auction

- Hover an inventory or container item or a supported `/unlocks` card and press **U**. Follow linked ingredients and click **Back** to revisit the recipe. Press Esc or click outside the panel to close it.
- Press **F8** for the wiki home. Type part of a name after `/eu wiki`, select a suggestion with the arrow keys and use Tab to complete it. The bundled lookup index contains 900 items, 117 mobs and 5 boss guides. Use `mob:cod` to disambiguate the mob Cod.
- In `/eu settings`, switch the wiki key for items on or off under **Item list**, the auction key under **Auction house**, and the F7 and F8 keys under **Website**.

### Auction house

Click a listing in the auction house, press **J** on an item there, in your inventory or in the item list, or use `/eu ah <item>`. The mod reads the listings of that item in the background and shows them around the server's menu. Esc cancels a search.

The server's own page for a listing opens when you hold **Shift** while you click. To always open it, switch **Price check on click** off.

- **Price check** shows the usual, cheapest and average price of one, the number of listings, how many were listed in the last 24 hours and when the newest was. The bar compares the listing you picked with the usual price.
- **Cheapest** and **Most recent** list the same listings in two orders. **Each** is the price of one and **You pay** is the price of the whole pile. Green rows cost less than usual, and the outlined row is the one you picked. Turn pages with the arrows or the mouse wheel.
- **Buy** on a row buys that listing with one click, in the lists and in the main menu. The mod opens the listing, checks that the item and price are the same and confirms it. If the price changed or it was sold, nothing is bought and you are told. If it costs at least twice the usual price of your last price check, the button asks **OK?** and needs a second click. It also asks when less than 75% of the item's durability is left.
- **Refresh** the menu with the round arrow at its top left. The round arrow in the price check looks up the item again, and listings that were not there before are marked **NEW**.
- **Piles** in the main menu show the price of each one under the total.
- **Durability** is shown on worn items, such as **Dur 60%**.
- **History**, to the left of the menu, lists what you have for sale, bought and sold, with the price of one and the newest first. Use **All**, **Bought** and **Sold** to choose, and click an entry to check its price now. What you put up for sale says **Listed** under **All**. It changes to **Sold** when the server announces the sale, or else the next time you open the auction house. The tooltip of an item you bought says **You paid** and how much. The history is kept on your computer for each account and holds the last 500 trades.
- **Sold notification:** a note at the top right says what sold and for how much. When the server announces a sale you see it at once. Otherwise the mod notices it the next time you open the auction house: if your number of listings has changed, it looks through **My Listings** once. Listings you cancel do not count. A listing that ended without a buyer cannot be told apart from a sale, and something that sold before the mod saw it is listed as **Unknown item**.

Switch **Price lists**, **Quick buy button**, **Price check on click** and **Sold notification** on or off under **Auction house** in `/eu settings`. With the lists off, or when the screen has no room for them, **J** fills in the server's own search instead.

## Items and crafting

### Item list

Every Exiles item is listed at the right of your inventory and of container menus. Use the arrows or the mouse wheel to change page. The list flows around the minimap and your other panels, and hides when the screen has no room for it.

- **Search** by name. `@bow`, `@rare` and other words after `@` match the kind or rarity, `#boomer` matches merchants, mobs and materials, and `@craftable` lists everything with a recipe. Right-click the search box to clear it.
- **Tabs** above the list show one kind of item: weapons, plating and weaves, potions and food, materials, tools, trade and quest items, or collectibles. The search looks inside the tab you are in.
- **Favourites:** press **A** on an item, or click the star on its card, to add or remove it. They are in the tab with the star.
- **Highlight:** double-click the search box to make matching items in your inventory or a chest stand out. Double-click it again to stop.
- **Click** an item for its stats, its recipe with what you already carry, where to get it, what it is needed for and where to make it. Items inside the panel can be clicked too, and the tabs that then appear on its left edge are the way back to the items you came from. Opening another item from the list starts over. Esc closes the panel.
- **Move or resize the item card:** drag it by any empty part, such as its title, and drag the square at its bottom corner to resize it from 50% to 200%. **Item list > Item card > Reset** puts it back.
- **Click a place** in the panel, such as a crafting table, to set a waypoint there. It shows the distance and the direction from where you look. This needs Xaero's Minimap or Charted.
- **Right-click** a craftable item to pin or unpin its craft.
- **U** opens the wiki page and **J** searches auctions for the item under the mouse. **R** opens the recipe of an item in your inventory.

In `/eu settings` > **Item list**, show the list everywhere, only beside your own inventory, or not at all.

### Pinned crafts

Pin a craft from the item list or with `/eu craft <item>`. The panel on your screen shows every step in order. When a part has a recipe of its own, that recipe comes first: material + material = part, then part + material = final item. Counts follow the items you carry, and a step disappears once you have made its result. The item shows **Crafted** when you have it.

- Pin up to five crafts. Two pins never count the same material twice. Use **-** and **+** in the item's panel to craft more than one.
- Only items in your inventory count, not items in storage.
- In your inventory or a container, click the **x** beside a pinned craft to unpin it.
- The mine timers move the same way.
- In your inventory or a container, drag the panel to move it, and drag the square at its corner or scroll over it to resize it. It goes behind the menu where it would cover slots. You can also use `/eu settings` > **Pinned crafts** > **Place and size**, or `/eu position move`.
- Switch **Style** between names and icons only.

### Item tooltips

Tooltips can show three extra parts: the **runed crafting recipe**, what the item is **needed for**, and the mobs it is **dropped by**. Each coloured mob name indicates that mob's drop tier for the item. In `/eu settings` > **Item tooltips**, set each part to **Shown**, **Hold a key** (Left Ctrl by default) or **Hidden**. `/eu combat inspect <mob>` lists a mob's known drops in chat.

## Timers

**Elder Mines:** All six mines open for 30 minutes. Lakeside Grotto, Oceanic Cavern, Lair of Anubis and Magma Chamber open every five hours; Warden's Sanctum and Depths of Despair open every nine. Switch each one on or off in `/eu settings` > **Mine timers**. The HUD counts down to opening, then closing. By default it starts in the top-left under the booster area and shows closed events within 30 minutes of opening.

**Move and resize:** Open `/eu settings` > **Mine timers** > **Place and size**, or type `/eu position move`. Drag the timers or the pinned crafts anywhere on the screen, and drag the square at a panel's corner to resize it from 50% to 200%. The scroll wheel, **+** and **-** also resize, and arrow keys nudge. Each panel keeps its own size. **Reset both** puts everything back. The **Corner** button cycles through the four corners instead. In a corner, they move clear of Xaero's minimap.

**Custom timers:** Use `/eu settings` > **Custom timers**, or run `/eu addtimer`. Set a delay, a repeating interval, a UK 24-hour clock time, or an opening duration. Timers use the clock and catch up after time offline.

## Auto reconnect

When MineBounds closes, restarts or your connection is lost, the disconnect screen shows:

- **Reconnect now:** joins again straight away.
- **Auto reconnect:** joins again by itself after the wait in the box beside it, and keeps trying while that screen is open. Choose 5 to 3600 seconds. It is off until you switch it on, and the game remembers your choice.

You can also change both in `/eu settings` > **General**. **Back to Server List** stops it. It does not rejoin by itself after a ban, an AFK kick, a login from another place or another kick that waiting cannot solve.

## Chat and players

Open `/eu settings` > **Chat & players** to switch each part on or off. **Rules, tabs and notebook** there leads to Chat manager, Player utilities, and Map & navigation.

### Chat tabs and timestamps

- Click a tab above chat; a plain-text draft stays in the input when switching. The selected tab is underlined, unread matches have a count, and arrows page through tabs.
- **All** includes locally filtered messages. **General** applies hide rules and tab rules that remove matches. Custom tabs can overlap; one message may match several. The Guild tab recognises the guild-channel tag, not public messages from guildmates.
- Use **Chat manager > Edit and reorder tabs** to create, edit or reorder tabs, including the built-in Trading, Guild, Private Messages and Events tabs. Enable **Show timestamps** in a rule and save it. All and General have their own switches. Timestamps are off by default and show local 24-hour arrival time.
- **Messages kept** under **Chat & players** sets how many messages are kept (10–50,000; default 10,000). They are kept until you close the game. History may follow you across instances in a session; older messages keep their styling, but their actions become inactive.

### Filters and alerts

Use **Chat manager > Edit filters** to create rules based on words, phrases, included or excluded usernames and message categories. Separate entries with commas. Enable **Exact words** to match whole words; protected categories can be set in Chat preferences, and unclassified server messages are protected by default.

For example, create a rule named **Twitch Ads** with `twitch, kick` in **Include words**. Enable **Exact words** if you only want whole-word matches, enable the rule and save. Make sure **Chat filters** is on. General applies your rules; **All** still includes filtered messages. In **Hidden messages**, search by text, sender or rule, inspect why a message was hidden, or reveal it in chat.

[Chat filters demonstration](previews/chat-filters.gif).

Use **Edit alerts** for a phrase such as `Rogue Banker`. Choose sound, volume, accent colour, notification and cooldown. The unfocused-window option flashes the game window. Personal mentions has its own settings and starts off; recognised messages from yourself are skipped for keyword, mention and tab notifications.

### Player utilities and private notes

Right-click a player head or display name in MineBounds chat, including while composing a message. Standard hover cards and left-click actions remain available. **View profile** opens the player's profile immediately. **Request trade**, **Teleport to player** and **Invite player here** fill in `/trade <name>`, `/tpa <name>` or `/tpahere <name>` in the chat input without sending them; edit as needed and press Enter to send. Use the server's existing left-click shortcut to message the player. **Copy username**, **Hide messages** and **Private note** act locally.

Choose **Private note** or open **Player utilities > Player notebook**. Notes stay on your device; enter several lines, add comma-separated tags, and search by name, tag or note. Profiles with room for the note button also allow editing. A name-only offline note and a note for a known account are separate entries.

### Chat coordinates

Right-click underlined coordinates to copy them, open your map there or save a temporary or permanent waypoint. Left-click also works with an empty chat input. X/Z-only locations can open on the map; when saving, enter a height (Y). Pins go to the map you use: the built-in one, Xaero's or Charted.

In Charted, saved pins go into the **Exiles · Chat** group. In Xaero's they go into your current waypoint set using the closest Xaero's colour, and a temporary pin disappears when you reach it. Existing permanent pins at the same position are detected. Under **Map & navigation**, configure pin colour and horizontal distance display.

## Map and waypoints

### The Exiles map (beta)

The map and minimap are new in 1.14.0 and still in beta. The whole world comes with the mod, so nothing needs to be explored first. Press **M** to open the map, or **N** when Xaero's World Map or Charted is installed.

| Control | Action |
| --- | --- |
| Drag, mouse wheel | Move and zoom |
| Drag with the right mouse button | Rotate, and tilt in 3D |
| `V` | Switch between 3D and 2D |
| `Space` | Centre on you |
| Click the compass | Look north |
| Click an icon | Show its details on the left |
| Double-click an icon or any spot | Make it your waypoint, in place of the one you had |
| Right-click the map | Set a waypoint there, save one, or copy the coordinates |
| `K` or `B` | Save what is under the mouse, at once or after choosing a name, colour and icon |

- **Search** finds places, mobs, items and ores. Click a drop or ore in the details to see every place that has it. Details open beside the search results.
- **Map Layers** shows or hides each kind of place. Right-click a layer to see only that one. **My crafts** shows the camps and merchants that have what your pinned crafts still need.
- **Waypoints** at the top, or `/eu waypoints`, lists your destination, saved waypoints and last deaths. **Edit** changes the name, coordinates, colour and icon. Choose one of the icons of the map or a shape that takes your colour. You can paste all three numbers into one box, and an empty Y uses the height of the land. **Undo** brings back what you deleted last.
- **Areas** light up under your mouse. Until you move it, the area you are in does. The other areas turn darker once you zoom in, and while the details of a place are open. Click the map to close the details.
- **Elder Mines** show their countdown on the map.

Under **/eu settings > Map & minimap**:

- **Quality while it moves:** **High** is sharp while the 3D map moves, and works the graphics card harder. **Low** is simpler while it moves. Standing still, both look the same.
- **Trees up close:** see-through or solid trees close up in the 3D map.
- **You are shown as:** your head or an arrow.
- **Shape, View, Turn with me, Coordinates, Places and Cave view** change the minimap. **Turn with me** needs the 2D view. Zoom it with `[` and `]`, and move or resize it with **Place and size** or by dragging it in your inventory.
- **Map to use** appears with Xaero's or Charted installed. They stay your map until you choose **ExileUtilities**, and then their minimap is hidden on Exiles. Other servers keep theirs.

The map never shows other players.

### Path line

When you have a destination, a line on the ground shows a way on foot around walls, cliffs and deep drops. It also shows on the minimap and the map, including Xaero's and Charted. The mod remembers the ground you have been to and finds the way over it. Dashes on the map lead straight over places you have not visited yet; the line continues there once you get close. Switch **Path on the ground** and **Path on maps** on or off under **/eu settings > Waypoints**.

### Website map

If the map or wiki appears only when you tab out of fullscreen, open **/eu settings > Website** and set **Fullscreen** to **Windowed**. Minecraft switches back to fullscreen when you close the page. **Keep** keeps your usual display mode.

The cyan **You** marker shows your own location on the embedded world map, with or without a map mod. The map centres near you when it opens. After panning away, select **Find me**. You can turn the marker off under **/eu settings > Website > My location on the map**.

Press **F7** to search the website map; choose a marker for its details. **Copy & navigate** copies the coordinates and immediately sets the destination, replacing the previous map destination.

### Navigation

**Direction arrow:** an arrow near the top of the screen, with the name and distance, leads you to your destination. It turns green when you face the right way. In Charted it follows whichever waypoint Charted is leading you to. Switch it on or off under **/eu settings > Waypoints**, or use **/eu cancel** to stop navigating.

**Arriving:** a destination or temporary chat pin is removed for good when you come within 8 blocks of it. One that you set where you are standing stays until you leave and come back. If you are right above or below a destination, the label shows how far up or down it is.

### Xaero's Minimap

ExileUtilities adds 336 locations to Xaero's Minimap in nine waypoint sets: Exiles Mines, Special Mines, Hostile Camps, Safe Camps, Bosses, NPCs & Shops, Flight Points, Portals and Spawn. There is nothing to import by hand; join Exiles and they appear.

- Pins within 100 blocks show on the minimap and in the world. Xaero's World Map shows all of them.
- Choose a set from Xaero's waypoint set menu, or turn on **Render All Waypoint Sets** to see every group at once.
- Mines A to Z and their flight points show the mine's letter. Other pins show the initials of their name, coloured by group.
- Your **Default** set is left alone. Pins that you edit or delete stay that way.
- Use **/eu settings > Waypoints** to remove or add a group's set, or **Import pins** to remove them all. Adding a group again restores its original pins. Your own waypoints in these sets are kept.
- A beacon beam marks destinations and temporary waypoints. The arrow follows the newest one. **/eu settings > Waypoints > Beam** switches the beam off.
- A destination is saved in your current waypoint set until you reach it. The arrow and beam also stop for your own temporary Xaero's waypoints once you reach them, but those stay in your list. Set it from the main Exiles world, not the network lobby.

> ExileUtilities disables other players on Xaero's Minimap and World Map **on every server**: the entity radar, tracked players and their switches. If a Xaero's version does not support the lock, the game stops at startup with a message.

### Charted

Optional Charted integration imports 336 locations into nine groups: mines, special mines, hostile camps, safe camps, bosses, NPCs & shops, flight points, portals and spawn. Select **Group** in Charted with an empty search. Groups start collapsed; imported pins appear within 100 blocks and show beams within 60 blocks.

Personal waypoints carry across Exiles lobbies by default. The **Waypoints** settings section controls imports, category visibility and **Cross-lobby book** (restart after changing it). Mapping pauses in the network lobby; the main-world map filters recognised blue lobby-island chunks and can restore complete main-world scans from history. Revisit unexplored areas to map them.

> ExileUtilities disables Charted's other-player radar and locator **on every server** while both mods are loaded. It validates the exact compatible Charted version at startup.

## Command reference

`/exilestimer` is an alias for `/eu`. Replace the placeholders in angle brackets with your own values and omit the brackets. Type each command into Minecraft chat.

### Settings, wiki and auction

| Command | Action |
| --- | --- |
| `/eu settings` | Open utility settings |
| `/eu cancel` | Cancel the current map destination |
| `/eu worldmap` | Open the Exiles map |
| `/eu waypoints` | List, edit and remove your waypoints |
| `/eu mine <name>` | Set an Elder Mine as your waypoint; Tab completes names |
| `/eu map` | Open the website map |
| `/eu wiki` | Open wiki home |
| `/eu wiki <name>` | Find an item, mob or boss; Tab completes names |
| `/eu ah <item>` | Search current auction listings; Tab completes items |
| `/eu events` | Open the wiki's events page |

Ready-to-use examples:

```text
/eu wiki unstable core 1
/eu wiki Unstable Core Lv. I
/eu wiki Drowned Miner
/eu wiki mob:cod
/eu wiki advanced_fletching_steel
/eu wiki "Crystal Antler"
/eu wiki Trainer's Staff
/eu ah Waves Rod
```

### Timers

| Command | Action |
| --- | --- |
| `/eu` | List countdowns and HUD settings |
| `/eu position <corner>` | Set top-left, top-right, bottom-left or bottom-right |
| `/eu position move` | Move and resize the timers, pinned crafts and minimap |
| `/eu warning <minutes>` | Set lead time from 0–300 minutes (default 30; 0 shows only open windows) |
| `/eu warning always` | Show count-downs throughout the cycle |
| `/eu addtimer <name> <time>` | Create a repeating delay or UK clock-time timer |
| `/eu addtimer <name> <time> <repeat> <open>` | Specify first opening, repeat interval and open duration |
| `/eu removetimer <name>` | Remove a custom timer |

The open duration must be shorter than the repeat interval. Use durations such as `45m`, `5h` or `2h30m`; valid units are d, h, m and s. A UK time such as `18:00` repeats daily. Put names containing spaces in double quotes.

```text
/eu position bottom-right
/eu warning 30
/eu addtimer Boost 45m
/eu addtimer Reset 18:00
/eu addtimer "Mine Run" 20m 5h 30m
/eu removetimer "Mine Run"
```

### Items and crafting

| Command | Action |
| --- | --- |
| `/eu craft <item>` | Pin a craft, or unpin it; Tab completes items |
| `/eu craft` | List pinned crafts and their progress |
| `/eu craft clear` | Unpin every craft |
| `/eu recipetips <mode>` | Runed crafting recipe in tooltips: `shown` (default), `toggled` or `hidden` |
| `/eu neededtips <mode>` | Needed for in tooltips: `shown` (default), `toggled` or `hidden` |
| `/eu sourcetips <mode>` | Dropped by in tooltips: `shown` (default), `toggled` or `hidden` |
| `/eu combat` | Show the mob lookup command |
| `/eu combat inspect <mob>` | List a mob's drops and rarity tiers |

```text
/eu craft Heavy Bow
/eu recipetips toggled
/eu combat inspect Bogged Warrior
```

[Plain-text copy of the full guide](Features-and-Commands.txt) · [Back to README](../README.md)
