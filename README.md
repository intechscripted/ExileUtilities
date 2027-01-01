# ExileUtilities

ExileUtilities is an open-source, client-side Fabric mod for MineBounds Exiles. Look up items without leaving Minecraft, see at a glance what they are worth in the auction house, find out where loot drops, organise chat, track timed events and find your way with a built-in 3D map of the whole Exiles world.

**Minecraft 26.4.1** · **Fabric** · **MIT-licensed code**

![The new 3D map of the Exiles world (beta).](docs/previews/map-whole.jpg)

**New in 1.16.0:** click any [auction](#auction-house) listing to compare its prices, and see what you have for sale. The [item list](#item-list) has tabs and favourites and makes room for the minimap. Pin your spot with one key and give [waypoints](#exiles-map-and-minimap-beta) their own icon. The [settings](#settings) are new and have a search.

[![Mod JAR downloads](https://raw.githubusercontent.com/intechscripted/ExileUtilities/download-stats/downloads.svg "Mod JAR downloads across published releases; refreshed hourly")](https://github.com/intechscripted/ExileUtilities/releases)

[**Download the mod**](https://github.com/intechscripted/ExileUtilities/releases) · [Installation](#installation) · [Features](#features) · [Player guide and commands](docs/PLAYER_GUIDE.md)

## Installation

1. Download **ExileUtilities-1.16.0.jar** from [Releases](https://github.com/intechscripted/ExileUtilities/releases) under **Assets**. The SHA-256 checksum is attached alongside the download.
2. Install Minecraft **26.4.1**, Java **25+**, Fabric Loader **0.20.1+** and Fabric API for Minecraft 26.4.1.
3. Close Minecraft, remove the previous ExileUtilities JAR (and any separate Exiles shared-waypoints helper) from your instance's `mods` folder, and place the new JAR there.
4. Launch Fabric, press **Join MineBounds Exiles** on the title screen and type `/eu settings`.

> **Windows requirement:** The embedded wiki and website map display live MineBounds pages through the bundled [page host](src/main/java/exiles/pagehost). These views require 64-bit Windows and the [Microsoft Edge WebView2 Runtime](https://developer.microsoft.com/microsoft-edge/webview2/consumer/). The JAR includes Microsoft's signed WebView2 loader and no other Windows program. See the [requirements and troubleshooting notes](BUILDING.md). 

## Features

### Exiles map and minimap (beta)

The whole Exiles world is built into the mod, so there is nothing to explore first and no other map mod to install. Press **M** to open it, or **N** when Xaero's World Map or Charted is installed. Look at the world in **3D or 2D**: move and zoom it like any map, and drag with the right mouse button to rotate and tilt it.

> **Beta:** the map and minimap are new in 1.14.0. Please [report](https://github.com/intechscripted/ExileUtilities/issues) anything that looks wrong or runs slowly.

![Rotating and tilting Wardenfall in the 3D map.](docs/previews/map-3d.gif)

- **Areas light up.** The area under your mouse is highlighted, and the one you are in until you move the mouse. The others turn darker once you zoom in, or when you open a place.
- **Every place has details.** Click an icon for its drops, ores, shop items or flight routes, then choose **Set waypoint**. Click an item to see everywhere it comes from.
- **Search and layers.** Search for places, mobs, items and ores. **Map Layers** shows or hides each kind of place, and **My crafts** shows where to get what your pinned crafts still need. The details of a place open beside your search results.
- **Mine countdowns.** Each Elder Mine shows on the map when it opens or closes.
- **Your waypoints.** Double-click a place or any spot to make it your waypoint; it replaces the one you had. Press **K** to save the spot where you stand at once, or **B** to choose its name, colour and icon first. **Waypoints** at the top lists them all, so you can change or remove them. The places where you last died are saved as well.
- **Minimap.** Choose round or square, 3D or 2D, whether it turns with you, and an arrow or your head as the marker. Drag it anywhere and resize it like the timers.

![Clicking a place on the map to see its details and set a waypoint.](docs/previews/map-areas.gif)

![A new waypoint with its name, coordinates, colour and icon.](docs/previews/map-waypoint-icons.png)

If the 3D map makes your graphics card work too hard, set **Quality while it moves** to **Low** in **/eu settings > Map & minimap**. It looks the same standing still. Close up, trees turn see-through; **Trees up close** switches that off.

| 2D map | Minimap and timers |
| --- | --- |
| ![Wardenfall in the 2D map.](docs/previews/map-2d.jpg) | ![The minimap with the path line, above the mine timers.](docs/previews/minimap.png) |

**Already use Xaero's or Charted?** They stay your map. Switch with **Map to use** in **/eu settings > Map & minimap**; your destination comes along.

### Path line

Set a waypoint and a line on the ground shows a way you can walk, around walls, cliffs and deep drops instead of straight through them. It also shows on the minimap and the map. The line knows the ground you have already been to; dashes on the map cross places you have not visited yet, and the way fills in as you go. An arrow and a beam of light mark the destination too.

It works with the built-in map, Xaero's and Charted. Switch **Path on the ground**, **Path on maps**, **Direction arrow** and **Beam** on or off in **/eu settings > Waypoints**.

![The path line on the ground, with the arrow and beam at the destination.](docs/previews/path-line.gif)

### Wiki lookup

Hover an item in your inventory, container or supported `/unlocks` card and press **U**. Follow linked ingredients, use **Back** to return to the recipe, and close the panel with Esc. Press **F8** to browse the [wiki home](docs/screenshots/ingame-wiki.jpg), or search by name with `/eu wiki`.

![Follow an item's related wiki links and use Back to return.](docs/previews/wiki-lookup.gif)

### Auction house

Click a listing in the auction house, or point at any item and press **J**. Its prices appear around the server's own menu, which stays open where it was. Hold **Shift** while you click to open the server's own page for it instead.

- **Price check.** The usual, cheapest and average price of one, how many are listed and how many were listed in the last 24 hours. A bar tells you how far this listing is below or above the usual price.
- **Cheapest and Most recent.** Every listing of that item in two lists, with the price of each one and what you pay in total. Good deals are green.
- **Quick buy.** Press **Buy** on any row and it is bought, from the main menu too. The mod first checks that the item and price are still the same. If an item costs at least twice its usual price, the button asks you once more.
- **Refresh.** The round arrow in the corner loads the newest listings without leaving the menu. The one in the price check looks up the item again and marks what is new.
- **Price of each** is shown under piles in the main menu.
- **History.** To the left of the menu you see what you have **listed**, bought and sold, and for how much. Something you put up for sale says **Listed** until it sells. Click an entry to see what the item costs now. Items you bought show **You paid** in their tooltip, so you know where to price them.
- **Sold notification.** A short note tells you what sold and for how much. The server rarely says so itself, so when you open the auction house and your number of listings has changed, the mod looks through your listings once.
- **Durability.** Worn items show how much is left, such as **Dur 60%**. Below 75%, **Buy** asks for a second click.

![An item's price check with its cheapest and most recent listings around the auction house; seller names are hidden.](docs/previews/auction-prices.png)

<img src="docs/previews/auction-history.png" width="220" alt="The history with example listings, purchases and sales, and the price of one of each.">

**J** also works on items in your inventory and in the item list, and `/eu ah Waves Rod` searches by name. Switch **Price lists**, **Quick buy button**, **Price check on click** and **Sold notification** on or off in **/eu settings > Auction house**.

### Item list

Open your inventory or a container and every Exiles item is listed beside it. Search by name, or use `@bow` and `@rare` for a kind or rarity, `#boomer` for a merchant, mob or material, and `@craftable` for items with a recipe. Click an item for its stats, its recipe with what you already carry, where to get it, what it is needed for, and the crafting tables with their distance and direction. Click a table or merchant to set a waypoint. Drag the card anywhere by an empty part, and drag the square at its corner to resize it. **U** and **J** work on listed items too, and **R** opens the recipe of any item you hover.

- **Tabs** above the list show one kind of item, such as weapons, materials or tools.
- **Favourites.** Press **A** on an item, or click the star on its card, and it is in the tab with the star.
- **Highlight.** Double-click the search box, and matching items in your inventory or a chest stand out. Double-click again to stop.
- **Room for your minimap.** The list flows around the minimap and your other panels, so you can put them in any corner.

<img src="docs/previews/item-tabs.png" width="260" alt="The item list with its tabs, below a minimap in the top right corner.">

![The card of one item beside the inventory.](docs/previews/item-list.png)

### Pinned crafts

Right-click a craftable item in the list, or type `/eu craft Heavy Bow`, to pin it to your screen. The panel shows the whole chain, such as material + material = part, then part + material = final item, and counts what you carry as you play. Pin up to five crafts, choose how many of each, and move or resize the panel, and the mine timers, by dragging them in your inventory or under **/eu settings > Pinned crafts > Place and size**.

![A pinned craft with its steps and progress.](docs/previews/pinned-crafts.png)

### Item tooltips

Hover an item to see its runed crafting recipe, what it is needed for, and which mobs are known to drop it. Mob names are coloured by the drop tier for that item. Set each part to **Shown**, **Hold a key** or **Hidden** in **/eu settings > Item tooltips**. Use `/eu combat inspect Bogged Warrior` to read a mob's full drop list in chat.

![Mob drop sources for Windseed.](docs/previews/drop-source-list.png)

### Custom chat tabs and alerts

Separate trading, guild, private messages and events into tabs, or create your own. Rules can include and exclude keywords, users and categories; messages can appear in multiple tabs. Use per-tab timestamps and unread counts, configure alerts for keywords or personal mentions, and optionally filter matches from General. The last 10,000 messages are kept, so older ones no longer disappear when chat is busy, and they can carry across instances during your session.

![Switch between the General, Trading, Guild, Private Messages and Events chat tabs.](docs/previews/custom-chat-tabs.gif)

To configure, open `/eu settings` > **Chat & players** > **Rules, tabs and notebook** > **Chat manager**. Add a tab called Rogue Traders, set its include words to `Rogue Trader`, optionally enable **Show timestamps**, and save the rule.

### Chat filters

Keep General chat readable by hiding unwanted advertisements, repeated phrases or messages from selected players. Create rules with included and excluded words, usernames and message categories. Exact-word matching and protected categories give you more control over what gets hidden.

For example, open `/eu settings` > **Chat & players** > **Rules, tabs and notebook** > **Chat manager** > **Edit filters**. Create a rule called **Twitch Ads**, enter `twitch, kick` under **Include words**, enable it and save. Filtered messages are still available under **All** or **Hidden messages**, where you can inspect and reveal them.

![Chat filter editor showing an enabled Twitch Ads rule with twitch and kick as included words.](docs/previews/chat-filters.gif)

### Player utilities and private notes

Right-click a player head or display name in chat, even while composing a message, and choose **View profile** to open their profile immediately. Trade and teleport actions fill in the command with their account name. Edit it or press Enter to send. You can also copy their name, hide their messages or add a private note. Left-click the name for the server’s message shortcut. The notebook keeps notes and tags on your device and lets you search by name, tag or note text.

![A cropped section of the player context menu showing private note, hide messages and copy username.](docs/previews/player-utilities.png)

### Clickable chat coordinates

Right-click detected coordinates to copy them, open the location on your map, or create temporary and permanent waypoints. Left-click also works when the chat input is empty. Copying works on its own. Pins and the map work with the built-in map, Xaero's or Charted.

![Coordinate context menu with unrelated chat background removed.](docs/previews/chat-coordinate-menu.png)

### Website map

Press **F7** for the live map of the MineBounds website. A live cyan **You** marker shows your own location on the Exiles overworld map, with or without a map mod. The map centres near you on opening. Select **Find me** to recenter after panning, or switch **My location on the map** in the **Website** settings.

**Fullscreen troubleshooting:** If the map or wiki appears only when you tab out, open **/eu settings > Website** and set **Fullscreen** to **Windowed**. Minecraft switches back to fullscreen when you close the page. **Keep** keeps your usual display mode.

Choose a marker for more information. **Copy & navigate** sets the destination in one click, and an on-screen arrow leads you there.

![Open a map marker, choose Copy & navigate in Charted and follow the waypoint beam.](docs/previews/world-map.gif)

**Optional Xaero's Minimap integration:** adds the 336 Exiles locations to **Xaero's Minimap 26.6.4** in nine waypoint sets, such as **Exiles Mines** and **Exiles Bosses**. Pins within 100 blocks show on the minimap and in the world; **Xaero's World Map 1.47.5** shows them all. Pick a set in Xaero's, or render all sets to see everything. Switch groups on or off in **/eu settings > Waypoints**.

**Optional Charted integration:** use exactly **Charted 0.4.2+26.4**. It supports importing 336 locations into nine groups, shared waypoints across Exiles lobbies and filtering recognised lobby terrain from the main-world map. Other Charted versions prevent startup. The waypoint helper is included in the JAR.

> With ExileUtilities loaded, other-player markers are disabled in Charted and Xaero's mods **on every server**, along with Charted's player locator. Xaero's versions that the lock does not support stop the game at startup.

### Event and custom timers

Track when all six Elder Mines open and close directly on your HUD: Lakeside Grotto, Oceanic Cavern, Lair of Anubis, Magma Chamber, Warden's Sanctum and Depths of Despair. Show only the ones you want, move and resize the timers, choose the lead time, or create custom repeating timers. A slider sets how long before a mine opens it becomes your waypoint, from 1 minute to 1 hour. For example:

```text
/eu addtimer Boost 45m
/eu warning 30
/eu
```

![Mine event countdowns.](docs/previews/event-countdowns.png)

### Join button and auto reconnect

Press **Join MineBounds Exiles** on the title screen to connect straight away. When the server closes or restarts, switch on **Auto reconnect** on the disconnect screen and choose how many seconds to wait between tries.

### Settings

Everything is accessible from **/eu settings**. Type what you are looking for in the search at the top, or pick a section on the left: map & minimap, waypoints, item list, auction house, item tooltips, pinned crafts, mine timers, custom timers, keys, chat & players, general, or website. Every key of the mod can be changed under **Keys**. Your settings and waypoints are remembered on your computer, so a new instance or modpack with ExileUtilities starts with them. Switch **Remember for new installs** off under **General** if you do not want that.

![The settings with the search at the top and the sections on the left.](docs/previews/settings.png)

## Quick controls

| Key / command | Action |
| --- | --- |
| **U** | Wiki lookup for hovered item |
| **J** | Auction prices of the hovered item |
| **R** | Show the recipe of the hovered item |
| **A** | Add the hovered item to your favourites, or remove it |
| **M** | Open the Exiles map (**N** with Xaero's World Map or Charted) |
| **K** | Quick pin: save a waypoint where you stand at once |
| **B** | Add a waypoint here, with a name, colour and icon (with Xaero's or Charted: while you use this mod's map) |
| **[** / **]** | Zoom the minimap out or in |
| **F7** | Open the website map |
| **F8** | Open wiki |
| `Left Ctrl` | Hold to show tooltip parts in toggled mode |
| `/eu settings` | Mod settings |
| `/eu waypoints` | List, edit and remove your waypoints |
| `/eu mine <name>` | Set an Elder Mine as your waypoint |
| `/eu cancel` | Stop navigating |
| `/eu wiki <name>` | Search the wiki |
| `/eu ah <item>` | Search the auction house |
| `/eu craft <item>` | Pin or unpin a craft |
| `/eu combat inspect <mob>` | Read a mob's drops |
| `/eu addtimer <name> <time>` | Create a custom timer |
| `/eu` | Show current timers |

All commands support the `/exilestimer` alias in place of `/eu`. See the [full player guide](docs/PLAYER_GUIDE.md) for every command, copyable examples, keybinds, defaults and setup instructions. A [plain-text guide](docs/Features-and-Commands.txt) is available too.

## Open source and contributions

ExileUtilities is maintained by **Scr1ptd**.

- [Report a bug or suggest a feature](https://github.com/intechscripted/ExileUtilities/issues).
- [Build the mod from source](BUILDING.md), including the Windows page host and shared-waypoints helper.
- [Contribution guide](CONTRIBUTING.md).
- [Release workflow](RELEASING.md) for maintainers.
- [MIT licence](LICENSE) for the original ExileUtilities code and documentation; [third-party notes](THIRD_PARTY.md).

Gameplay previews have been cropped to show the relevant features. The project is an independent community mod and is not affiliated with MineBounds, Mojang, Microsoft or Charted; follow the rules of your server.

