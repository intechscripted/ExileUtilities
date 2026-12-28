package exiles.timers.mixin;
import exiles.pins.MapPins;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(targets="com.charted.client.waypoint.Waypoints",remap=false)
abstract class ChartedBookHook {
    @Inject(method="tick(Lnet/minecraft/client/Minecraft;)V",at=@At("TAIL"))
    private static void exilesSyncLocations(Minecraft mc,CallbackInfo ci){MapPins.sync();}
}
