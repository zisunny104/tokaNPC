package dev.toka.npc.util;

import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;
import org.yaml.snakeyaml.representer.Representer;

import java.util.Map;

/** Plain YAML documents: a mapping at the top, no duplicate keys, no Java types. */
public final class YamlCodec {
    private YamlCodec() {}

    public static Map<?, ?> read(String text) {
        var options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        Object document;
        try {
            // The options are given twice: older SnakeYAML versions ignore those of the constructor.
            var dumper = new DumperOptions();
            document = new Yaml(new SafeConstructor(options), new Representer(dumper), dumper, options).load(text);
        } catch (YAMLException broken) {
            throw new Note.Refused("err.yaml", String.valueOf(broken.getMessage()).lines().findFirst().orElse(""));
        }
        if (!(document instanceof Map<?, ?> map)) throw new Note.Refused("err.yaml", "-");
        return map;
    }

    public static String write(Map<String, Object> document) {
        var options = new DumperOptions();
        options.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        options.setAllowUnicode(true);
        return new Yaml(options).dump(document);
    }
}
