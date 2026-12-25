package dev.toka.npc;

import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import cn.nukkit.event.EventHandler;
import cn.nukkit.event.Listener;
import cn.nukkit.event.level.LevelLoadEvent;
import cn.nukkit.event.level.LevelUnloadEvent;
import cn.nukkit.event.plugin.PluginDisableEvent;
import cn.nukkit.item.Item;
import cn.nukkit.level.Location;
import cn.nukkit.plugin.Plugin;
import cn.nukkit.plugin.PluginBase;
import dev.toka.i18n.Messages;
import dev.toka.npc.action.ActionRegistry;
import dev.toka.npc.command.NpcCommand;
import dev.toka.npc.entity.ModelResources;
import dev.toka.npc.entity.NpcEntity;
import dev.toka.npc.menu.ActionRunner;
import dev.toka.npc.menu.ClickListener;
import dev.toka.npc.menu.MenuController;
import dev.toka.npc.pack.NpcPack;
import dev.toka.npc.pack.PackInstaller;
import dev.toka.npc.pack.PackRegistry;
import dev.toka.npc.place.Gaze;
import dev.toka.npc.place.Owned;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionStage;
import java.util.function.BiConsumer;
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
    private Owned owned;
    private MenuController menus;
    private NpcCommand command;
    private Reactor reactor;
    private ModelResources models;

    /** Custom models can only be registered now, so new ZIP files are installed first; one installed later shows after the next full restart. */
    /** Adds what a new version brought to config.yml, keeping the owner's values. */
    private void updateConfig() {
        try (var template = getResource("config.yml")) {
            var added = dev.toka.i18n.ConfigUpdate.apply(getDataFolder().toPath().resolve("config.yml"), template);
            if (added.isEmpty()) return;
            reloadConfig();
            getLogger().info("config.yml: added " + added + ", previous file kept as config.yml.bak");
        } catch (java.io.IOException | RuntimeException failure) {
            getLogger().warning("config.yml: " + failure);
        }
    }

    @Override public void onLoad() {
        Path folder = getDataFolder().toPath();
        models = new ModelResources(folder.resolve("npcs"));
        try {
            // A refused ZIP is refused again, and reported, when the packs are read.
            PackInstaller.installAll(folder.resolve("npcs"), (file, note) -> {});
        } catch (IOException | RuntimeException failure) {
            getLogger().warning("packs: " + failure);
        }
        try {
            var resources = models.load(folder.resolve("pack-cache"));
            if (resources.isEmpty()) return;
            var manager = getServer().getResourcePackManager();
            manager.registerPackLoader(() -> resources);
            manager.reloadPacks();
        } catch (IOException | RuntimeException failure) {
            getLogger().warning("models: " + failure);
        }
    }

    @Override public void onEnable() {
        saveDefaultConfig();
        updateConfig();
        texts = new Texts(new Messages(getClass().getClassLoader(), getDataFolder().toPath(), getConfig().getString("language", "zh-TW"), getLogger()::warning));
        settings = Settings.read(getConfig(), this::warn);
        Path folder = getDataFolder().toPath();
        registry = new ActionRegistry(this::warn, this::onServerThread);
        packs = new PackRegistry(folder.resolve("npcs"), Main::item, models::notes);
        placements = new PlacementStore(folder.resolve("npcs.yml"));
        owned = new Owned(packs, () -> settings.zone());
        spawner = new Spawner(this, packs, placements, texts, this::warn, this::nameStyle, owned);
        reactor = new Reactor(spawner, registry, () -> settings, texts, Clock.systemUTC());
        var runner = new ActionRunner(registry, () -> settings, texts, Clock.systemUTC(), reactor::react);
        menus = new MenuController(registry, runner, spawner, () -> settings, texts);
        instance = this;
        readPacks();
        readPlacements();
        var plugins = getServer().getPluginManager();
        for (Listener listener : List.of(this, spawner, reactor, new ClickListener(menus, this::announce, (player, npc) -> reactor.react(player, npc, "click")))) plugins.registerEvents(listener, this);
        command = new NpcCommand(getServer(), texts, () -> settings, packs, placements, spawner, registry, owned, new NpcCommand.Reloader() {
            @Override public List<Note> packs() { return readPacks(); }

            @Override public NpcCommand.Reloaded all() { return reloadAll(); }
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
            // Here and not in placeRole: a changed completion goes to every player.
            command.refresh();
        }, 100, 100);
        scheduler.scheduleDelayedRepeatingTask(this, new Gaze(spawner, () -> settings, reactor::busy)::turn, 5, 5);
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

    /**
     * Installs new ZIP files and reads all packs.
     *
     * @return the ZIP files and packs that failed, with the reasons
     */
    private List<Note> readPacks() {
        var failed = new ArrayList<Note>();
        try {
            failed.addAll(PackInstaller.installAll(getDataFolder().toPath().resolve("npcs"), this::warnPack));
            failed.addAll(packs.load(settings.zone(), this::warnPack));
        } catch (IOException failure) {
            var unreadable = new Note("log.packsUnreadable", failure.getMessage());
            warn(unreadable);
            failed.add(unreadable);
        }
        return failed;
    }

    private void warnPack(String pack, Note note) { warn(new Note("log.pack", pack, note)); }

    /** @return why npcs.yml could not be read, or null; the placements in memory stay then */
    private Note readPlacements() {
        try {
            placements.load(settings.zone(), (id, note) -> warn(new Note("log.placement", id, note)));
            return null;
        } catch (Note.Refused broken) {
            warn(new Note("log.placementsUnreadable", broken.note()));
            return broken.note();
        }
    }

    /** /npc reload: the config, the texts, the packs and the placements. */
    private NpcCommand.Reloaded reloadAll() {
        reloadConfig();
        texts.language(getConfig().getString("language", "zh-TW"));
        settings = Settings.read(getConfig(), this::warn);
        registry.clearWarnings();
        var failed = readPacks();
        Note broken = readPlacements();
        spawner.refreshAll();
        command.refresh();
        return new NpcCommand.Reloaded(broken, failed);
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
        // A sneaking administrator edits the role instead of talking to it, or sees which plugin it belongs to.
        if (player.isSneaking() && player.hasPermission(Permissions.ADMIN)) {
            command.editor().edit(player, npc.role().id());
            return false;
        }
        var click = new NpcClickEvent(player, npc.role().id(), npc.role().pack().id(), npc.entity());
        getServer().getPluginManager().callEvent(click);
        return !click.isCancelled();
    }

    @EventHandler public void onPluginDisable(PluginDisableEvent event) {
        registry.drop(event.getPlugin());
        owned.drop(event.getPlugin()).forEach(spawner::refresh);
    }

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

    /** Takes back an action of the caller; a disabled plugin's actions go by themselves. */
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

    // Roles of other plugins: the owner keeps the settings, tokaNPC shows the role and handles the clicks.

    private static Main running() {
        service();
        return instance;
    }

    /**
     * Shows a role of the caller's plugin, or replaces the one it has under this key. Nothing is saved: call it again after a
     * restart. The role goes when the plugin is disabled.
     *
     * @param key       the caller's own name for it: [a-z0-9][a-z0-9-]{0,39}
     * @param pack      the ID of an installed role pack, which gives the appearance and whatever is not overridden
     * @param at        world, position and facing
     * @param overrides fields of npc.yml to use instead of the pack's: title, name, name-visible, look-at-player, greeting,
     *                  use-text, click, buttons, reactions; may be null
     * @return the npc.id that callbacks and events will carry
     * @throws IllegalArgumentException for an unknown pack, or a field that cannot be used
     */
    public static String placeRole(Plugin owner, String key, String pack, Location at, Map<String, Object> overrides) {
        Main main = running();
        String id = main.owned.put(owner, key, pack, at, overrides);
        main.spawner.refresh(id);
        return id;
    }

    /**
     * Moves a role at once, keeping the rest. One that rides stays in its seat, and the place counts when it appears again;
     * where the chunk is not loaded the role goes, and appears there once it is.
     *
     * @return false when there is none under this key
     */
    public static boolean moveRole(Plugin owner, String key, Location to) {
        Main main = running();
        String id = Owned.id(owner, key);
        if (!main.owned.move(id, to)) return false;
        main.spawner.move(id, to);
        return true;
    }

    /** Removes a role of the caller; false when there is none under this key. */
    public static boolean removeRole(Plugin owner, String key) {
        Main main = running();
        String id = Owned.id(owner, key);
        if (!main.owned.remove(id)) return false;
        main.spawner.refresh(id);
        return true;
    }

    /** The entity of a role of the caller, to seat it for example; null while it is not there. See watchRoles for when it changes. */
    public static Entity roleEntity(Plugin owner, String key) {
        NpcEntity npc = running().spawner.live(Owned.id(owner, key));
        return npc == null ? null : npc.entity();
    }

    /**
     * Tells the caller whenever one of its roles gets an entity or loses it, for example to seat it again. A role keeps its
     * entity while it walks or rides, also far from its spot. It loses it when the chunk it is in is unloaded, and appears at its
     * spot again once that is loaded; settings that are read again and placeRole give it a new entity. Call this before placeRole.
     *
     * @param watcher runs on the server thread with the key of the role and its new entity, or null when it has none now; it
     *                replaces the one given before. Null stops it, and so does disabling the caller. Nothing is told when
     *                tokaNPC itself stops.
     */
    public static void watchRoles(Plugin owner, BiConsumer<String, Entity> watcher) { running().owned.watch(owner, watcher); }

    /** Lets any role that is there say a line to one player, under its name. */
    public static boolean say(String npcId, Player player, String line) {
        Main main = running();
        NpcEntity npc = main.spawner.live(npcId);
        if (npc == null) return false;
        player.sendMessage(main.texts.text("menu.say", npc.role().name(), line));
        return true;
    }

    /**
     * Tells a role that something happened, so that its reactions to that event run for this player.
     *
     * @param event "plugin.thing", such as train.arrive
     */
    public static boolean react(String npcId, Player player, String event) {
        if (event == null || !event.matches(NpcPack.EVENT)) throw new IllegalArgumentException("Invalid event: " + event);
        Main main = running();
        NpcEntity npc = main.spawner.live(npcId);
        if (npc == null) return false;
        main.reactor.react(player, npc, event);
        return true;
    }

    private static List<String> words(String[] names) { return names == null ? List.of() : List.of(names); }
}
