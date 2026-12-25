package dev.toka.npc.look;

import java.util.List;
import java.util.Map;

/** The appearance as written in a pack; {@link LookResolver} decides what can be shown. */
public record Appearance(String entity, String skin, boolean slim, String hand, Map<String, String> armor,
                         boolean baby, int variant, int color, boolean sitting, float scale) {
    /** The armor slots in the order of the core. */
    public static final List<String> ARMOR = List.of("head", "chest", "legs", "feet");
}
