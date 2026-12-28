package exiles.mixin;

import exiles.SharedPins;
import java.nio.file.Path;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.charted.client.waypoint.Waypoints", remap = false)
abstract class WaypointMixin {
    @Redirect(method = "tick(Lnet/minecraft/client/Minecraft;)V",
        at = @At(value = "INVOKE", target = "Ljava/nio/file/Path;resolve(Ljava/lang/String;)Ljava/nio/file/Path;"),
        require = 1, allow = 1)
    private static Path exiles$resolve(Path directory, String filename) {
        return SharedPins.resolve(directory, filename);
    }

    @Inject(method = "absorb(Ljava/nio/file/Path;)V", at = @At("HEAD"), cancellable = true)
    private static void exiles$skipStaleCopies(Path file, CallbackInfo callback) {
        if (file != null && file.endsWith("waypoints.json") && SharedPins.isSection(file.getParent())
                && java.nio.file.Files.isRegularFile(file.getParent().getParent().resolve("exiles-shared-waypoints.json"))) {
            callback.cancel();
        }
    }
}
