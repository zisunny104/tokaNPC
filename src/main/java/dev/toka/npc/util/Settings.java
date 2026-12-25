package dev.toka.npc.util;

import cn.nukkit.utils.Config;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.function.Consumer;

/** The values of config.yml, brought into range. */
public record Settings(ZoneId zone, int maxNpcs, double lookRadius, double menuDistance, String nameColour) {
    private static final String ZONE = "Asia/Taipei";

    public static Settings read(Config config, Consumer<Note> warn) {
        String name = config.getString("timezone", ZONE);
        ZoneId zone;
        try {
            zone = ZoneId.of(name);
        } catch (DateTimeException unknown) {
            zone = ZoneId.of(ZONE);
            warn.accept(new Note("log.timezone", name));
        }
        return new Settings(zone, Math.max(0, config.getInt("max-npcs", 100)), Math.clamp(config.getDouble("look-radius", 5), 0, 32),
                Math.clamp(config.getDouble("menu-distance", 8), 2, 64), config.getString("name-colour", NameStyle.DEFAULT.colour()));
    }
}
