package exiles.timers.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.SpriteContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The pixels of a block texture, for its average colour on the map. */
@Mixin(SpriteContents.class)
public interface SpriteImage {
    @Accessor("originalImage") NativeImage exilesImage();
}
