# ExileUtilities 1.15.1

Know what you paid, see what sold, and never buy a broken item by accident.

## Auction house

- **Buy and sell history** to the left of the menu, with the price of one. Items you bought also show **You paid** in their tooltip, so you know where to price them.
- **Sold notification:** a short note says what sold and for how much. The server rarely announces sales, so when you open `/ah` and your number of listings has changed, the mod looks through your listings once. This also finds what sold while you were offline. Switch it off under **/eu settings > Item list**.
- **Durability** is shown on worn items, such as **Dur 60%**. Below 75%, **Buy** asks for a second click.
- **Fixed:** the **Browse** and **Back** buttons could stop working until you typed `/ah` again.

<img src="https://raw.githubusercontent.com/intechscripted/ExileUtilities/main/docs/previews/auction-history.png" width="220" alt="The history with example purchases and sales">

A listing that ended without a buyer cannot be told apart from a sale, so it is shown as sold too.

## Map (beta)

- **Edit the coordinates** of your saved waypoints: click **Waypoints**, then **Edit**. You can paste all three numbers at once.
- **3D map:** far fewer glitches while you turn, tilt and zoom.

![Editing a waypoint's name, coordinates and colour](https://raw.githubusercontent.com/intechscripted/ExileUtilities/main/docs/previews/map-edit-waypoint.png)

## Chat

- **Longer history:** the last 10,000 messages are kept instead of 100, so older ones no longer disappear when chat is busy. Choose up to 50,000 with **Messages kept** in the chat preferences.

## Updating

Download `ExileUtilities-1.15.1.jar` under Assets, close Minecraft and replace the previous ExileUtilities JAR in your instance's `mods` folder. Your settings and waypoints stay. Requirements are unchanged.

[Full player guide](https://github.com/intechscripted/ExileUtilities/blob/main/docs/PLAYER_GUIDE.md). The SHA-256 checksum is included in `SHA256SUMS.txt`.
