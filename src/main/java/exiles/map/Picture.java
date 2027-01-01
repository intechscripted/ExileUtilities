package exiles.map;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.nio.ByteBuffer;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Pixels on the graphics card that are made while the game runs. Use it on the render thread only. */
final class Picture {
    private GpuTexture texture;
    private GpuTextureView view;

    /** Four bytes for each pixel: red, green, blue and alpha. */
    void put(ByteBuffer pixels, int width, int height) {
        var device = RenderSystem.getDevice();
        if (texture == null || texture.getWidth(0) != width || texture.getHeight(0) != height) {
            close();
            texture = device.createTexture(() -> "ExileUtilities map", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.RGBA8_UNORM, width, height, 1, 1);
            view = device.createTextureView(texture);
        }
        device.createCommandEncoder().writeToTexture(texture, pixels, 0, 0, 0, 0, width, height);
    }
    boolean ready() { return view != null; }
    void close() {
        if (view != null) view.close();
        if (texture != null) texture.close();
        view = null;
        texture = null;
    }
    /** Draws the part between these pixels of the picture, which may reach over its edge. */
    void draw(GuiGraphicsExtractor g, int left, int top, int right, int bottom, double fromX, double fromY, double toX, double toY) {
        if (view == null) return;
        double width = texture.getWidth(0), height = texture.getHeight(0);
        g.blit(view, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST), left, top, right, bottom, (float) (fromX / width), (float) (toX / width), (float) (fromY / height), (float) (toY / height));
    }
    /** Draws the picture turned around one of its pixels, which is at this place of the screen. One pixel of the screen shows this many of the picture. */
    void spin(GuiGraphicsExtractor g, int left, int top, int right, int bottom, double cx, double cy, double homeX, double homeY, double step, double yaw) {
        if (view == null) return;
        double width = texture.getWidth(0), height = texture.getHeight(0), cos = Math.cos(yaw), sin = Math.sin(yaw);
        var at = new float[8];
        for (int i = 0; i < 4; i++) {
            double x = (i < 2 ? left : right) - cx, y = (i == 0 || i == 3 ? top : bottom) - cy;
            at[i * 2] = (float) ((homeX + (x * cos + y * sin) * step) / width);
            at[i * 2 + 1] = (float) ((homeY + (y * cos - x * sin) * step) / height);
        }
        Shade.leaning(g, view, left, top, right, bottom, at);
    }
    /** Draws a picture with layers over the whole screen. */
    void turned(GuiGraphicsExtractor g, int width, int height, float[] corners, double slideX, double slideY, int color) {
        if (view != null) Shade.turned(g, view, width, height, corners, slideX, slideY, color);
    }
    /** The same for a picture of the map, where the alpha is the area. */
    void map(GuiGraphicsExtractor g, org.joml.Matrix3x2f pose, int left, int top, int right, int bottom, double fromX, double fromY, double toX, double toY, boolean soft, int color) {
        if (view == null) return;
        double width = texture.getWidth(0), height = texture.getHeight(0);
        Shade.squares(g, view, soft, pose, new float[]{left, top, right, bottom, (float) (fromX / width), (float) (fromY / height), (float) (toX / width), (float) (toY / height)}, 1, color,
                new net.minecraft.client.gui.navigation.ScreenRectangle(left, top, right - left, bottom - top).transformMaxBounds(pose).intersection(Shade.everywhere(g)));
    }
}
