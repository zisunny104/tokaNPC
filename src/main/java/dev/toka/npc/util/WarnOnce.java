package dev.toka.npc.util;

import java.util.HashSet;
import java.util.Set;

/** Lets repeating work log one problem once; cleared on reload so a still-broken thing is said again. */
public final class WarnOnce {
    private final Set<String> seen = new HashSet<>();

    public boolean first(String key) { return seen.add(key); }

    public void clear() { seen.clear(); }
}
