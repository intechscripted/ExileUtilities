# ExileUtilities player guide

> Version 1.12.0 · Minecraft 26.4.1 · Fabric client mod for MineBounds Exiles

[Installation](#installation) · [Keybinds](#keybinds) · [Wiki and auction](#wiki-and-auction) · [Loot and timers](#loot-and-timers) · [Chat and players](#chat-and-players) · [Map and waypoints](#map-and-waypoints) · [Commands](#command-reference)

## Installation

1. Install Minecraft **26.4.1**, Java **25+**, Fabric Loader **0.20.1+**, and Fabric API for this Minecraft version.
2. Download `ExileUtilities-1.12.0.jar` from the [release assets](https://github.com/intechscripted/ExileUtilities/releases). Close Minecraft, remove older ExileUtilities JARs and place the new JAR in your instance's `mods` folder. The waypoint helper is bundled; remove a separately installed `exiles-shared-waypoints-1.0.0.jar`.
3. Launch Fabric, join `play.minebounds.com`, and run `/eu settings`.

The embedded wiki and map require 64-bit Windows and the [Microsoft Edge WebView2 Runtime (Evergreen x64)](https://developer.microsoft.com/microsoft-edge/webview2/consumer/). Version 1.11.11 bundles the SDK support libraries, so you do not need Visual Studio installed to use these features. Map mods are optional. ExileUtilities supports **Xaero's Minimap 26.6.4** with or without **Xaero's World Map 1.47.5**, and **Charted 0.4.2+26.4**. If Charted is installed it must be that exact version.

## Keybinds

| Default | Action |
| --- | --- |
| `F7` | Open the in-game world map |
| `F8` | Open the in-game wiki |
| `U` | Look up a hovered item in the wiki |
| `J` | Search the auction house for a hovered item |
| `Left Ctrl` | Hold to show item sources in toggled mode |
| Unbound | Utility settings, next chat tab, previous chat tab |

Rebind keys in `/eu settings` > **Key binds**, or Minecraft **Options > Controls > Key Binds > ExileUtilities**.

## Wiki and auction

- Hover an inventory or container item or a supported `/unlocks` card and press **U**. Follow linked ingredients and click **Back** to revisit the recipe. Press Esc or click outside the panel to close it.
- Press **F8** for the wiki home. Type part of a name after `/eu wiki`, select a suggestion with the arrow keys and use Tab to complete it. The bundled lookup index contains 900 items, 117 mobs and 5 boss guides. Use `mob:cod` to disambiguate the mob Cod.
- Hover an item and press **J**, or use `/eu ah <item>`. The mod opens and fills the recognised server auction search. If the server menu asks for confirmation, check the filled name and press Search. Esc cancels a pending lookup.
- Enable or disable these shortcuts from **Map & wiki** in `/eu settings`.

## Loot and timers

**Item sources:** Hover a recognised item to read its **Dropped by** list. Each coloured mob name indicates that mob's drop tier for the item. In `/eu settings` > **Loot**, choose shown, held-key (toggled), or hidden. `/eu combat inspect <mob>` lists the mob's known drops in chat.

**Mine events:** Lakeside Grotto and Oceanic Cavern have 30-minute openings every five hours. The HUD counts down to opening, then closing. By default it starts in the top-left under the booster area and shows closed events within 30 minutes of opening.

**Move the timers:** Open `/eu settings` > **Timers** > **Move timers**, or type `/eu position move`, and drag them anywhere on the screen. Arrow keys nudge them, and **Reset** puts them back. The **Position** button cycles through the four corners instead. In a corner, they move clear of Xaero's minimap.

**Custom timers:** Under `/eu settings` > **Timers**, use **Manage custom timers**, or run `/eu addtimer`. Set a delay, a repeating interval, a UK 24-hour clock time, or an opening duration. Timers use the clock and catch up after time offline.

## Chat and players

Open `/eu settings` > **Chat & players** for Chat manager, Player utilities, and Map & navigation.

### Chat tabs and timestamps

- Click a tab above chat; a plain-text draft stays in the input when switching. The selected tab is underlined, unread matches have a count, and arrows page through tabs.
- **All** includes locally filtered messages. **General** applies hide rules and tab rules that remove matches. Custom tabs can overlap; one message may match several. The Guild tab recognises the guild-channel tag, not public messages from guildmates.
- Use **Chat manager > Edit and reorder tabs** to create, edit or reorder tabs, including the built-in Trading, Guild, Private Messages and Events tabs. Enable **Show timestamps** in a rule and save it. All and General have their own switches. Timestamps are off by default and show local 24-hour arrival time.
- Chat preferences set the in-memory history limit (10–1,000; default 100). History may follow you across instances in a session; older messages keep their styling, but their actions become inactive.

### Filters and alerts

Use **Chat manager > Edit filters** to create rules based on words, phrases, included or excluded usernames and message categories. Separate entries with commas. Enable **Exact words** to match whole words; protected categories can be set in Chat preferences, and unclassified server messages are protected by default.

For example, create a rule named **Twitch Ads** with `twitch, kick` in **Include words**. Enable **Exact words** if you only want whole-word matches, enable the rule and save. Make sure **Chat filters** is on. General applies your rules; **All** still includes filtered messages. In **Hidden messages**, search by text, sender or rule, inspect why a message was hidden, or reveal it in chat.

[Chat filters demonstration](previews/chat-filters.gif).

Use **Edit alerts** for a phrase such as `Rogue Banker`. Choose sound, volume, accent colour, notification and cooldown. The unfocused-window option flashes the game window. Personal mentions has its own settings and starts off; recognised messages from yourself are skipped for keyword, mention and tab notifications.

### Player utilities and private notes

Right-click a player head or display name in MineBounds chat, including while composing a message. Standard hover cards and left-click actions remain available. **View profile** opens the player's profile immediately. **Request trade**, **Teleport to player** and **Invite player here** fill in `/trade <name>`, `/tpa <name>` or `/tpahere <name>` in the chat input without sending them; edit as needed and press Enter to send. Use the server's existing left-click shortcut to message the player. **Copy username**, **Hide messages** and **Private note** act locally.

Choose **Private note** or open **Player utilities > Player notebook**. Notes stay on your device; enter several lines, add comma-separated tags, and search by name, tag or note. Profiles with room for the note button also allow editing. A name-only offline note and a note for a known account are separate entries.

### Chat coordinates

Right-click underlined coordinates to copy them, open your map there or save a temporary or permanent waypoint. Left-click also works with an empty chat input. X/Z-only locations can open on the map; when saving, enter a height (Y). Saving pins needs Xaero's Minimap or Charted. Opening the map needs Xaero's World Map or Charted. Copying works on its own.

In Charted, saved pins go into the **Exiles · Chat** group. In Xaero's they go into your current waypoint set using the closest Xaero's colour, and a temporary pin disappears when you reach it. Existing permanent pins at the same position are detected. Under **Map & navigation**, configure pin colour and horizontal distance display.

## Map and waypoints

If the map or wiki appears only when you tab out of fullscreen, open **/eu settings > Map & wiki** and set **Page display** to **Windowed**. Minecraft switches back to fullscreen when you close the page. **As game** keeps your usual display mode.

The cyan **You** marker shows your own location on the embedded world map, with or without a map mod. The map centres near you when it opens. After panning away, select **Find me**. You can turn the marker off under **/eu settings > Map & wiki > Show my location**.

Press **F7** to search the world map; choose a marker for its details. With Xaero's Minimap or Charted installed, **Copy & navigate** copies the coordinates and immediately sets the destination, replacing the previous map destination. If both are installed, it is set in both. Without either, the button explains what to install.

**Direction arrow:** an arrow near the top of the screen, with the name and distance, leads you to your destination in Xaero's Minimap or Charted. It turns green when you face the right way. In Charted it follows whichever waypoint Charted is leading you to. Switch it on or off under **/eu settings > Map pins**, or use **/eu cancel** to stop navigating.

### Xaero's Minimap

ExileUtilities adds 336 locations to Xaero's Minimap in nine waypoint sets: Exiles Mines, Special Mines, Hostile Camps, Safe Camps, Bosses, NPCs & Shops, Flight Points, Portals and Spawn. There is nothing to import by hand; join Exiles and they appear.

- Pins within 100 blocks show on the minimap and in the world. Xaero's World Map shows all of them.
- Choose a set from Xaero's waypoint set menu, or turn on **Render All Waypoint Sets** to see every group at once.
- Mines A to Z and their flight points show the mine's letter. Other pins show the initials of their name, coloured by group.
- Your **Default** set is left alone. Pins that you edit or delete stay that way.
- Use **/eu settings > Map pins** to remove or add a group's set, or **Auto-import pins** to remove them all. Adding a group again restores its original pins. Your own waypoints in these sets are kept.
- A beacon beam marks destinations and temporary waypoints. The arrow follows the newest one. **/eu settings > Map pins > Beam** switches the beam off.
- A destination is saved in your current waypoint set and is removed when you reach it. Set it from the main Exiles world, not the network lobby.

> ExileUtilities disables other players on Xaero's Minimap and World Map **on every server**: the entity radar, tracked players and their switches. If a Xaero's version does not support the lock, the game stops at startup with a message.

### Charted

Optional Charted integration imports 336 locations into nine groups: mines, special mines, hostile camps, safe camps, bosses, NPCs & shops, flight points, portals and spawn. Select **Group** in Charted with an empty search. Groups start collapsed; imported pins appear within 100 blocks and show beams within 60 blocks.

Personal waypoints carry across Exiles lobbies by default. The **Map pins** settings tab controls imports, category visibility and **Cross-lobby book** (restart after changing it). Mapping pauses in the network lobby; the main-world map filters recognised blue lobby-island chunks and can restore complete main-world scans from history. Revisit unexplored areas to map them.

> ExileUtilities disables Charted's other-player radar and locator **on every server** while both mods are loaded. It validates the exact compatible Charted version at startup.

## Command reference

`/exilestimer` is an alias for `/eu`. Replace the placeholders in angle brackets with your own values and omit the brackets. Type each command into Minecraft chat.

### Settings, wiki and auction

| Command | Action |
| --- | --- |
| `/eu settings` | Open utility settings |
| `/eu cancel` | Cancel the current map destination |
| `/eu map` | Open the searchable world map |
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
| `/eu position move` | Drag the timers anywhere on the screen |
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

### Item sources

| Command | Action |
| --- | --- |
| `/eu sourcetips` | Check current tooltip mode |
| `/eu sourcetips shown` | Always show source mobs (default) |
| `/eu sourcetips toggled` | Show source mobs while the bound key is held |
| `/eu sourcetips hidden` | Hide the Dropped by section |
| `/eu combat` | Show the mob lookup command |
| `/eu combat inspect <mob>` | List a mob's drops and rarity tiers |

```text
/eu combat inspect Bogged Warrior
```

[Plain-text copy of the full guide](Features-and-Commands.txt) · [Back to README](../README.md)
