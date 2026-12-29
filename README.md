# ExileUtilities

ExileUtilities is an open-source, client-side Fabric mod for MineBounds Exiles. Look up items and auction listings without leaving Minecraft, find out where loot drops, organise chat, track timed events and navigate the world.

**Minecraft 26.4.1** · **Fabric** · **MIT-licensed code**

[![Mod JAR downloads](https://raw.githubusercontent.com/intechscripted/ExileUtilities/download-stats/downloads.svg "Mod JAR downloads across published releases; refreshed hourly")](https://github.com/intechscripted/ExileUtilities/releases)

[**Download the mod**](https://github.com/intechscripted/ExileUtilities/releases) · [Installation](#installation) · [Features](#features) · [Player guide and commands](docs/PLAYER_GUIDE.md)

## Installation

1. Download **ExileUtilities-1.12.0.jar** from [Releases](https://github.com/intechscripted/ExileUtilities/releases) under **Assets**. The SHA-256 checksum is attached alongside the download.
2. Install Minecraft **26.4.1**, Java **25+**, Fabric Loader **0.20.1+** and Fabric API for Minecraft 26.4.1.
3. Close Minecraft, remove the previous ExileUtilities JAR (and any separate Exiles shared-waypoints helper) from your instance's `mods` folder, and place the new JAR there.
4. Launch Fabric, join `play.minebounds.com` and type `/eu settings`.

> **Windows requirement:** The embedded wiki and map display live MineBounds pages through the bundled [Windows page host](src/pagehost). These views require 64-bit Windows and the [Microsoft Edge WebView2 Runtime](https://developer.microsoft.com/microsoft-edge/webview2/consumer/). The JAR includes the desktop support files. See the [requirements and troubleshooting notes](BUILDING.md). 

## Features

### Wiki lookup

Hover an item in your inventory, container or supported `/unlocks` card and press **U**. Follow linked ingredients, use **Back** to return to the recipe, and close the panel with Esc. Press **F8** to browse the [wiki home](docs/screenshots/ingame-wiki.jpg), or search by name with `/eu wiki`.

![Follow an item's related wiki links and use Back to return.](docs/previews/wiki-lookup.gif)

### Auction house lookup

Hover an item and press **J** to open the auction house, fill in its name and start the search. You can also search by name using `/eu ah Waves Rod`. If the live server menu asks for confirmation, check the search and submit it.

![Check current auction listings for a hovered item; seller names are hidden.](docs/previews/auction-house.gif)

### Item drop sources

See exactly which mobs are known to drop an item by hovering it. Names are coloured by the drop tier for that item. Show sources all the time, only while holding a key, or hide them. Use `/eu combat inspect Bogged Warrior` to read a mob's full drop list in chat.

![Mob drop sources for Windseed.](docs/previews/drop-source-list.png)

### Custom chat tabs and alerts

Separate trading, guild, private messages and events into tabs, or create your own. Rules can include and exclude keywords, users and categories; messages can appear in multiple tabs. Use per-tab timestamps and unread counts, configure alerts for keywords or personal mentions, and optionally filter matches from General. History can carry across instances during your session.

![Switch between the General, Trading, Guild, Private Messages and Events chat tabs.](docs/previews/custom-chat-tabs.gif)

To configure, open `/eu settings` > **Chat & players** > **Chat manager**. Add a tab called Rogue Traders, set its include words to `Rogue Trader`, optionally enable **Show timestamps**, and save the rule.

### Chat filters

Keep General chat readable by hiding unwanted advertisements, repeated phrases or messages from selected players. Create rules with included and excluded words, usernames and message categories. Exact-word matching and protected categories give you more control over what gets hidden.

For example, open `/eu settings` > **Chat & players** > **Chat manager** > **Edit filters**. Create a rule called **Twitch Ads**, enter `twitch, kick` under **Include words**, enable it and save. Filtered messages are still available under **All** or **Hidden messages**, where you can inspect and reveal them.

![Chat filter editor showing an enabled Twitch Ads rule with twitch and kick as included words.](docs/previews/chat-filters.gif)

### Player utilities and private notes

Right-click a player head or display name in chat, even while composing a message, and choose **View profile** to open their profile immediately. Trade and teleport actions fill in the command with their account name. Edit it or press Enter to send. You can also copy their name, hide their messages or add a private note. Left-click the name for the server’s message shortcut. The notebook keeps notes and tags on your device and lets you search by name, tag or note text.

![A cropped section of the player context menu showing private note, hide messages and copy username.](docs/previews/player-utilities.png)

### Clickable chat coordinates

Right-click detected coordinates to copy them, open the location on your map, or create temporary and permanent waypoints. Left-click also works when the chat input is empty. Copying works on its own. Creating pins needs Xaero's Minimap or Charted, and opening the map needs Xaero's World Map or Charted.

![Coordinate context menu with unrelated chat background removed.](docs/previews/chat-coordinate-menu.png)

### World map and navigation

A live cyan **You** marker shows your own location on the Exiles overworld map, with or without a map mod. The map centres near you on opening. Select **Find me** to recenter after panning, or toggle **Show my location** in **Map & wiki** settings.

**Fullscreen troubleshooting:** If the map or wiki appears only when you tab out, open **/eu settings > Map & wiki** and set **Page display** to **Windowed**. Minecraft switches back to fullscreen when you close the page. **As game** keeps your usual display mode.

Press **F7** to search the live world map and choose a marker for more information. With Xaero's Minimap or Charted installed, **Copy & navigate** sets the destination in one click, and an on-screen arrow leads you there.

![Open a map marker, choose Copy & navigate in Charted and follow the waypoint beam.](docs/previews/world-map.gif)

**Optional Xaero's Minimap integration:** adds the 336 Exiles locations to **Xaero's Minimap 26.6.4** in nine waypoint sets, such as **Exiles Mines** and **Exiles Bosses**. Pins within 100 blocks show on the minimap and in the world; **Xaero's World Map 1.47.5** shows them all. Pick a set in Xaero's, or render all sets to see everything. Switch groups on or off in **/eu settings > Map pins**.

**Optional Charted integration:** use exactly **Charted 0.4.2+26.4**. It supports importing 336 locations into nine groups, shared waypoints across Exiles lobbies and filtering recognised lobby terrain from the main-world map. Other Charted versions prevent startup. The waypoint helper is included in the JAR.

> With ExileUtilities loaded, other-player markers are disabled in Charted and Xaero's mods **on every server**, along with Charted's player locator. Xaero's versions that the lock does not support stop the game at startup.

### Event and custom timers

Track the Lakeside Grotto and Oceanic Cavern openings and closing times directly on your HUD. Choose the display corner and lead time, or create custom repeating timers. For example:

```text
/eu addtimer Boost 45m
/eu warning 30
/eu
```

![Mine event countdowns.](docs/previews/event-countdowns.png)

### Settings

Everything is accessible from **/eu settings**. Change keyboard shortcuts, source tooltip mode, timer layout, map/wiki shortcuts, optional Xaero's and Charted pins, chat rules, filters, alerts and player utilities.

![The settings screen switches between Timers, Loot, Map & wiki and Charted.](docs/previews/settings.gif)

## Quick controls

| Key / command | Action |
| --- | --- |
| **U** | Wiki lookup for hovered item |
| **J** | Auction lookup for hovered item |
| **F7** | Open world map |
| **F8** | Open wiki |
| `Left Ctrl` | Hold to show item sources in toggled mode |
| `/eu settings` | Mod settings |
| `/eu wiki <name>` | Search the wiki |
| `/eu ah <item>` | Search the auction house |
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

