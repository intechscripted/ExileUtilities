package exiles.pages;

import java.io.*;
import java.nio.file.*;
import java.util.Locale;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.sdl.SDLProperties;
import org.lwjgl.sdl.SDLVideo;

public final class PageScreen extends Screen {
    private static KeyMapping mapKey, wikiKey, settingsKey;
    private static boolean settingsRequested;
    private static String requestedPage;
    /** One frame for each game tick. */
    public static final int FRAMES_BEHIND = 20;
    /** The page that covers the game. */
    private static PageScreen shown;
    private final String page;
    private Process host;
    private static final String LOADER="WebView2Loader.dll";
    private String error;
    private volatile String hostMessage;
    private boolean started;
    private boolean restoreFullscreen;
    private final java.util.concurrent.BlockingQueue<String> positions = new java.util.concurrent.ArrayBlockingQueue<>(1);
    private Thread positionWriter;
    private String previousPosition;
    private int locationTicks;

    private void updateLocation() {
        var mc = Minecraft.getInstance();
        String position = "hide";
        if (exiles.timers.Settings.active.enabled(exiles.timers.Settings.Feature.MAP_LOCATION)
                && mc.player != null && mc.level != null && MineBoundsWorld.onServer()
                && mc.level.dimension() == net.minecraft.world.level.Level.OVERWORLD && !MineBoundsWorld.lobby(mc.level)) {
            position = MapProjection.position(mc.player.getX(), mc.player.getY(), mc.player.getZ());
        }
        if (!position.equals(previousPosition)) {
            previousPosition = position;
            positions.clear();
            positions.offer(position);
        }
    }

    public static boolean showing() { return shown != null; }

