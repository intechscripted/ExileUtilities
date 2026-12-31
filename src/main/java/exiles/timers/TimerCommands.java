package exiles.timers;

import java.io.IOException;
import java.time.Instant;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.*;
import net.minecraft.network.chat.Component;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.*;
import static com.mojang.brigadier.arguments.IntegerArgumentType.*;

public final class TimerCommands implements ClientModInitializer {
    public void onInitializeClient() {
        exiles.pins.ChartedSupport.verifyCompatibility();
        exiles.pins.XaeroSupport.register();
        exiles.pins.DestinationGuide.register();
        exiles.paths.PathGuide.register();
        exiles.map.Surveyor.register();
        exiles.pages.PageScreen.register();
        KeptSettings.register();
        ClientCommandRegistrationCallback.EVENT.register((dispatcher,context)->registerCommands(dispatcher));
    }
    static void registerCommands(com.mojang.brigadier.CommandDispatcher<FabricClientCommandSource> dispatcher){
        for (String alias : new String[]{"eu", "exilestimer"}) {
        var root = literal(alias).executes(c -> {
            var cfg = Settings.active;
            for (var row : TimerList.entries(Instant.now().getEpochSecond(), -1))
                c.getSource().sendFeedback(Component.literal(row.text()));
            c.getSource().sendFeedback(Component.literal("Timer position: " + cfg.position() + " | warning: "
                    + (cfg.warning() < 0 ? "always" : cfg.warning() + " min")
                    + ". Open /eu settings to configure ExileUtilities."));
            return 1;
        });
        for (String page : new String[]{"worldmap", "wiki", "wiki/events"}) {
            String command = page.equals("worldmap") ? "map" : page.equals("wiki") ? "wiki" : "events";
            var branch=literal(command).executes(c -> { exiles.pages.PageScreen.open(page); return 1; });
            if(command.equals("wiki"))branch.then(argument("item",com.mojang.brigadier.arguments.StringArgumentType.greedyString())
                    .suggests((context,builder)->exiles.pages.WikiItems.suggest(builder)).executes(c->{
                var input=c.getArgument("item",String.class).strip();
                if(input.startsWith("\"")){
                    var reader=new com.mojang.brigadier.StringReader(input);
                    input=reader.readQuotedString();
                    reader.skipWhitespace();
                    if(reader.canRead()){c.getSource().sendError(Component.literal("Put the whole item name inside the quotes."));return 0;}
                }
                if(input.isBlank()){c.getSource().sendError(Component.literal("Enter an item name."));return 0;}
                exiles.pages.ItemWiki.openNamed(input);return 1;
            }));
            root.then(branch);
        }
        root.then(literal("ah").then(argument("item",com.mojang.brigadier.arguments.StringArgumentType.greedyString())
                .suggests((ctx,b)->exiles.pages.WikiItems.suggestItems(b))
                .executes(c->exiles.pages.AuctionSearch.open(c.getSource().getClient(),c.getArgument("item",String.class))?1:0)));
        root.then(literal("cancel").executes(c->{
            String error=exiles.pins.MapSupport.cancel();
            if(!error.isEmpty()){c.getSource().sendError(Component.literal(error));return 0;}
            c.getSource().sendFeedback(Component.literal("Destination cancelled."));
            return 1;
        }));
        root.then(literal("worldmap").executes(c->{exiles.pins.MapSupport.openMap();return 1;}));
        root.then(literal("waypoints").executes(c->{exiles.map.MapScreen.showWaypoints();return 1;}));
        root.then(literal("mine").then(argument("name",com.mojang.brigadier.arguments.StringArgumentType.greedyString())
                .suggests((ctx,b)->{for(var mine:Schedule.MINES)if(mine.name().toLowerCase(java.util.Locale.ROOT).startsWith(b.getRemainingLowerCase()))b.suggest(mine.name());return b.buildFuture();})
                .executes(c->{c.getSource().sendFeedback(Component.literal(exiles.map.MineAlarm.lead(c.getArgument("name",String.class).strip())));return 1;})));
        root.then(literal("settings").executes(c->{exiles.pages.PageScreen.openSettings();return 1;}));
        var position = literal("position");
        for (String corner : Settings.CORNERS)
            position.then(literal(corner).executes(c -> update(c.getSource(), Settings.active.withCorner(corner))));
        // Chat closes after the command runs, so open the Move screen on the next tick.
        position.then(literal("move").executes(c -> {
            var mc = c.getSource().getClient();
            mc.schedule(() -> mc.gui.setScreen(new MoveHudScreen(null)));
            return 1;
        }));
        root.then(position);
        root.then(literal("warning")
                .then(literal("always").executes(c -> update(c.getSource(), Settings.active.withWarning(-1))))
                .then(argument("minutes", integer(0, 300)).executes(c ->
                        update(c.getSource(), Settings.active.withWarning(getInteger(c, "minutes"))))));
        root.then(literal("addtimer").then(argument("name", com.mojang.brigadier.arguments.StringArgumentType.string())
                .then(argument("time", com.mojang.brigadier.arguments.StringArgumentType.greedyString()).executes(c -> {
                    String name = c.getArgument("name", String.class);
                    try { TimerList.custom.add(name, c.getArgument("time", String.class), Instant.now()); }
                    catch (IOException | IllegalArgumentException e) { c.getSource().sendError(Component.literal(e.getMessage())); return 0; }
                    c.getSource().sendFeedback(Component.literal("Added " + name + ". Use /eu to see its countdown."));
                    return 1;
                }))));
        root.then(literal("removetimer").then(argument("name", com.mojang.brigadier.arguments.StringArgumentType.string()).executes(c -> {
            String name = c.getArgument("name", String.class);
            try { TimerList.custom.remove(name); }
            catch (IOException | IllegalArgumentException e) { c.getSource().sendError(Component.literal(e.getMessage())); return 0; }
            c.getSource().sendFeedback(Component.literal("Removed " + name));
            return 1;
        })));
        exiles.combat.CombatHud.commands(root);
        exiles.combat.TipVisibility.commands(root);
        exiles.items.CraftPins.commands(root);
        dispatcher.register(root);
        }
    }

    private static int update(FabricClientCommandSource source, Settings settings) {
        try { settings.save(); }
        catch (IOException e) { source.sendError(Component.literal("Could not save timer settings: " + e.getMessage())); return 0; }
        source.sendFeedback(Component.literal("Mine timer saved: " + settings.position() + ", "
                + (settings.warning() == -1 ? "always visible" : settings.warning() + " min warning")));
        return 1;
    }
}


