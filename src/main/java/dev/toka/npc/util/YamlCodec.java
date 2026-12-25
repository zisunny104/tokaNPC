package dev.toka.npc.util;

import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.MarkedYAMLException;
import org.yaml.snakeyaml.error.YAMLException;
import org.yaml.snakeyaml.representer.Representer;

import java.util.Map;

/** Plain YAML documents: a mapping at the top, no duplicate keys, no Java types, and of a limited size once aliases are followed. */
public final class YamlCodec {
    private static final int MAX_DEPTH = 32, MAX_VALUES = 100_000;

    private YamlCodec() {}

    public static Map<?, ?> read(String text) {
        var options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        Object document;
        try {
            // The options are given twice: older SnakeYAML versions ignore those of the constructor.
            var dumper = new DumperOptions();
            document = new Yaml(new SafeConstructor(options), new Representer(dumper), dumper, options).load(text);
        } catch (MarkedYAMLException broken) {
            var mark = broken.getProblemMark();
            if (mark == null) throw new Note.Refused("err.yaml", broken.getProblem());
            throw new Note.Refused("err.yamlAt", mark.getLine() + 1, mark.getColumn() + 1, broken.getProblem());
        } catch (YAMLException broken) {
            throw new Note.Refused("err.yaml", String.valueOf(broken.getMessage()).lines().findFirst().orElse(""));
        }
        if (!(document instanceof Map<?, ?> map)) throw new Note.Refused("err.yaml", "-");
        count(map, 0, 0);
        return map;
    }

    /** An alias can point at its own parent or repeat a large part many times; whoever walks or prints that never ends. */
    private static int count(Object value, int depth, int before) {
        int seen = before + 1;
        if (depth > MAX_DEPTH || seen > MAX_VALUES) throw new Note.Refused("err.yaml", "aliases");
        if (value instanceof Map<?, ?> map) for (var entry : map.entrySet()) seen = count(entry.getValue(), depth + 1, count(entry.getKey(), depth + 1, seen));
        else if (value instanceof Iterable<?> list) for (Object item : list) seen = count(item, depth + 1, seen);
        return seen;
    }

    public static String write(Map<String, Object> document) {
        var options = new DumperOptions();
        options.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        options.setAllowUnicode(true);
        return new Yaml(options).dump(document);
    }
}
