package dev.toka.npc;

import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

import static org.junit.Assert.*;

/** A package uses only those before it in this list, so there are no cycles; Main puts them together. */
public class PackageOrderTest {
    private static final List<String> ORDER = List.of("util", "look", "pack", "action", "entity", "place", "menu", "command");
    private static final Path ROOT = Path.of("src/main/java/dev/toka/npc");

    @Test public void packagesDependInOneDirection() throws Exception {
        try (var folders = Files.list(ROOT)) {
            for (Path folder : folders.filter(Files::isDirectory).toList()) {
                int own = ORDER.indexOf(folder.getFileName().toString());
                assertTrue("not in the list: " + folder, own >= 0);
                try (var files = Files.walk(folder)) {
                    for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                        var used = Pattern.compile("dev\\.toka\\.npc\\.(\\w+)").matcher(Files.readString(file));
                        while (used.find()) assertTrue(file + " uses " + used.group(1), ORDER.contains(used.group(1)) && ORDER.indexOf(used.group(1)) <= own);
                    }
                }
            }
        }
    }
}
