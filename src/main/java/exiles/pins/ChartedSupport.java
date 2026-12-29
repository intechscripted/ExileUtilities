package exiles.pins;

import net.fabricmc.loader.api.FabricLoader;

public final class ChartedSupport {
    public static boolean available() {
        return supportedVersion() && FabricLoader.getInstance().isModLoaded("exiles_shared_waypoints");
    }

    static boolean supportedVersion() {
        return FabricLoader.getInstance().getModContainer("charted")
                    .map(mod -> mod.getMetadata().getVersion().getFriendlyString().equals("0.4.2+26.4"))
                    .orElse(false);
    }

    public static void verifyCompatibility() {
        if (FabricLoader.getInstance().isModLoaded("charted") && !supportedVersion()) {
            throw new IllegalStateException("The ExileUtilities player map lock requires Charted 0.4.2+26.4. Use that version or launch without Charted.");
        }
    }
}
