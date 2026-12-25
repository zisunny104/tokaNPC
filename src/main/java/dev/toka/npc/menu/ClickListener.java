package dev.toka.npc.menu;

import cn.nukkit.Player;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.EventPriority;
import cn.nukkit.event.Listener;
import cn.nukkit.event.entity.EntityDamageEvent;
import cn.nukkit.event.entity.EntityVehicleEnterEvent;
import cn.nukkit.event.player.PlayerFormRespondedEvent;
import cn.nukkit.event.player.PlayerInteractEntityEvent;
import cn.nukkit.event.player.PlayerQuitEvent;
import dev.toka.npc.entity.NpcEntity;
import dev.toka.npc.util.Permissions;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiPredicate;

/** Clicks on roles, and the events that would hurt or carry one away. */
public final class ClickListener implements Listener {
    static final long GAP = 500;
    private final MenuController menus;
    private final BiPredicate<Player, NpcEntity> announce, react;
    private final Map<UUID, Long> last = new HashMap<>();

    /**
     * @param announce tells other plugins about a click and returns whether the role may answer it
     * @param react    plays the reaction to a click and returns whether the role said something
     */
    public ClickListener(MenuController menus, BiPredicate<Player, NpcEntity> announce, BiPredicate<Player, NpcEntity> react) {
        this.react = react;
        this.menus = menus;
        this.announce = announce;
    }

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
        if (!(event.getEntity() instanceof NpcEntity npc)) return;
        event.setCancelled();
        Player player = event.getPlayer();
        if (player.isSpectator() || !player.hasPermission(Permissions.USE) || !counts(player.getUniqueId(), System.currentTimeMillis())) return;
        if (announce.test(player, npc)) menus.click(player, npc, react.test(player, npc));
    }

    /** /kill @e asks with this event and then closes the entity itself. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof NpcEntity) event.setCancelled();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onRide(EntityVehicleEnterEvent event) {
        // A role of another plugin may be seated by it, such as a driver.
        if (event.getEntity() instanceof NpcEntity npc && !npc.role().id().contains(":")) event.setCancelled();
    }

    @EventHandler public void onForm(PlayerFormRespondedEvent event) { menus.handle(event); }

    @EventHandler public void onQuit(PlayerQuitEvent event) {
        last.remove(event.getPlayer().getUniqueId());
        menus.forget(event.getPlayer().getUniqueId());
    }
}
