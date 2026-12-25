package dev.toka.npc.entity;

import cn.nukkit.entity.custom.EntityDefinition;
import cn.nukkit.entity.custom.EntityManager;

import java.util.HashMap;
import java.util.Map;

/** The custom entities of role packs. The server takes them only while plugins are being loaded. */
public final class Models {
    private static final Map<String, EntityDefinition> REGISTERED = new HashMap<>();

    private Models() {}

    /** @return false when it is too late, or the identifier belongs to somebody else */
    public static boolean register(String identifier) {
        if (REGISTERED.containsKey(identifier)) return true;
        if (taken(identifier)) return false;
        EntityDefinition known = EntityManager.get().getDefinition(identifier);
        try {
            if (known == null) {
                known = EntityDefinition.builder().identifier(identifier).implementation(ModelNpc.class).build();
                EntityManager.get().registerDefinition(known);
            }
        } catch (IllegalStateException | IllegalArgumentException refused) {
            return false;
        }
        REGISTERED.put(identifier, known);
        return true;
    }

    /** Whether another plugin has registered this identifier. By name: after /reload this class is another one, and its models stay. */
    public static boolean taken(String identifier) {
        EntityDefinition known = EntityManager.get().getDefinition(identifier);
        return known != null && !known.getImplementation().getName().equals(ModelNpc.class.getName());
    }

    /** The registered model, or null; the role then shows its pack's ordinary appearance. */
    public static EntityDefinition definition(String identifier) { return REGISTERED.get(identifier); }
}
