package dev.toka.npc.look;

import cn.nukkit.entity.data.Skin;
import cn.nukkit.item.Item;

import java.util.Map;

/**
 * What is really shown, after everything unusable was replaced.
 *
 * @param species null for a player; then the skin is set
 * @param armor   by armor slot, 0 head to 3 feet
 */
public record Look(Species species, Skin skin, Item hand, Map<Integer, Item> armor, boolean baby, int variant, int color, boolean sitting, float scale) {
    /** Clients do not make a creature smaller for the baby flag alone. */
    public float shownScale() { return baby ? scale / 2 : scale; }
}
