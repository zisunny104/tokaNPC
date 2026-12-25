package dev.toka.npc.look;

import cn.nukkit.item.Item;
import dev.toka.npc.util.Note;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

/** Turns the appearance of a pack into one that can be shown, with a note for each thing that was replaced or ignored. */
public final class LookResolver {
    private LookResolver() {}

    /** @param items finds an item by its identifier, null when there is none */
    public static Look resolve(Appearance wanted, Path folder, Function<String, Item> items, Consumer<Note> warn) {
        Species species = wanted.entity().equals("player") ? null : Species.get(wanted.entity());
        if (species != null) return creature(species, wanted, warn);
        // An unknown creature becomes the built-in player: one line says so, its other options are not looked at.
        if (!wanted.entity().equals("player")) {
            warn.accept(new Note("warn.entity", wanted.entity()));
            return new Look(null, SkinLoader.load(folder, "", false, warn), null, Map.of(), false, 0, 0, false, wanted.scale());
        }
        ignored("baby", wanted.baby(), warn);
        ignored("variant", wanted.variant() != 0, warn);
        ignored("color", wanted.color() != 0, warn);
        ignored("pose", wanted.sitting(), warn);
        var armor = new HashMap<Integer, Item>();
        wanted.armor().forEach((slot, id) -> {
            Item item = item("armor." + slot, id, items, warn);
            if (item != null) armor.put(Appearance.ARMOR.indexOf(slot), item);
        });
        return new Look(null, SkinLoader.load(folder, wanted.skin(), wanted.slim(), warn), item("hand", wanted.hand(), items, warn),
                Map.copyOf(armor), false, 0, 0, false, wanted.scale());
    }

    private static Look creature(Species species, Appearance wanted, Consumer<Note> warn) {
        ignored("skin", !wanted.skin().isEmpty(), warn);
        ignored("arms", wanted.slim(), warn);
        ignored("hand", !wanted.hand().isEmpty(), warn);
        ignored("armor", !wanted.armor().isEmpty(), warn);
        return new Look(species, null, null, Map.of(),
                keep("baby", wanted.baby(), species.baby(), false, warn),
                keep("variant", wanted.variant(), wanted.variant() < species.variants(), 0, warn),
                keep("color", wanted.color(), species.color() && wanted.color() < 16, 0, warn),
                sits(species, wanted, warn), wanted.scale());
    }

    private static boolean sits(Species species, Appearance wanted, Consumer<Note> warn) {
        if (wanted.sitting() && !species.sits()) warn.accept(new Note("warn.option", "pose", "sit"));
        return wanted.sitting() && species.sits();
    }

    private static Item item(String option, String id, Function<String, Item> items, Consumer<Note> warn) {
        if (id.isEmpty()) return null;
        Item item = items.apply(id);
        if (item == null) warn.accept(new Note("warn.option", option, id));
        return item;
    }

    private static void ignored(String option, boolean given, Consumer<Note> warn) {
        if (given) warn.accept(new Note("warn.notUsed", option));
    }

    private static <T> T keep(String option, T value, boolean possible, T fallback, Consumer<Note> warn) {
        if (possible || value.equals(fallback)) return value;
        warn.accept(new Note("warn.option", option, value));
        return fallback;
    }
}
