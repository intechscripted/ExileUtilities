package exiles.paths;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import xaero.lib.client.graphics.XaeroBufferProvider;
import xaero.map.WorldMap;
import xaero.map.element.MapElementGraphics;
import xaero.map.element.render.ElementReader;
import xaero.map.element.render.ElementRenderInfo;
import xaero.map.element.render.ElementRenderLocation;
import xaero.map.element.render.ElementRenderProvider;
import xaero.map.element.render.ElementRenderer;
import xaero.map.graphics.CustomRenderTypes;
import xaero.map.graphics.renderer.multitexture.MultiTextureRenderTypeRendererProvider;

/** The path on Xaero's World Map, below its waypoints. It is one element that sits in the middle of the view. */
public final class XaeroPathLayer extends ElementRenderer<Vec3, Object, XaeroPathLayer> {
    private XaeroPathLayer(Middle middle) { super(null, middle, new Reader()); }

    /** Returns false while the map still loads. */
    public static boolean add() {
        if (WorldMap.mapElementRenderHandler == null) return false;
        WorldMap.mapElementRenderHandler.add(new XaeroPathLayer(new Middle()));
        return true;
    }

    @Override public int getOrder() { return 50; }
    @Override public boolean shouldRender(ElementRenderLocation location, boolean shadow) { return !shadow && !MapLine.hidden(); }
    @Override public void preRender(ElementRenderInfo info, XaeroBufferProvider buffers, MultiTextureRenderTypeRendererProvider textures, boolean shadow) { ((Middle) provider).at = info.renderPos; }
    @Override public void postRender(ElementRenderInfo info, XaeroBufferProvider buffers, MultiTextureRenderTypeRendererProvider textures, boolean shadow) {}
    @Override public void renderElementShadow(Vec3 middle, boolean hovered, float scale, double partialX, double partialY, ElementRenderInfo info, MapElementGraphics g,
            XaeroBufferProvider buffers, MultiTextureRenderTypeRendererProvider textures) {}
    @Override public boolean renderElement(Vec3 middle, boolean hovered, double depth, float scale, double partialX, double partialY, ElementRenderInfo info, MapElementGraphics g,
            XaeroBufferProvider buffers, MultiTextureRenderTypeRendererProvider textures) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null || !level.dimension().equals(info.mapDimension)) return false;
        double halfX = mc.getWindow().getWidth() / 2.0, halfY = mc.getWindow().getHeight() / 2.0;
        g.flush();
        MinimapPath.lines(g.pose().last(), buffers, CustomRenderTypes.MAP_COLOR_OVERLAY, (x, y, z) -> new double[]{(x - middle.x) * info.scale + partialX, (z - middle.z) * info.scale + partialY},
                new MapLine.Frame(-halfX, -halfY, halfX, halfY), 4 * Math.max(1, info.screenSizeBasedScale));
        return false;
    }

    private static final class Middle extends ElementRenderProvider<Vec3, Object> {
        Vec3 at;
        private boolean given;
        @Override public void begin(ElementRenderLocation location, Object context) { given = false; }
        @Override public boolean hasNext(ElementRenderLocation location, Object context) { return !given && at != null; }
        @Override public Vec3 getNext(ElementRenderLocation location, Object context) { given = true; return at; }
        @Override public void end(ElementRenderLocation location, Object context) {}
    }
    private static final class Reader extends ElementReader<Vec3, Object, XaeroPathLayer> {
        @Override public boolean isHidden(Vec3 at, Object context) { return false; }
        @Override public double getRenderX(Vec3 at, Object context, float partial) { return at.x; }
        @Override public double getRenderZ(Vec3 at, Object context, float partial) { return at.z; }
        @Override public boolean isInteractable(ElementRenderLocation location, Vec3 at) { return false; }
        @Override public boolean isOnScreen(Vec3 at, double x, double z, int width, int height, double scale, double size, double dimension, Object context, float partial) { return true; }
        @Override public int getInteractionBoxLeft(Vec3 at, Object context, float partial) { return 0; }
        @Override public int getInteractionBoxRight(Vec3 at, Object context, float partial) { return 0; }
        @Override public int getInteractionBoxTop(Vec3 at, Object context, float partial) { return 0; }
        @Override public int getInteractionBoxBottom(Vec3 at, Object context, float partial) { return 0; }
        @Override public int getRenderBoxLeft(Vec3 at, Object context, float partial) { return 0; }
        @Override public int getRenderBoxRight(Vec3 at, Object context, float partial) { return 0; }
        @Override public int getRenderBoxTop(Vec3 at, Object context, float partial) { return 0; }
        @Override public int getRenderBoxBottom(Vec3 at, Object context, float partial) { return 0; }
        @Override public int getLeftSideLength(Vec3 at, Minecraft mc) { return 0; }
        @Override public String getMenuName(Vec3 at) { return ""; }
        @Override public String getFilterName(Vec3 at) { return ""; }
        @Override public int getMenuTextFillLeftPadding(Vec3 at) { return 0; }
        @Override public int getRightClickTitleBackgroundColor(Vec3 at) { return 0; }
        @Override public boolean shouldScaleBoxWithOptionalScale() { return false; }
    }
}
