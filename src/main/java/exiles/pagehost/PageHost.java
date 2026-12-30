package exiles.pagehost;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

/**
 * Shows the website map or wiki over the game window with Microsoft's WebView2. The game starts this class in a Java process
 * of its own, so a problem in the browser cannot take the game down. The folder it runs in holds the browser's data.
 */
public final class PageHost {
    static final String LOADER = "WebView2Loader.dll";
    private static final Arena ALWAYS = Arena.global();
    private static final SymbolLookup USER = SymbolLookup.libraryLookup("user32", ALWAYS), OLE = SymbolLookup.libraryLookup("ole32", ALWAYS),
            GDI = SymbolLookup.libraryLookup("gdi32", ALWAYS), KERNEL = SymbolLookup.libraryLookup("kernel32", ALWAYS);
    private static final MethodHandle IS_WINDOW = Com.function(USER, "IsWindow", JAVA_INT, ADDRESS),
            CLIENT_AREA = Com.function(USER, "GetClientRect", JAVA_INT, ADDRESS, ADDRESS),
            MOVE = Com.function(USER, "MoveWindow", JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT),
            FOCUS = Com.function(USER, "SetFocus", ADDRESS, ADDRESS),
            POST = Com.function(USER, "PostThreadMessageW", JAVA_INT, JAVA_INT, JAVA_INT, JAVA_LONG, JAVA_LONG);
    private static final int TIMER = 0x113, STOP = 0x8000, ESCAPE = 27, KEY_DOWN = 0, DENY = 2, CANCEL_CERTIFICATE = 1;
    private static final int FILE_NOT_FOUND = 0x80070002;

    private final MemorySegment parent;
    private final String page, mapMods;
    private final int thread;
    private final Com com = new Com(this::fail);
    private MemorySegment window, controller, web;
    private int left, top, width, height;
    private volatile String location = "hide";
    private String sentLocation;
    /** True once the page has asked for something. The browser takes a message to a page that is still loading for a click by the player. */
    private boolean pageReady;
    private volatile boolean stopping;
    private String error;

    private PageHost(long parent, String page, String mapMods) throws Throwable {
        this.parent = MemorySegment.ofAddress(parent);
        this.page = page;
        this.mapMods = mapMods;
        thread = (int) Com.function(KERNEL, "GetCurrentThreadId", JAVA_INT).invokeExact();
    }

    public static void main(String[] args) {
        int code = 2;
        try {
            if (args.length == 3 && args[2].matches("none|charted|xaero|both") && PageRules.start(args[1])) {
                var host = new PageHost(Long.parseLong(args[0]), args[1], args[2]);
                String error = host.run();
                if (error == null) code = 0;
                else System.err.println(error);
            }
        } catch (Throwable e) { System.err.println(message(e)); }
        System.err.flush();
        Runtime.getRuntime().halt(code);
    }

    /** Returns what went wrong, or null once the player closes the page. */
    private String run() throws Throwable {
        if ((int) IS_WINDOW.invokeExact(parent) == 0) return "The game window is gone.";
        var before = (MemorySegment) Com.function(USER, "SetThreadDpiAwarenessContext", ADDRESS, ADDRESS).invokeExact(MemorySegment.ofAddress(-4));
        Com.check((int) Com.function(OLE, "CoInitializeEx", JAVA_INT, ADDRESS, JAVA_INT).invokeExact(MemorySegment.NULL, 2));
        createWindow();
        var reader = new Thread(this::readLocations, "Locations");
        reader.setDaemon(true);
        reader.start();
        // The timer belongs to the thread, because the window disappears together with the game's.
        long timer = (long) Com.function(USER, "SetTimer", JAVA_LONG, ADDRESS, JAVA_LONG, JAVA_INT, ADDRESS).invokeExact(MemorySegment.NULL, 0L, 100, MemorySegment.NULL);
        openBrowser();
        var next = Com.function(USER, "GetMessageW", JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, JAVA_INT);
        var translate = Com.function(USER, "TranslateMessage", JAVA_INT, ADDRESS);
        var dispatch = Com.function(USER, "DispatchMessageW", JAVA_LONG, ADDRESS);
        var message = ALWAYS.allocate(48, 8);
        while (!stopping && (int) next.invokeExact(message, MemorySegment.NULL, 0, 0) > 0) {
            int type = message.get(JAVA_INT, 8);
            if (message.get(ADDRESS, 0).address() == 0 && (type == TIMER || type == STOP)) {
                if (type == TIMER) { fit(); sendLocation(false); }
                continue;
            }
            int translated = (int) translate.invokeExact(message);
            long result = (long) dispatch.invokeExact(message);
        }
        if (controller != null) try { Com.call(controller, 24); } catch (Com.Failure ignored) { /* It closed with the window. */ }
        var focused = (MemorySegment) FOCUS.invokeExact(parent);
        return error;
    }

