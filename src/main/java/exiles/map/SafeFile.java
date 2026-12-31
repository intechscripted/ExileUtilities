package exiles.map;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Replaces a file in one step, so that a crash never leaves half of it. */
final class SafeFile {
    @FunctionalInterface interface Writer { void write(OutputStream out) throws IOException; }

    private SafeFile() {}

    static void write(Path file, Writer writer) throws IOException {
        Files.createDirectories(file.getParent());
        var next = Files.createTempFile(file.getParent(), "map-", ".tmp");
        try {
            try (var out = new BufferedOutputStream(Files.newOutputStream(next))) { writer.write(out); }
            try { Files.move(next, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException e) { Files.move(next, file, StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(next); }
    }
}
