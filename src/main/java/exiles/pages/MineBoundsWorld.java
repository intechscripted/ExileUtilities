package exiles.pages;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelData;

public final class MineBoundsWorld {
    private MineBoundsWorld() {}

    public static boolean lobby(ClientLevel level) {
        if (level == null || level.dimension() != Level.OVERWORLD || level.getSeaLevel() != 63) return false;
        if (!onServer()) return false;
        var spawn = level.getLevelData().getRespawnData();
        // Do not record the hub during the interval between login and the spawn packet.
        if (spawn == null || spawn.equals(LevelData.RespawnData.DEFAULT)) return true;
        var pos = spawn.pos();
        return pos.getX() == 325 && pos.getY() == 75 && pos.getZ() == -200;
    }
    public static boolean onServer() {
        var server = Minecraft.getInstance().getCurrentServer();
        if (server == null) return false;
        String host = server.ip.split(":", 2)[0];
        return host.equalsIgnoreCase("play.minebounds.com") || host.equalsIgnoreCase("minebounds.com");
    }
}