    private void createWindow() throws Throwable {
        var app = (MemorySegment) Com.function(KERNEL, "GetModuleHandleW", ADDRESS, ADDRESS).invokeExact(MemorySegment.NULL);
        var name = Com.text(ALWAYS, "ExileUtilitiesPage");
        var type = ALWAYS.allocate(80, 8);
        type.set(JAVA_INT, 0, 80);
        type.set(ADDRESS, 8, USER.findOrThrow("DefWindowProcW"));
        type.set(ADDRESS, 24, app);
        type.set(ADDRESS, 40, (MemorySegment) Com.function(USER, "LoadCursorW", ADDRESS, ADDRESS, ADDRESS).invokeExact(MemorySegment.NULL, MemorySegment.ofAddress(32512)));
        type.set(ADDRESS, 48, (MemorySegment) Com.function(GDI, "CreateSolidBrush", ADDRESS, JAVA_INT).invokeExact(0x221C13));
        type.set(ADDRESS, 64, name);
        short registered = (short) Com.function(USER, "RegisterClassExW", java.lang.foreign.ValueLayout.JAVA_SHORT, ADDRESS).invokeExact(type);
        // A visible child of the game window that leaves its own children and neighbours alone.
        window = (MemorySegment) Com.function(USER, "CreateWindowExW", ADDRESS, JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT,
                ADDRESS, ADDRESS, ADDRESS, ADDRESS).invokeExact(0, name, name, 0x56000000, 0, 0, 0, 0, parent, MemorySegment.NULL, app, MemorySegment.NULL);
        if (window.address() == 0) throw new IllegalStateException("The page could not be added to the game window.");
        fit();
    }

    private void openBrowser() throws Throwable {
        var data = Path.of("").toAbsolutePath();
        // Java's own library loading cannot open folders with letters from outside the system's language.
        var loader = (MemorySegment) Com.function(KERNEL, "LoadLibraryW", ADDRESS, ADDRESS).invokeExact(Com.text(ALWAYS, data.resolve(LOADER).toString()));
        if (loader.address() == 0) throw new IllegalStateException(LOADER + " could not be opened. Restart the game.");
        var start = (MemorySegment) Com.function(KERNEL, "GetProcAddress", ADDRESS, ADDRESS, ADDRESS)
                .invokeExact(loader, ALWAYS.allocateFrom("CreateCoreWebView2EnvironmentWithOptions"));
        var ready = com.then((code, browser) -> {
            Com.check(code);
            Com.keep(browser);
            Com.call(browser, 3, window, com.then((result, created) -> {
                Com.check(result);
                Com.keep(created);
                controller = created;
                prepare();
            }));
        });
        Com.check((int) Com.function(name -> java.util.Optional.of(start), "start", JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS)
                .invokeExact(MemorySegment.NULL, Com.text(ALWAYS, data.toString()), MemorySegment.NULL, ready));
    }

