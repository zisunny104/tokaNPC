package dev.toka.npc;

import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import cn.nukkit.event.Cancellable;
import cn.nukkit.event.HandlerList;
import cn.nukkit.event.player.PlayerEvent;

/** A player clicked a role; cancelled, the role does not react. Part of the public API. */
public final class NpcClickEvent extends PlayerEvent implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();
    private final String id, pack;
    private final Entity entity;

    NpcClickEvent(Player player, String id, String pack, Entity entity) {
        this.player = player;
        this.id = id;
        this.pack = pack;
        this.entity = entity;
    }

    public static HandlerList getHandlers() { return HANDLERS; }

    /** The ID of the role in the world, such as baker-1; for a placed role that of its placement. */
    public String getId() { return id; }

    /** The ID of the role pack, such as baker. */
    public String getPack() { return pack; }

    public Entity getEntity() { return entity; }
}
