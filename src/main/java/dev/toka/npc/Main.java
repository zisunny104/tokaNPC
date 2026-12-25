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

import java.io.IOException;
import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.Function;

/** Starts the plugin and carries the public API: other plugins call the static methods here, by reflection if they like. */
public final class Main extends PluginBase implements Listener {
    /** The version of the API; it goes up only when something existing changes. */
    public static final int API_VERSION = 1;
    static final String USE = "tokaNPC.use", ADMIN = "tokaNPC.admin";

    record Settings(ZoneId zone, int maxNpcs, double lookRadius, double menuDistance) {}

    private static volatile Main instance;
    private Messages messages;
    private Settings settings;
    private Actions registry;
    private Packs packs;
    private Placements placements;
    private Spawner spawner;
    private Menus menus;
    private NpcCommand command;

    @Override public void onEnable() {
        saveDefaultConfig();
        messages = new Messages(getClass().getClassLoader(), getDataFolder().toPath(), getConfig().getString("language", "zh-TW"), getLogger()::warning);
        settings = readSettings();
        Path folder = getDataFolder().toPath();
        registry = new Actions(this::warn);
        packs = new Packs(folder.resolve("npcs"), Main::item);
        placements = new Placements(folder.resolve("npcs.yml"));
        spawner = new Spawner(this);
        menus = new Menus(this);
        instance = this;
        readPacks();
        readPlacements();
        var plugins = getServer().getPluginManager();
        for (Listener listener : List.of(this, spawner, new Clicks(this))) plugins.registerEvents(listener, this);
        command = new NpcCommand(this);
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
        scheduler.scheduleDelayedRepeatingTask(this, spawner::look, 5, 5);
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

    private Settings readSettings() {
        var config = getConfig();
        ZoneId zone;
        String name = config.getString("timezone", "Asia/Taipei");
        try {
            zone = ZoneId.of(name);
        } catch (DateTimeException unknown) {
            zone = ZoneId.of("Asia/Taipei");
            warn(new Note("log.timezone", name));
        }
        return new Settings(zone, Math.max(0, config.getInt("max-npcs", 100)), Math.clamp(config.getDouble("look-radius", 5), 0, 32),
                Math.clamp(config.getDouble("menu-distance", 8), 2, 64));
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
    void readPacks() {
        try {
            PackInstaller.installAll(getDataFolder().toPath().resolve("npcs"), this::warnPack);
            packs.load(settings.zone(), this::warnPack);
        } catch (IOException failure) {
            warn(new Note("log.packsUnreadable", failure.getMessage()));
        }
    }

    private void warnPack(String pack, Note note) { warn(new Note("log.pack", pack, note)); }

    /** @return whether npcs.yml was read; if not, the placements in memory stay */
    boolean readPlacements() {
        try {
            placements.load(settings.zone(), (id, note) -> warn(new Note("log.placement", id, note)));
            return true;
        } catch (Note.Refused broken) {
            warn(new Note("log.placementsUnreadable", broken.note()));
            return false;
        }
    }

    /** /npc reload: the config, the texts, the packs and the placements. */
    boolean reloadAll() {
        reloadConfig();
        messages.language(getConfig().getString("language", "zh-TW"));
        settings = readSettings();
        registry.clearWarnings();
        readPacks();
        boolean read = readPlacements();
        spawner.refreshAll();
        command.refresh();
        return read;
    }

    Settings settings() { return settings; }
    Actions registry() { return registry; }
    Packs packs() { return packs; }
    Placements placements() { return placements; }
    Spawner spawner() { return spawner; }
    Menus menus() { return menus; }

    String text(String key, Object... args) {
        return messages.text(key, Arrays.stream(args).map(arg -> arg instanceof Note note ? text(note) : arg).toArray());
    }

    String text(Note note) { return text(note.key(), note.args()); }

    List<String> lines(String key) { return messages.lines(key); }

    void warn(Note note) { getLogger().warning(text(note)); }

    @EventHandler public void onPluginDisable(PluginDisableEvent event) { registry.drop(event.getPlugin()); }

    @EventHandler public void onLevelLoad(LevelLoadEvent event) { refreshLater(); }

    @EventHandler public void onLevelUnload(LevelUnloadEvent event) { refreshLater(); }

    /** The world names in the completion change after the event. */
    private void refreshLater() { getServer().getScheduler().scheduleDelayedTask(this, () -> command.refresh(), 1); }

    // API: other plugins, see README

    private static Actions service() {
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
     * @param run       runs when a player presses the button; returns whether it worked, and tells the player when not
     */
    public static void registerAction(Plugin owner, String id, String name, String description, String[] required, String[] optional,
                                      BiPredicate<Player, Map<String, String>> available, BiPredicate<Player, Map<String, String>> run) {
        service().register(new Actions.Action(owner, id, name, description, words(required), words(optional), available, run));
    }

    public static void unregisterAction(Plugin owner, String id) { service().unregister(owner, id); }

    /** Registers a condition for the require list of buttons; the same rules as for actions. The test must be quick and touch no files. */
    public static void registerCondition(Plugin owner, String id, String description, String[] required, BiPredicate<Player, Map<String, String>> test) {
        service().register(new Actions.Condition(owner, id, description, words(required), test));
    }

    /** Optional, after the action: looks at the arguments of a button for /npc pack check; null when they are right, else the reason. */
    public static void registerActionCheck(Plugin owner, String id, Function<Map<String, String>, String> check) {
        service().check(owner, id, check);
    }

    /** The IDs of the registered actions. */
    public static List<String> actions() { return service().actions().stream().map(Actions.Action::id).toList(); }

    private static List<String> words(String[] names) { return names == null ? List.of() : List.of(names); }
}