    /** Locks the browser down to the MineBounds map and wiki before it opens anything. */
    private void prepare() throws Throwable {
        web = Com.object(controller, 25);
        var settings = Com.object(web, 3);
        Com.set(settings, 16, 0); // Host objects
        Com.set(settings, 12, 0); // Developer tools
        Com.set(settings, 14, 0); // Context menus
        var settings4 = Com.as(settings, "cb56846c-4168-4d53-b04f-03b6d6796ff2");
        Com.set(settings4, 26, 0); // Password saving
        Com.set(settings4, 28, 0); // Autofill
        Com.release(settings4);
        Com.release(settings);
        var controller4 = Com.as(controller, "97d418d5-a426-4e49-a151-e1a10f327d9e");
        Com.set(controller4, 37, 0); // Dropped files
        Com.release(controller4);

        // The newest version has all functions of the earlier ones.
        var web27 = Com.as(web, "00fbe33b-8c07-517c-aa23-0ddd4b5f6fa0");
        com.listen(web, 23, args -> Com.set(args, 7, DENY)); // Camera, location and other permissions
        com.listen(web27, 133, args -> { Com.set(args, 4, 1); Com.set(args, 6, 1); }); // Screen capture
        com.listen(web27, 97, args -> Com.set(args, 7, 1)); // Password prompts
        com.listen(web27, 77, args -> { Com.set(args, 11, 1); Com.set(args, 13, 1); }); // Client certificates
        com.listen(web27, 106, args -> Com.set(args, 7, CANCEL_CERTIFICATE)); // Invalid certificates
        com.listen(web27, 117, args -> Com.set(args, 7, 1)); // Links to other programs
        com.listen(web27, 75, args -> Com.set(args, 5, 1)); // Downloads
        com.listen(web, 9, args -> pageReady = false); // A new page starts to load
        com.listen(web, 7, PageHost::checkAddress);
        com.listen(web, 17, PageHost::checkAddress); // Frames
        com.listen(web, 44, args -> newWindow(web27, args));
        com.listen(web, 13, args -> sendBackState());
        com.listen(web, 34, this::receive);
        com.listen(controller, 19, args -> {
            if (Com.number(args, 4) != ESCAPE || Com.number(args, 3) != KEY_DOWN) return;
            Com.set(args, 8, 1);
            stop();
        });
        fit();
        Com.set(controller, 4, 1);
        String script;
        try (var in = PageHost.class.getResourceAsStream("Panel.js")) { script = new String(in.readAllBytes(), StandardCharsets.UTF_8); }
        Com.call(web, 27, script.replace("/*EU_MAP_MODS*/'none'", "'" + mapMods + "'"), com.then((code, id) -> {
            Com.check(code);
            Com.set(web, 5, PageRules.ROOT + page);
            Com.set(controller, 12, 0);
        }));
    }
    private static void checkAddress(MemorySegment args) throws Throwable {
        boolean allowed = false;
        try { allowed = PageRules.allowed(Com.string(args, 3)); }
        finally { if (!allowed) Com.set(args, 8, 1); }
    }
    /** Copy & navigate opens a made-up address, which only counts after a real click on the map page itself. */
    private void newWindow(MemorySegment web27, MemorySegment args) throws Throwable {
        Com.set(args, 6, 1);
        if (stopping || Com.number(args, 8) == 0) return;
        String address = Com.string(args, 3), here = Com.string(web, 4);
        if (address.startsWith(PageRules.WAYPOINT)) {
            String waypoint = PageRules.waypoint(address);
            if (waypoint == null || mapMods.equals("none") || !PageRules.mapPage(here)) return;
            var args3 = Com.as(args, "842bed3c-6ad6-4dd9-b938-28c96667ad66");
            var frame = Com.object(args3, 12);
            Com.release(args3);
            if (frame.address() == 0) return;
            var frame2 = Com.as(frame, "56f85cfa-72c4-11ee-b962-0242ac120002");
            boolean main = Com.number(frame2, 6) == Com.number(web27, 121) && Com.string(frame, 4).equals(here);
            Com.release(frame2);
            Com.release(frame);
            if (!main) return;
            System.out.print("EU_PIN " + Base64.getEncoder().encodeToString(waypoint.getBytes(StandardCharsets.UTF_8)) + "\n");
            System.out.flush();
        } else if (PageRules.allowed(address)) Com.set(web, 5, address);
    }
    private void receive(MemorySegment args) throws Throwable {
        String from = Com.string(args, 3), here = Com.string(web, 4);
        if (stopping || !from.equals(here) || !PageRules.allowed(here)) return;
        pageReady = true;
        switch (Com.string(args, 4)) {
            case "\"get-location\"" -> sendLocation(true);
            case "\"get-back-state\"" -> sendBackState();
            case "\"wiki-back\"" -> { if (PageRules.wikiPage(here) && Com.number(web, 38) != 0) Com.call(web, 40); }
            case "\"close\"" -> stop();
            default -> { }
        }
    }
    private void sendBackState() throws Throwable {
        if (!stopping && pageReady && PageRules.allowed(Com.string(web, 4))) Com.set(web, 33, Com.number(web, 38) != 0 ? "back:yes" : "back:no");
    }
    private void sendLocation(boolean again) throws Throwable {
        if (stopping || !pageReady || !PageRules.mapPage(Com.string(web, 4))) { sentLocation = null; return; }
        String now = location;
        if (!again && now.equals(sentLocation)) return;
        Com.set(web, 33, now);
        sentLocation = now;
    }
    private void readLocations() {
        try (var in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.US_ASCII))) {
            for (String line; (line = in.readLine()) != null; ) if (PageRules.location(line)) location = line;
        } catch (IOException ignored) { /* Same as the end. */ }
        stop(); // The game has gone.
    }

    /** Keeps the page over the middle nine tenths of the game window. */
    private void fit() throws Throwable {
        if ((int) IS_WINDOW.invokeExact(parent) == 0) { stop(); return; }
        try (var arena = Arena.ofConfined()) {
            var area = arena.allocate(Com.RECT);
            if ((int) CLIENT_AREA.invokeExact(parent, area) == 0) return;
            int fullWidth = area.getAtIndex(JAVA_INT, 2), fullHeight = area.getAtIndex(JAVA_INT, 3), x = fullWidth / 20, y = fullHeight / 20;
            int w = Math.max(1, fullWidth - 2 * x), h = Math.max(1, fullHeight - 2 * y);
            if (x != left || y != top || w != width || h != height) {
                left = x; top = y; width = w; height = h;
                int moved = (int) MOVE.invokeExact(window, x, y, w, h, 1);
            }
        }
        if (controller != null) Com.set(controller, 6, width, height);
    }
    private void stop() {
        stopping = true;
        try { int posted = (int) POST.invokeExact(thread, STOP, 0L, 0L); } catch (Throwable ignored) { /* The timer notices as well. */ }
    }
    private void fail(Throwable e) {
        if (error == null && !stopping) error = message(e);
        stop();
    }
    private static String message(Throwable e) {
        if (e instanceof Com.Failure f && f.code == FILE_NOT_FOUND) return "Install Microsoft Edge WebView2 Runtime (Evergreen x64), then reopen this page.";
        if (e instanceof Com.Failure f && f.code == Com.NO_INTERFACE) return "Update Microsoft Edge WebView2 Runtime, then reopen this page.";
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }
}
