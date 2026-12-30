package exiles.pagehost;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;
import static java.lang.foreign.ValueLayout.JAVA_LONG_UNALIGNED;

/** Calls Windows component objects. A method is named by its position in the object's table, which never changes. */
final class Com {
    static final StructLayout RECT = MemoryLayout.structLayout(JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT);
    static final int NO_INTERFACE = 0x80004002;
    private static final int RELEASE = 2, ADD_REF = 1;
    private static final Linker LINKER = Linker.nativeLinker();
    private static final MethodHandle CALL = method(), CALL_INT = method(JAVA_INT), CALL_POINTER = method(ADDRESS),
            CALL_POINTERS = method(ADDRESS, ADDRESS), CALL_RECT = method(RECT);
    private static final MethodHandle FREE = function(SymbolLookup.libraryLookup("ole32", Arena.global()), "CoTaskMemFree", null, ADDRESS);

    static final class Failure extends RuntimeException {
        final int code;
        Failure(int code) { super("Windows error 0x" + Integer.toHexString(code)); this.code = code; }
    }
    interface Done { void run(int code, MemorySegment value) throws Throwable; }
    interface Event { void run(MemorySegment args) throws Throwable; }

    /** Handlers run inside Windows calls, where an exception would end the process. It goes here instead. */
    private final Consumer<Throwable> failed;
    private final MemorySegment query, count;

