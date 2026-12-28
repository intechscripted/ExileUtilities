package exiles.combat;

import java.util.*;
import net.minecraft.client.Minecraft;

import net.minecraft.network.chat.Component;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.*;

import static com.mojang.brigadier.arguments.StringArgumentType.*;

public final class CombatHud {
    public static boolean on(Minecraft mc){
        if(mc==null)return false;
        var server=mc.getCurrentServer();
        if(mc.player==null || mc.level==null || server==null)return false;
        return server.ip.split(":",2)[0].equalsIgnoreCase("play.minebounds.com");
    }
    public static void commands(LiteralArgumentBuilder<FabricClientCommandSource> root){
        var cmd=literal("combat").executes(c->{
            c.getSource().sendFeedback(Component.literal("Use /eu combat inspect <mob> to list its drops in chat."));
            return 1;
        });
        cmd.then(literal("inspect").then(argument("mob",greedyString()).suggests((c,b)->{
            String prefix=b.getRemainingLowerCase();
            CombatStats.DATA.mobs().stream().map(CombatStats.Mob::name).filter(n->n.toLowerCase(Locale.ROOT).startsWith(prefix)).sorted().forEach(b::suggest);
            return b.buildFuture();
        }).executes(c->{
            var src=c.getSource();
            var mob=CombatStats.MOBS.names.get(CombatStats.clean(getString(c,"mob")));
            if(mob==null || !on(src.getClient())){src.sendError(Component.literal("Join Exiles and choose a listed mob."));return 0;}
            int[][] drops=LootBook.BY_MOB.getOrDefault(mob.name(),LootBook.EMPTY);
            src.sendFeedback(Component.literal(mob.name()+" · "+drops.length+" listed drops"));
            for(var drop:drops)src.sendFeedback(Component.literal(LootBook.DATA.items().get(drop[0]).name()+" · "+LootBook.TIERS[drop[1]]));
            return 1;
        })));
        root.then(cmd);
    }
}
