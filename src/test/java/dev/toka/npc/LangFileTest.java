package dev.toka.npc;

import dev.toka.i18n.Messages;
import dev.toka.npc.util.YamlCodec;
import org.junit.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;

import static org.junit.Assert.*;

public class LangFileTest {
    private static final Pattern KEY = Pattern.compile("\"((?:cmd|help|menu|msg|edit|list|state|info|pack|actions|check|hidden|warn|err|log|reply|time)\\.[A-Za-z.]+)\"");

    private static Map<String, String> texts(String language) throws IOException {
        var out = new TreeMap<String, String>();
        flatten("", YamlCodec.read(Files.readString(Path.of("src/main/resources/lang", language + ".yml"))), out);
        return out;
    }

    private static void flatten(String prefix, Map<?, ?> map, Map<String, String> out) {
        map.forEach((key, value) -> {
            assertTrue("not a text key: " + key, key instanceof String);
            if (value instanceof Map<?, ?> child) flatten(prefix + key + ".", child, out);
            else out.put(prefix + key, String.valueOf(value));
        });
    }

    private static TreeSet<String> arguments(String text) {
        var out = new TreeSet<String>();
        var matcher = Pattern.compile("\\$?\\{\\w+}").matcher(text);
        while (matcher.find()) out.add(matcher.group());
        return out;
    }

    @Test public void bothLanguagesHaveTheSameKeysAndArguments() throws IOException {
        var chinese = texts("zh-TW");
        var english = texts("en-US");
        assertEquals(chinese.keySet(), english.keySet());
        chinese.forEach((key, text) -> assertEquals(key, arguments(text), arguments(english.get(key))));
        assertEquals(chinese.get("help.lines").split("\\|§e").length, english.get("help.lines").split("\\|§e").length);
        assertFalse(chinese.toString().contains("外掛") || chinese.toString().contains("旅客"));
    }

    @Test public void everyKeyOfTheSourceExistsAndEveryTextIsUsed() throws IOException {
        var keys = texts("zh-TW").keySet();
        var used = new TreeSet<String>();
        try (var files = Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                var matcher = KEY.matcher(Files.readString(file));
                while (matcher.find()) used.add(matcher.group(1));
            }
        }
        assertEquals(new TreeSet<>(keys), used);
    }

    @Test public void textsAreFilled() {
        List<String> warnings = new ArrayList<>();
        var messages = new Messages(getClass().getClassLoader(), Path.of("target/none"), "zh-TW", warnings::add);
        assertTrue(messages.text("msg.placed", "a", "b", "c").contains("a"));
        for (String line : messages.lines("help.lines")) assertTrue(line, line.startsWith("all|") || line.startsWith("admin|"));
        assertTrue(warnings.toString(), warnings.isEmpty());
    }
}
