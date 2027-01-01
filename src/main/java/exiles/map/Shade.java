package exiles.map;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import exiles.timers.mixin.GuiInside;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.pipeline.variant.GuiRenderPipelineVariant;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;

/**
 * Puts pictures of the map on the screen. The alpha of their pixels says which area they belong to and how far its border is,
 * so the graphics card can let one area stand out without a new picture.
 */
final class Shade {
    /** Nothing stands out. */
    static final int EVEN = 0;
    private static final RenderPipeline PIPELINE = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET).withLocation(name("pipeline/map"))
            .withBindGroupLayout(BindGroupLayouts.PROJECTION).withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS).withBindGroupLayout(BindGroupLayouts.SAMPLER0)
            .withVertexShader("core/position_tex_color").withFragmentShader(name("core/map")).withColorTargetState(GuiRenderPipelineVariant.TEXTURED.colorTargetState())
            .withPrimitiveTopology(PrimitiveTopology.QUADS).withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR).build();
    private static final GuiPipeline MAP = GuiPipeline.of(() -> PIPELINE);
    private static final RenderPipeline TURNED_PIPELINE = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET).withLocation(name("pipeline/map_turned"))
            .withBindGroupLayout(BindGroupLayouts.PROJECTION).withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS).withBindGroupLayout(BindGroupLayouts.SAMPLER0)
            .withVertexShader(name("core/map_turned")).withFragmentShader(name("core/map_turned")).withColorTargetState(GuiRenderPipelineVariant.TEXTURED.colorTargetState())
            .withPrimitiveTopology(PrimitiveTopology.QUADS).withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_LIGHTMAP_COLOR).build();
    private static final GuiPipeline TURNED = GuiPipeline.of(() -> TURNED_PIPELINE);

    private static final RenderPipeline.Snippet SCENE_BASE = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
            .withBindGroupLayout(BindGroupLayouts.PROJECTION).withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withVertexShader("core/position_tex_color").withFragmentShader(name("core/map_scene")).withColorTargetState(GuiRenderPipelineVariant.TEXTURED.colorTargetState())
            .withPrimitiveTopology(PrimitiveTopology.QUADS).withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR).buildSnippet();
    private static final RenderPipeline SCENE_PIPELINE = RenderPipeline.builder(SCENE_BASE).withLocation(name("pipeline/map_scene")).withBindGroupLayout(BindGroupLayouts.SAMPLER0).build(),
            LEAFY_PIPELINE = RenderPipeline.builder(SCENE_BASE).withLocation(name("pipeline/map_scene_leaves")).withBindGroupLayout(BindGroupLayouts.SAMPLER0_SAMPLER1).withShaderDefine("LEAVES").build();
    private static final GuiPipeline SCENE = GuiPipeline.of(() -> SCENE_PIPELINE), LEAFY = GuiPipeline.of(() -> LEAFY_PIPELINE);

    private Shade() {}
    private static Identifier name(String path) { return Identifier.fromNamespaceAndPath("exiles_utilities", path); }

    /** One area stands out by this much, from 0 to 1, the rest gets this much darker, and its border glows this strongly. It takes the place of another one, and the change is from 0 to 1. */
    static int area(int number, int before, double change, double much, double dark, double glow) { return (int) Math.ceil(Math.clamp(much, 0, 1) * 15) << 28 | (int) Math.round(Math.clamp(dark, 0, 1) * 15) << 24 | (before << 4 | number) << 16 | whole(glow) << 8 | whole(change); }
    /** For a rough picture: whether it stays clear where it does not know what is there. This takes the last bit of the glow. */
    static int gaps(int color, boolean on) { return color & ~0x100 | (on ? 0x100 : 0); }
    private static int whole(double part) { return (int) Math.round(Math.clamp(part, 0, 1) * 255); }

    /** A rough picture over the whole screen. The corners are places in it for the highest things, and the slide leads from there to the lowest. */
    private record Turned(GuiPipeline pipeline, TextureSetup textureSetup, Matrix3x2fc pose, int width, int height, float[] corners, int slideX, int slideY, int color, ScreenRectangle bounds) implements GuiElementRenderState {
        @Override public ScreenRectangle scissorArea() { return null; }
        @Override public void buildVertices(VertexConsumer to) {
            for (int i = 0; i < 4; i++) to.addVertexWith2DPose(pose, i < 2 ? 0 : width, i == 0 || i == 3 ? 0 : height).setUv(corners[i * 2], corners[i * 2 + 1]).setUv2(slideX, slideY).setColor(color);
        }
    }
    static void turned(GuiGraphicsExtractor g, GpuTextureView texture, int width, int height, float[] corners, double slideX, double slideY, int color) {
        var setup = TextureSetup.singleTexture(texture, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        ((GuiInside) g).exilesState().addGuiElement(new Turned(TURNED, setup, new Matrix3x2f(g.pose()), width, height, corners, part(slideX), part(slideY), color, everywhere(g)));
    }
    /** Gets the programs for the picture below ready with one that covers nothing, because that takes longer than a frame. */
    static void warm(GuiGraphicsExtractor g, GpuTextureView any) {
        scene(g, any, null, 0, 0, 0);
        scene(g, any, any, 0, 0, 0);
    }
    /** A picture over the whole screen that has several pixels for each one on it. The leaves may have their own one, which lies on top. */
    static void scene(GuiGraphicsExtractor g, GpuTextureView texture, GpuTextureView leaves, int width, int height, int color) {
        var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        var setup = leaves == null ? TextureSetup.singleTexture(texture, sampler) : new TextureSetup(texture, leaves, null, sampler, sampler, null);
        ((GuiInside) g).exilesState().addGuiElement(new Squares(leaves == null ? SCENE : LEAFY, setup, new Matrix3x2f(g.pose()), new float[]{0, 0, width, height, 0, 0, 1, 1}, 1, color, everywhere(g)));
    }
    private static int part(double slide) { return Math.clamp(Math.round(slide * 16384), -32767, 32767); }

    /** Many squares of one texture. Each has its left, top, right and bottom edge on the screen, and then in the texture from 0 to 1. */
    private record Squares(GuiPipeline pipeline, TextureSetup textureSetup, Matrix3x2fc pose, float[] all, int count, int color, ScreenRectangle bounds) implements GuiElementRenderState {
        @Override public ScreenRectangle scissorArea() { return null; }
        @Override public void buildVertices(VertexConsumer to) {
            for (int i = 0; i < count * 8; i += 8) {
                to.addVertexWith2DPose(pose, all[i], all[i + 1]).setUv(all[i + 4], all[i + 5]).setColor(color);
                to.addVertexWith2DPose(pose, all[i], all[i + 3]).setUv(all[i + 4], all[i + 7]).setColor(color);
                to.addVertexWith2DPose(pose, all[i + 2], all[i + 3]).setUv(all[i + 6], all[i + 7]).setColor(color);
                to.addVertexWith2DPose(pose, all[i + 2], all[i + 1]).setUv(all[i + 6], all[i + 5]).setColor(color);
            }
        }
    }
    static void squares(GuiGraphicsExtractor g, GpuTextureView texture, boolean soft, Matrix3x2fc pose, float[] all, int count, int color, ScreenRectangle bounds) {
        if (count == 0) return;
        var setup = TextureSetup.singleTexture(texture, RenderSystem.getSamplerCache().getClampToEdge(soft ? FilterMode.LINEAR : FilterMode.NEAREST));
        ((GuiInside) g).exilesState().addGuiElement(new Squares(MAP, setup, pose, all, count, color, bounds));
    }

    /** A part of the screen that shows a turned piece of a picture. The places in the picture belong to the left top, left bottom, right bottom and right top corner. */
    private record Leaning(GuiPipeline pipeline, TextureSetup textureSetup, Matrix3x2fc pose, int left, int top, int right, int bottom, float[] at, ScreenRectangle bounds) implements GuiElementRenderState {
        @Override public ScreenRectangle scissorArea() { return null; }
        @Override public void buildVertices(VertexConsumer to) {
            for (int i = 0; i < 4; i++) to.addVertexWith2DPose(pose, i < 2 ? left : right, i == 0 || i == 3 ? top : bottom).setUv(at[i * 2], at[i * 2 + 1]).setColor(EVEN);
        }
    }
    static void leaning(GuiGraphicsExtractor g, GpuTextureView texture, int left, int top, int right, int bottom, float[] at) {
        var pose = new Matrix3x2f(g.pose());
        ((GuiInside) g).exilesState().addGuiElement(new Leaning(MAP, TextureSetup.singleTexture(texture, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR)), pose, left, top, right, bottom, at,
                new ScreenRectangle(left, top, right - left, bottom - top).transformMaxBounds(pose).intersection(everywhere(g))));
    }

    /** Light that rises from the ground and fades. Each piece has both ends of its foot. */
    private record Curtain(GuiPipeline pipeline, TextureSetup textureSetup, Matrix3x2fc pose, float[] all, int count, float high, int color, ScreenRectangle bounds) implements GuiElementRenderState {
        @Override public ScreenRectangle scissorArea() { return null; }
        @Override public void buildVertices(VertexConsumer to) {
            int gone = color & 0xFFFFFF;
            for (int i = 0; i < count * 4; i += 4) {
                to.addVertexWith2DPose(pose, all[i], all[i + 1] - high).setColor(gone);
                to.addVertexWith2DPose(pose, all[i], all[i + 1]).setColor(color);
                to.addVertexWith2DPose(pose, all[i + 2], all[i + 3]).setColor(color);
                to.addVertexWith2DPose(pose, all[i + 2], all[i + 3] - high).setColor(gone);
            }
        }
    }
    static void curtain(GuiGraphicsExtractor g, float[] all, int count, float high, int color) {
        if (count > 0) ((GuiInside) g).exilesState().addGuiElement(new Curtain(GuiPipeline.DEFAULT, TextureSetup.noTexture(), new Matrix3x2f(g.pose()), all, count, high, color, everywhere(g)));
    }
    static ScreenRectangle everywhere(GuiGraphicsExtractor g) { return new ScreenRectangle(0, 0, g.guiWidth(), g.guiHeight()); }
}