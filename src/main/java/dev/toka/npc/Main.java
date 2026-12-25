package dev.toka.npc;

import cn.nukkit.Player;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.level.LevelLoadEvent;
import cn.nukkit.event.level.LevelUnloadEvent;
import cn.nukkit.event.plugin.PluginDisableEvent;
import cn.nukkit.item.Item;
import cn.nukkit.plugin.Plugin;
import cn.nukkit.plugin.PluginBase;
import dev.toka.i18n.Messages;
import dev.toka.npc.action.ActionRegistry;
import dev.toka.npc.command.NpcCommand;
import dev.toka.npc.entity.NpcEntity;
import dev.toka.npc.menu.ActionRunner;
import dev.toka.npc.menu.ClickListener;
import dev.toka.npc.menu.MenuController;
import dev.toka.npc.pack.PackInstaller;
import dev.toka.npc.pack.PackRegistry;
import dev.toka.npc.place.Gaze;
import dev.toka.npc.place.PlacementStore;
import dev.toka.npc.place.Reactor;
import dev.toka.npc.place.Spawner;
import dev.toka.npc.util.NameStyle;
import dev.toka.npc.util.Note;
import dev.toka.npc.util.Permissions;
import dev.toka.npc.util.Settings;
import dev.toka.npc.util.Texts;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionStage;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Function;

/** Starts the plugin and carries the public API: other plugins call the static methods here, by reflection if they like. */
public final class Main extends PluginBase implements Listener {
    /** The version of the API; it goes up only when something existing changes. */
    public static final int API_VERSION = 1;

    private static volatile Main instance;
    private Texts texts;
    private Settings settings;
    private ActionRegistry registry;
    private PackRegistry packs;
    private PlacementStore placements;
    private Spawner spawner;
    private MenuController menus;
    private NpcCommand command;
    private Reactor reactor;

    @Override public void onEnable() {
        saveDefaultConfig();
        texts = new Texts(new Messages(getClass().getClassLoader(), getDataFolder().toPath(), getConfig().getString("language", "zh-TW"), getLogger()::warning));
        settings = Settings.read(getConfig(), this::warn);
        Path folder = getDataFolder().toPath();
        registry = new ActionRegistry(this::warn, this::onServerThread);
        packs = new PackRegistry(folder.resolve("npcs"), Main::item);
        placements = new PlacementStore(folder.resolve("npcs.yml"));
        spawner = new Spawner(this, packs, placements, texts, this::warn, this::nameStyle);
        reactor = new Reactor(spawner, registry, () -> settings, texts, Clock.systemUTC());
        var runner = new ActionRunner(registry, () -> settings, texts, Clock.systemUTC(), reactor::react);
        menus = new MenuController(registry, runner, spawner, () -> settings, texts);
        instance = this;
        readPacks();
        readPlacements();
        var plugins = getServer().getPluginManager();
        for (Listener listener : List.of(this, spawner, reactor, new ClickListener(menus, this::announce))) plugins.registerEvents(listener, this);
        command = new NpcCommand(getServer(), texts, () -> settings, packs, placements, spawner, registry, new NpcCommand.Reloader() {
            @Override public void packs() { readPacks(); }

            @Override public boolean all() { return reloadAll(); }
        });
        plugins.registerEvents(command.editor(), this);
        var commands = getServer().getCommandMap();
        commands.register("tokaNPC", command);
        if (commands.getCommand("npc") != command) warn(new Note("log.commandTaken"));
        command.refresh();
        var scheduler = getServer().getScheduler();
        scheduler.scheduleTask(this, spawner::check);
        scheduler.scheduleDelayedRepeatingTask(this, () -> {
            spawner.check();
            menus.purge();
        }, 100, 100);
        scheduler.scheduleDelayedRepeatingTask(this, new Gaze(spawner, placements, () -> settings, reactor::busy)::turn, 5, 5);
        scheduler.scheduleDelayedRepeatingTask(this, reactor::step, 10, 1);
        scheduler.scheduleDelayedRepeatingTask(this, reactor::look, 10, 5);
    }

    /** The classes are replaced on a reload, after which an old entity is no longer known as a role: all must go now. */
    @Override public void onDisable() {
        if (spawner != null) spawner.closeAll();
        if (menus != null) menus.clear();
        if (command != null) {
            var commands = getServer().getCommandMap();
            commands.getCommands().entrySet().removeIf(entry -> entry.getValue() == command);
            command.unregister(commands);
        }
        if (instance == this) instance = null;
    }

    private static Item item(String id) {
        try {
            Item item = Item.fromString(id);
            return item.isNull() ? null : item;
        } catch (RuntimeException unknown) {
            return null;
        }
    }

    /** Installs new ZIP files and reads all packs. */
    private void readPacks() {
        try {
            PackInstaller.installAll(getDataFolder().toPath().resolve("npcs"), this::warnPack);
            packs.load(settings.zone(), this::warnPack);
        } catch (IOException failure) {
            warn(new Note("log.packsUnreadable", failure.getMessage()));
        }
    }

    private void warnPack(String pack, Note note) { warn(new Note("log.pack", pack, note)); }

