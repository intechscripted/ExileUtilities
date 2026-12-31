# ExileUtilities 1.14.0

The biggest update so far: our own map of the whole Exiles world, a line that shows you the way, and more.

## New: the Exiles map and minimap (beta)

The whole Exiles world is now built into the mod, in **3D and 2D**. There is nothing to explore first and no other map mod to install. Press **M** to open it, or **N** when Xaero's World Map or Charted is installed.

![Rotating and tilting Wardenfall in the 3D map](https://raw.githubusercontent.com/intechscripted/ExileUtilities/main/docs/previews/map-3d.gif)

- **Rotate, tilt and zoom** the world. Drag with the right mouse button to turn it.
- **Areas light up** under your mouse when you zoom in, or when you open a place there.
- **Click a place** for its drops, ores, shop items or flight routes, and set it as your waypoint.
- **Search** for places, mobs, items and ores, and choose what to see with **Map Layers**.
- **My crafts** shows where to get what your pinned crafts still need.
- **Elder Mine countdowns** right on the map.
- **Your waypoints in one list**, to edit or remove them.
- **A minimap** you can move and resize: round or square, 3D or 2D, with an arrow or your head as the marker.
- **3D quality:** High is the sharpest while the map moves. Choose Low if it makes your graphics card work too hard.

![Clicking a place to see its details and set a waypoint](https://raw.githubusercontent.com/intechscripted/ExileUtilities/main/docs/previews/map-areas.gif)

**This is a beta.** It will keep improving, so please [report](https://github.com/intechscripted/ExileUtilities/issues) anything that looks wrong or runs slowly. If you use Xaero's or Charted, they stay your map until you change **Map to use** in **/eu settings > Map & minimap**.

## New: a path line to your waypoint

Set a waypoint and a line on the ground shows a way you can walk, around walls, cliffs and deep drops. It is on the minimap and the map too, and works with the built-in map, Xaero's and Charted. The line knows the ground you have been to; dashes cross places you have not visited yet. Switch it on or off in **/eu settings > Waypoints**.

![The path line, arrow and beam](https://raw.githubusercontent.com/intechscripted/ExileUtilities/main/docs/previews/path-line.gif)

## Also new

- **A waypoint before a mine opens:** choose from 1 minute to 1 hour before, in **/eu settings > Mine timers**. If you already have a destination, chat asks first.
- **Arrow, beam and chat pins without another map mod.** They now work with the built-in map.
- **Your settings follow you:** a new instance or modpack on the same computer starts with your settings and waypoints. Switch **Remember for new installs** off under **General** if you do not want that.
- **New commands:** `/eu worldmap`, `/eu waypoints` and `/eu mine <name>`.

The MineBounds website map is still on **F7**.

## Updating

Download `ExileUtilities-1.14.0.jar` under Assets, close Minecraft and replace the previous ExileUtilities JAR in your instance's `mods` folder. The file is larger than before (44 MB), because the whole world is inside.

The embedded wiki and website map require 64-bit Windows and the [Microsoft Edge WebView2 Runtime (Evergreen x64)](https://developer.microsoft.com/microsoft-edge/webview2/consumer/). Other requirements are unchanged.

[Full player guide](https://github.com/intechscripted/ExileUtilities/blob/main/docs/PLAYER_GUIDE.md). The SHA-256 checksum is included in `SHA256SUMS.txt`.