    Com(Consumer<Throwable> failed) {
        this.failed = failed;
        query = stub(this, "query", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS));
        count = stub(this, "count", FunctionDescriptor.of(JAVA_INT, ADDRESS));
    }

    static MethodHandle function(SymbolLookup library, String name, MemoryLayout result, MemoryLayout... args) {
        return LINKER.downcallHandle(library.findOrThrow(name), result == null ? FunctionDescriptor.ofVoid(args) : FunctionDescriptor.of(result, args));
    }
    static MemorySegment text(Arena arena, String value) { return arena.allocateFrom(value, StandardCharsets.UTF_16LE); }
    static void check(int code) { if (code < 0) throw new Failure(code); }

    static void call(MemorySegment object, int method) throws Throwable {
        check((int) CALL.invokeExact(find(object, method), object));
    }
    static void set(MemorySegment object, int method, int value) throws Throwable {
        check((int) CALL_INT.invokeExact(find(object, method), object, value));
    }
    static void set(MemorySegment object, int method, String value) throws Throwable {
        try (var arena = Arena.ofConfined()) { check((int) CALL_POINTER.invokeExact(find(object, method), object, text(arena, value))); }
    }
    static void set(MemorySegment object, int method, int width, int height) throws Throwable {
        try (var arena = Arena.ofConfined()) {
            var area = arena.allocate(RECT);
            area.setAtIndex(JAVA_INT, 2, width);
            area.setAtIndex(JAVA_INT, 3, height);
            check((int) CALL_RECT.invokeExact(find(object, method), object, area));
        }
    }
    static void call(MemorySegment object, int method, String value, MemorySegment handler) throws Throwable {
        try (var arena = Arena.ofConfined()) { call(object, method, text(arena, value), handler); }
    }
    static void call(MemorySegment object, int method, MemorySegment first, MemorySegment second) throws Throwable {
        check((int) CALL_POINTERS.invokeExact(find(object, method), object, first, second));
    }
    static int number(MemorySegment object, int method) throws Throwable {
        try (var arena = Arena.ofConfined()) {
            var result = arena.allocate(JAVA_LONG);
            check((int) CALL_POINTER.invokeExact(find(object, method), object, result));
            return result.get(JAVA_INT, 0);
        }
    }
    static MemorySegment object(MemorySegment object, int method) throws Throwable {
        try (var arena = Arena.ofConfined()) {
            var result = arena.allocate(ADDRESS);
            check((int) CALL_POINTER.invokeExact(find(object, method), object, result));
            return result.get(ADDRESS, 0);
        }
    }
    static String string(MemorySegment object, int method) throws Throwable {
        var text = object(object, method);
        if (text.address() == 0) return "";
        try { return text.reinterpret(Long.MAX_VALUE).getString(0, StandardCharsets.UTF_16LE); }
        finally { FREE.invokeExact(text); }
    }
    /** The same object with the functions of a newer version. Release it afterwards. */
    static MemorySegment as(MemorySegment object, String type) throws Throwable {
        try (var arena = Arena.ofConfined()) {
            var result = arena.allocate(ADDRESS);
            call(object, 0, guid(arena, type), result);
            return result.get(ADDRESS, 0);
        }
    }
    static void keep(MemorySegment object) throws Throwable { int left = (int) CALL.invokeExact(find(object, ADD_REF), object); }
    static void release(MemorySegment object) throws Throwable { int left = (int) CALL.invokeExact(find(object, RELEASE), object); }

    void listen(MemorySegment object, int method, Event event) throws Throwable {
        try (var arena = Arena.ofConfined()) {
            var target = new Listener(event, failed);
            call(object, method, handler(stub(target, "run", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS))), arena.allocate(JAVA_LONG));
        }
    }
    MemorySegment then(Done done) {
        return handler(stub(new Completion(done, failed), "run", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, ADDRESS)));
    }
    private record Listener(Event event, Consumer<Throwable> failed) {
        int run(MemorySegment self, MemorySegment sender, MemorySegment args) {
            try { event.run(args); } catch (Throwable e) { failed.accept(e); }
            return 0;
        }
    }
    private record Completion(Done done, Consumer<Throwable> failed) {
        int run(MemorySegment self, int code, MemorySegment value) {
            try { done.run(code, value); } catch (Throwable e) { failed.accept(e); }
            return 0;
        }
    }

    /** Handlers live as long as the process, so they are not counted. */
    private MemorySegment handler(MemorySegment run) {
        var table = Arena.global().allocate(ADDRESS, 4);
        table.setAtIndex(ADDRESS, 0, query);
        table.setAtIndex(ADDRESS, ADD_REF, count);
        table.setAtIndex(ADDRESS, RELEASE, count);
        table.setAtIndex(ADDRESS, 3, run);
        var object = Arena.global().allocate(ADDRESS);
        object.set(ADDRESS, 0, table);
        return object;
    }
    private int query(MemorySegment self, MemorySegment type, MemorySegment result) {
        var id = type.reinterpret(16);
        boolean basic = id.get(JAVA_LONG_UNALIGNED, 0) == 0 && id.get(JAVA_LONG_UNALIGNED, 8) == 0x46000000000000C0L;
        result.reinterpret(ADDRESS.byteSize()).set(ADDRESS, 0, basic ? self : MemorySegment.NULL);
        return basic ? 0 : NO_INTERFACE;
    }
    private int count(MemorySegment self) { return 1; }

    private static MemorySegment find(MemorySegment object, int method) {
        if (object.address() == 0) throw new IllegalStateException("Missing browser object");
        return object.reinterpret(ADDRESS.byteSize()).get(ADDRESS, 0).reinterpret(ADDRESS.byteSize() * (method + 1)).getAtIndex(ADDRESS, method);
    }
    private static MethodHandle method(MemoryLayout... args) {
        return LINKER.downcallHandle(FunctionDescriptor.of(JAVA_INT, args).insertArgumentLayouts(0, ADDRESS));
    }
    private static MemorySegment stub(Object target, String name, FunctionDescriptor type) {
        try { return LINKER.upcallStub(MethodHandles.lookup().bind(target, name, type.toMethodType()), type, Arena.global()); }
        catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
    static MemorySegment guid(Arena arena, String text) {
        String hex = text.replace("-", "");
        var id = arena.allocate(16, 8);
        int[] order = {3, 2, 1, 0, 5, 4, 7, 6, 8, 9, 10, 11, 12, 13, 14, 15};
        for (int i = 0; i < 16; i++) id.set(ValueLayout.JAVA_BYTE, i, (byte) Integer.parseInt(hex.substring(order[i] * 2, order[i] * 2 + 2), 16));
        return id;
    }
}