    /** @return whether npcs.yml was read; if not, the placements in memory stay */
    private boolean readPlacements() {
        try {
            placements.load(settings.zone(), (id, note) -> warn(new Note("log.placement", id, note)));
            return true;
        } catch (Note.Refused broken) {
            warn(new Note("log.placementsUnreadable", broken.note()));
            return false;
        }
    }

    /** /npc reload: the config, the texts, the packs and the placements. */
    private boolean reloadAll() {
        reloadConfig();
        texts.language(getConfig().getString("language", "zh-TW"));
        settings = Settings.read(getConfig(), this::warn);
        registry.clearWarnings();
        readPacks();
        boolean read = readPlacements();
        spawner.refreshAll();
        command.refresh();
        return read;
    }

    /** The same settings a player's name tag is made from, so the two cannot drift apart. */
    private NameStyle nameStyle() {
        var usual = NameStyle.DEFAULT;
        var display = getServer().getPluginManager().getPlugin("tokaDisplay");
        var profiles = getServer().getPluginManager().getPlugin("tokaProfiles");
        return new NameStyle(
                display == null ? usual.format() : display.getConfig().getString("nametag.format", usual.format()),
                profiles == null ? usual.suffix() : profiles.getConfig().getString("nametag.title-suffix", usual.suffix()),
                settings.nameColour());
    }

    private void warn(Note note) { getLogger().warning(texts.text(note)); }

    /** Results of actions may come from any thread, and after this plugin stopped. */
    private void onServerThread(Runnable task) {
        if (!isEnabled()) return;
        if (getServer().isPrimaryThread()) task.run();
        else getServer().getScheduler().scheduleTask(this, () -> { if (isEnabled()) task.run(); });
    }

    private boolean announce(Player player, NpcEntity npc) {
        // A sneaking administrator edits the role instead of talking to it.
        if (player.isSneaking() && player.hasPermission(Permissions.ADMIN)) {
            command.editor().edit(player, npc.role().id());
            return false;
        }
        var click = new NpcClickEvent(player, npc.role().id(), npc.role().pack().id(), npc.entity());
        getServer().getPluginManager().callEvent(click);
        if (click.isCancelled()) return false;
        reactor.react(player, npc, "click");
        return true;
    }

    @EventHandler public void onPluginDisable(PluginDisableEvent event) { registry.drop(event.getPlugin()); }

    @EventHandler public void onLevelLoad(LevelLoadEvent event) { refreshLater(); }

    @EventHandler public void onLevelUnload(LevelUnloadEvent event) { refreshLater(); }

    /** The world names in the completion change after the event. */
    private void refreshLater() { getServer().getScheduler().scheduleDelayedTask(this, () -> command.refresh(), 1); }

    // API: other plugins, see README

    private static ActionRegistry service() {
        Main main = instance;
        if (main == null || !main.isEnabled()) throw new IllegalStateException("tokaNPC unavailable");
        if (!main.getServer().isPrimaryThread()) throw new IllegalStateException("NPC API requires the server thread");
        return main.registry;
    }

    /**
     * Registers an action. The same plugin may do it again to update it; an ID of another plugin throws IllegalStateException.
     *
     * @param id        such as "rewards.claim": [a-z][a-z0-9]{1,15}\.[a-z][a-z0-9_]{1,31}
     * @param required  names of the arguments a button must give
     * @param optional  names of the arguments it may give
     * @param available whether the button is shown now; must be quick and touch no files; may be null
     * @param run       runs on the server thread when a player presses the button. The stage it returns ends when the matter is
     *                  settled, on any thread, with a map: "result" is a code such as done, used, full, closed or failed, and the
     *                  other entries fill the placeholders of what the role says for it. "next" may be an ISO instant. The action
     *                  itself says nothing. Null means there is nothing to say, such as when the player closed a window. An
     *                  action that knows at once returns CompletableFuture.completedFuture(Map.of("result", "done")).
     */
    public static void registerAction(Plugin owner, String id, String name, String description, String[] required, String[] optional,
                                      BiPredicate<Player, Map<String, String>> available,
                                      BiFunction<Player, Map<String, String>, CompletionStage<Map<String, String>>> run) {
        service().register(new ActionRegistry.Action(owner, id, name, description, words(required), words(optional), available, run));
    }

    public static void unregisterAction(Plugin owner, String id) { service().unregister(owner, id); }

    /**
     * Registers a condition for the require list of buttons; the same rules as for actions. The test must be quick and touch no files.
     * A button that gives an argument named in neither list is not shown.
     */
    public static void registerCondition(Plugin owner, String id, String description, String[] required, String[] optional,
                                         BiPredicate<Player, Map<String, String>> test) {
        service().register(new ActionRegistry.Condition(owner, id, description, words(required), words(optional), test));
    }

    /** Optional, after the action: looks at the arguments of a button for /npc pack check; null when they are right, else the reason. */
    public static void registerActionCheck(Plugin owner, String id, Function<Map<String, String>, String> check) {
        service().check(owner, id, check);
    }

    /** The IDs of the registered actions. */
    public static List<String> actions() { return service().actions().stream().map(ActionRegistry.Action::id).toList(); }

    private static List<String> words(String[] names) { return names == null ? List.of() : List.of(names); }
}
