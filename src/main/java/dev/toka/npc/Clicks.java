package dev.toka.npc;

import cn.nukkit.Player;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.EventPriority;
import cn.nukkit.event.Listener;
import cn.nukkit.event.entity.EntityDamageEvent;
import cn.nukkit.event.entity.EntityVehicleEnterEvent;
import cn.nukkit.event.player.PlayerFormRespondedEvent;
import cn.nukkit.event.player.PlayerInteractEntityEvent;
import cn.nukkit.event.player.PlayerQuitEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Clicks on roles, and the events that would hurt or carry one away. */
final class Clicks implements Listener {
    static final long GAP = 500;
    private final Main plugin;
    private final Map<UUID, Long> last = new HashMap<>();

    Clicks(Main plugin) { this.plugin = plugin; }

    /** Whether enough time went by since the last click that counted. */
    boolean counts(UUID player, long now) {
        Long before = last.get(player);
        if (before != null && now - before < GAP && now >= before) return false;
        last.put(player, now);
        return true;
    }

    /**
     * LOW: isolation and moving terrain cancel at LOWEST and win; land protection comes at NORMAL, so everyone can use a
     * role that stands in somebody's claim.
     */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onClick(PlayerInteractEntityEvent event) {
        if (!(event.getEntity() instanceof NpcBody body)) return;
        event.setCancelled();
        Player player = event.getPlayer();
        if (player.isSpectator() || !player.hasPermission(Main.USE) || !counts(player.getUniqueId(), System.currentTimeMillis())) return;
        var click = new NpcClickEvent(player, body.role().placement(), body.role().pack().id(), body.entity());
        plugin.getServer().getPluginManager().callEvent(click);
        if (!click.isCancelled()) plugin.menus().open(player, body);
    }

    /** /kill @e asks with this event and then closes the entity itself. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof NpcBody) event.setCancelled();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onRide(EntityVehicleEnterEvent event) {
        if (event.getEntity() instanceof NpcBody) event.setCancelled();
    }

    @EventHandler public void onForm(PlayerFormRespondedEvent event) { plugin.menus().handle(event); }

    @EventHandler public void onQuit(PlayerQuitEvent event) {
        last.remove(event.getPlayer().getUniqueId());
        plugin.menus().forget(event.getPlayer().getUniqueId());
    }
}