    PageScreen(String page) {
        super(Component.literal(page.equals("worldmap") ? "MineBounds Map" : "Exiles Wiki"));
        this.page=page;
    }
    public static void register() {
        var category=KeyMapping.Category.register(net.minecraft.resources.Identifier.fromNamespaceAndPath("exiles_utilities","main"));
        exiles.combat.TipVisibility.registerKeys(category);
        // The item list sees clicks and keys first, so typing in its search box cannot open a page.
        JoinButton.register();
        Reconnect.register();
        exiles.items.HudMenu.register();
        exiles.items.ItemBrowser.register(category);
        ItemWiki.register(category);
        exiles.map.MapKeys.register(category);
        exiles.social.SocialChat.register(category);
        settingsKey=KeyMappingHelper.registerKeyMapping(new KeyMapping("key.exileutilities.settings",InputConstants.UNKNOWN.getValue(),category));
        mapKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.exileutilities.map", InputConstants.KEY_F7, category));
        wikiKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.exileutilities.wiki", InputConstants.KEY_F8, category));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            ItemWiki.tick(mc);
            AuctionSearch.tick(mc);
            if((settingsKey.consumeClick() && mc.gui.screen()==null) || settingsRequested){
                settingsRequested=false;
                if(exiles.combat.CombatHud.on(mc))mc.gui.setScreen(new exiles.timers.UtilitySettingsScreen());
                else if(mc.player!=null)mc.player.sendSystemMessage(Component.literal("Join Exiles to open utility settings."));
            }
            var cfg=exiles.timers.Settings.active;
            boolean map = mapKey.consumeClick() && cfg.enabled(exiles.timers.Settings.Feature.MAP_KEY);
            boolean wiki = wikiKey.consumeClick() && cfg.enabled(exiles.timers.Settings.Feature.WIKI_KEY);
            if (map || wiki) {
                if (mc.level != null && mc.gui.screen() == null) requestedPage = map ? "worldmap" : "wiki";
            }
            if (requestedPage != null) {
                String target = requestedPage;
                requestedPage = null;
                if (mc.level != null) mc.gui.setScreen(new PageScreen(target));
            }
        });
    }
    public static void open(String page) {
        requestedPage = page;
    }
    public static void openSettings(){settingsRequested=true;}

    @Override protected void init() {
        if (started) return;
        started = true;
        try {
            if (!System.getProperty("os.name","").toLowerCase(Locale.ROOT).startsWith("windows"))
                throw new IOException("This embedded view requires Windows.");
            if (!System.getProperty("os.arch","").equals("amd64"))
                throw new IOException("This embedded view requires 64-bit x64 Java.");
            var path=FabricLoader.getInstance().getGameDir().resolve("exileutilities/webview");
            Files.createDirectories(path);
            addLoader(path.resolve(LOADER));
            var mcWindow = Minecraft.getInstance();
            if (!exiles.timers.Settings.active.enabled(exiles.timers.Settings.Feature.KEEP_PAGE_FULLSCREEN)
                    && mcWindow.options.fullscreen().get()) {
                restoreFullscreen = true;
                mcWindow.options.fullscreen().set(false);
                mcWindow.getWindow().updateFullscreenIfChanged();
            }
            long hwnd=SDLProperties.SDL_GetPointerProperty(SDLVideo.SDL_GetWindowProperties(Minecraft.getInstance().getWindow().handle()), SDLVideo.SDL_PROP_WINDOW_WIN32_HWND_POINTER, 0L);
            host=startHost(path,hwnd);
            shown=this;
            Process running=host;
            positionWriter = Thread.ofVirtual().start(() -> {
                try (var writer = running.outputWriter(java.nio.charset.StandardCharsets.US_ASCII)) {
                    while (!Thread.currentThread().isInterrupted()) {
                        writer.write(positions.take());
                        writer.newLine();
                        writer.flush();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (IOException ignored) { /* The panel closed. */ }
            });
            Thread writerThread = positionWriter;
            running.onExit().thenRun(writerThread::interrupt);
            updateLocation();
            var connection=Minecraft.getInstance().getConnection();
            Thread.ofVirtual().start(()->{
                try(var stream=running.getErrorStream()){
                    byte[] message=stream.readNBytes(1024);
                    if(message.length>0)hostMessage=new String(message,java.nio.charset.StandardCharsets.UTF_8).strip();
                    stream.transferTo(OutputStream.nullOutputStream());
                }catch(IOException ignored){}
                finally{if(hostMessage==null)hostMessage="The embedded browser could not start."; }
            });
            Thread.ofVirtual().start(()->{
                try(var reader=running.inputReader(java.nio.charset.StandardCharsets.UTF_8)){
                    String line;
                    while((line=reader.readLine())!=null){
                        if(!line.startsWith("EU_PIN ") || line.length()>1024)continue;
                        String payload=new String(java.util.Base64.getDecoder().decode(line.substring(7)),java.nio.charset.StandardCharsets.UTF_8);
                        var mc=Minecraft.getInstance();
                        mc.execute(()->{
                            if((mc.gui.screen()!=this && !ItemWiki.owns(this)) || mc.player==null || mc.getConnection()!=connection)return;
                            String result;
                            try{result=exiles.pins.MapSupport.select(payload);}
                            catch(RuntimeException e){result="Could not set that waypoint.";}
                            mc.player.sendSystemMessage(Component.literal(result));
                        });
                    }
                }catch(IOException | IllegalArgumentException ignored){}
            });
        } catch(Exception e) {
            restorePageDisplay();
            error=e.getMessage();
        }
    }
    private void restorePageDisplay() {
        if (!restoreFullscreen) return;
        restoreFullscreen = false;
        var mc = Minecraft.getInstance();
        mc.options.fullscreen().set(true);
        // Let the next normal render update apply the change after the screen closes.
    }
    /** Microsoft's signed file that finds the WebView2 installed in Windows. */
    private static void addLoader(Path target) throws IOException {
        try(var in=PageScreen.class.getResourceAsStream("/native/windows/"+LOADER)){
            if(in==null)throw new IOException("Missing "+LOADER+" in the mod JAR. Reinstall ExileUtilities.");
            byte[] wanted=in.readAllBytes();
            if(!Files.isRegularFile(target) || !java.util.Arrays.equals(Files.readAllBytes(target),wanted))Files.write(target,wanted);
        }
    }
    /** Runs {@link exiles.pagehost.PageHost} from the mod JAR with the game's own Java. */
    private Process startHost(Path folder,long window) throws IOException {
        folder=folder.toRealPath();
        var bin=Path.of(System.getProperty("java.home"),"bin");
        var program=bin.resolve("java.exe");
        if(!Files.isRegularFile(program))program=bin.resolve("javaw.exe");
        var jar=FabricLoader.getInstance().getModContainer("exiles_utilities").orElseThrow().getOrigin().getPaths().getFirst().toRealPath();
        // Java cannot read every letter in a folder name from its command line. A path from here to the mods folder avoids those names.
        String mod=jar.getRoot().equals(folder.getRoot())?folder.relativize(jar).toString():jar.toString();
        var command=new ProcessBuilder(program.toString(),"-Xmx64m","-XX:+UseSerialGC","-XX:TieredStopAtLevel=1","-XX:-UsePerfData",
                "--enable-native-access=ALL-UNNAMED","-cp",mod,"exiles.pagehost.PageHost",
                Long.toString(window),page,exiles.pins.MapSupport.installed()).directory(folder.toFile());
        // Options meant for the game would slow the page down or print into its messages.
        command.environment().keySet().removeAll(java.util.List.of("JAVA_TOOL_OPTIONS","_JAVA_OPTIONS","JDK_JAVA_OPTIONS"));
        return command.start();
    }
    @Override public void tick() {
        if(host==null) return;
        if(host.isAlive()) {
            if (++locationTicks >= 4) {
                locationTicks = 0;
                updateLocation();
            }
            return;
        }
        if(host.exitValue()==0) { onClose();return; }
        if(hostMessage==null)return;
        restorePageDisplay();
        error=hostMessage;
        host=null;
        if(shown==this)shown=null;
    }
    @Override public void removed() {
        if(shown==this)shown=null;
        if(positionWriter!=null)positionWriter.interrupt();
        if(host!=null && host.isAlive())host.destroy();
        restorePageDisplay();
        super.removed();
    }
    @Override public void onClose(){
        if(ItemWiki.owns(this))ItemWiki.close();
        else super.onClose();
    }
    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double x = event.x(), y = event.y();
        if (x < width * .05 || x >= width * .95 || y < height * .05 || y >= height * .95) {
            onClose();
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        var font=Minecraft.getInstance().font;
        g.fill(width/20,height/20,width-width/20,height-height/20,0xff111d25);
        g.centeredText(font,getTitle(),width/2,height/2-16,0xfff2f8fa);
        g.centeredText(font,error==null?"Opening…":error,width/2,height/2+2,0xffb8cbd4);
        g.centeredText(font,"Esc to return",width/2,height/2+22,0xff8ca5ae);
    }
}





