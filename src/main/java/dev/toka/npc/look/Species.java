package dev.toka.npc.look;

import cn.nukkit.network.protocol.AddEntityPacket;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The creatures a role may look like. A new one is one row here and one look in the game.
 *
 * @param variants how many variant numbers there are, 0 when the creature has none
 * @param color    whether DATA_COLOR changes it
 * @param sits     whether it has a sitting pose
 * @param tamed    whether the pose also needs the tamed flag
 * @param walks    whether it looks right when it walks a path
 */
public record Species(String name, int networkId, float width, float height, int variants, boolean color, boolean baby,
                      boolean sits, boolean tamed, boolean walks) {
    private static final Map<String, Species> ALL = new HashMap<>();

    static {
        Map<String, Integer> ids = new HashMap<>();
        AddEntityPacket.LEGACY_IDS.forEach((id, name) -> ids.put(name, id));
        // Sizes are those of the entity classes of the core, grown up (its goat has width and height swapped).
        add(ids, "cat", 0.6f, 0.7f, 11, true, "baby sit tamed");
        add(ids, "fox", 0.7f, 0.6f, 2, false, "baby sit");
        add(ids, "wolf", 0.6f, 0.8f, 0, true, "baby sit tamed");
        add(ids, "ocelot", 0.6f, 0.7f, 0, false, "baby");
        add(ids, "rabbit", 0.4f, 0.5f, 6, false, "baby");
        add(ids, "chicken", 0.4f, 0.7f, 0, false, "baby");
        add(ids, "cow", 0.9f, 1.4f, 0, false, "baby");
        add(ids, "mooshroom", 0.9f, 1.4f, 2, false, "baby");
        add(ids, "pig", 0.9f, 0.9f, 0, false, "baby");
        add(ids, "sheep", 0.9f, 1.3f, 0, true, "baby");
        add(ids, "goat", 0.9f, 1.3f, 0, false, "baby");
        add(ids, "panda", 1.125f, 1.25f, 0, false, "baby sit");
        add(ids, "polar_bear", 1.3f, 1.4f, 0, false, "baby");
        add(ids, "horse", 1.3965f, 1.6f, 7, false, "baby");
        add(ids, "donkey", 1.3965f, 1.6f, 0, false, "baby");
        add(ids, "mule", 1.3965f, 1.6f, 0, false, "baby");
        add(ids, "llama", 0.9f, 1.87f, 4, false, "baby");
        add(ids, "camel", 1.77f, 2.375f, 0, false, "baby");
        add(ids, "armadillo", 0.7f, 0.65f, 0, false, "baby");
        add(ids, "sniffer", 1.9f, 1.75f, 0, false, "baby");
        add(ids, "turtle", 1.2f, 0.4f, 0, false, "baby");
        add(ids, "frog", 0.5f, 0.55f, 3, false, "");
        add(ids, "villager", 0.6f, 1.95f, 15, false, "baby");
        add(ids, "wandering_trader", 0.6f, 1.9f, 0, false, "");
        add(ids, "iron_golem", 1.4f, 2.9f, 0, false, "");
        add(ids, "snow_golem", 0.7f, 1.9f, 0, false, "");
        add(ids, "copper_golem", 0.875f, 1f, 0, false, "");
        add(ids, "parrot", 0.5f, 0.9f, 5, false, "sit tamed still");
        add(ids, "allay", 0.6f, 0.6f, 0, false, "still");
        add(ids, "bee", 0.55f, 0.5f, 0, false, "baby still");
        add(ids, "axolotl", 0.75f, 0.42f, 5, false, "baby still");
    }

    private static void add(Map<String, Integer> ids, String name, float width, float height, int variants, boolean color, String traits) {
        Integer id = ids.get(name.equals("villager") ? "minecraft:villager_v2" : "minecraft:" + name);
        if (id == null) return; // a core without this creature: the role falls back to a player
        var has = List.of(traits.split(" "));
        ALL.put(name, new Species(name, id, width, height, variants, color, has.contains("baby"), has.contains("sit"),
                has.contains("tamed"), !has.contains("still")));
    }

    public static Species get(String name) { return ALL.get(name); }

    static List<String> names() { return ALL.keySet().stream().sorted().toList(); }
}
