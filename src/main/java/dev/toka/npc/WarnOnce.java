package dev.toka.npc;

import java.util.HashSet;
import java.util.Set;

/** Lets repeating work log one problem once; cleared on reload so a still-broken thing is said again. */
final class WarnOnce {
    private final Set<String> seen = new HashSet<>();

    boolean first(String key) { return seen.add(key); }

    void clear() { seen.clear(); }
}
