package exiles.pins;

import net.fabricmc.loader.api.FabricLoader;

public final class ChartedSupport {
    public static final String REQUIRED = "Charted 0.4.2+26.4 is required to set a waypoint.";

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

    public static String chat(String name,int x,int y,int z,int color,boolean permanent,boolean open){
        return available()?MapPins.chat(name,x,y,z,color,permanent,open):REQUIRED;
    }

    public static String select(String payload) {
        return available() ? MapPins.select(payload) : REQUIRED;
    }
}
