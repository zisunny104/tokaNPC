package dev.toka.npc.command;

import cn.nukkit.Player;
import cn.nukkit.Server;
import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import cn.nukkit.command.data.CommandDataVersions;
import cn.nukkit.level.Level;
import cn.nukkit.level.Location;
import dev.toka.i18n.Pager;
import dev.toka.npc.action.ActionRegistry;
import dev.toka.npc.pack.NpcPack;
import dev.toka.npc.pack.PackRegistry;
import dev.toka.npc.place.Placement;
import dev.toka.npc.place.Owned;
import dev.toka.npc.place.PlacementStore;
import dev.toka.npc.place.Spawner;
import dev.toka.npc.util.Note;
import dev.toka.npc.util.Permissions;
import dev.toka.npc.util.Schedule;
import dev.toka.npc.util.Settings;
import dev.toka.npc.util.Texts;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

/** /npc: the guide for everybody, and for administrators everything about packs and placements. */
public final class NpcCommand extends Command {
    private static final int PAGE = 6;
    private static final String HELP_FORM = "help";
    private final Server server;
    private final Texts texts;
    private final Supplier<Settings> settings;
    private final PackRegistry packs;
    private final PlacementStore placements;
    private final Spawner spawner;
    private final Owned owned;
    private final ActionRegistry actions;
    private final Reloader reloader;
    private final Editor editor;
    private List<List<String>> offered;

    /** A place in a world, and a direction when one was given. */
    private record Spot(String world, double x, double y, double z, Float yaw) {}

    /** What only the plugin itself can do. */
    public interface Reloader {
        /** Installs and reads the packs again; returns those that failed, with the reasons. */
        List<Note> packs();

        /** Reads everything again. */
        Reloaded all();
    }

    /**
     * @param placements why the placements could not be read, or null
     * @param packs      the packs that failed, with the reasons
     */
    public record Reloaded(Note placements, List<Note> packs) {}

    public NpcCommand(Server server, Texts texts, Supplier<Settings> settings, PackRegistry packs, PlacementStore placements,
                      Spawner spawner, ActionRegistry actions, Owned owned, Reloader reloader) {
        super("npc", texts.text("cmd.description"), "/npc help");
        this.server = server;
        this.texts = texts;
        this.settings = settings;
        this.packs = packs;
        this.placements = placements;
        this.spawner = spawner;
        this.actions = actions;
        this.owned = owned;
        this.reloader = reloader;
        this.editor = new Editor(this, texts, packs, placements);
        setPermission(Permissions.USE + ";" + Permissions.ADMIN);
    }

    /** The windows of administrators; the plugin registers its events. */
    public Editor editor() { return editor; }

    /** Offers the packs, placements and worlds of now; sent to the players only when they changed. */
    public void refresh() {
        var worlds = server.getLevels().values().stream().map(Level::getFolderName).toList();
        var next = List.of(packs.ids(), placements.ids(), owned.all().stream().map(Owned.Role::id).toList(), worlds);
        if (next.equals(offered)) return;
        offered = next;
        // Swapped in whole: the network thread encodes the command list at any moment.
        setCommandParameters(Completion.forms(next.get(0), next.get(1), next.get(2), next.get(3)));
        server.getOnlinePlayers().values().forEach(Player::sendCommandData);
    }

    /** Players without the admin permission are offered the help only. */
    @Override public CommandDataVersions generateCustomCommandData(Player player) {
        var data = super.generateCustomCommandData(player);
        if (data != null && !player.hasPermission(Permissions.ADMIN)) data.versions.forEach(version -> version.overloads.keySet().retainAll(List.of(HELP_FORM)));
        return data;
    }

    @Override public boolean execute(CommandSender sender, String label, String[] args) {
        try {
            run(sender, args);
        } catch (Note.Refused refused) {
            sender.sendMessage(texts.text(refused.note()));
        }
        return true;
    }

    private void run(CommandSender sender, String[] args) {
        boolean admin = sender.hasPermission(Permissions.ADMIN);
        if (!admin && !sender.hasPermission(Permissions.USE)) throw new Note.Refused("err.permission");
        String action = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (action.isEmpty()) {
            texts.lines("cmd.intro").forEach(sender::sendMessage);
            if (admin) sender.sendMessage(texts.text("cmd.introAdmin"));
            return;
        }
        if (action.equals("help")) {
            help(sender, admin, args);
            return;
        }
        if (!admin) throw new Note.Refused("err.permission");
        switch (action) {
            case "list" -> list(sender, args);
            case "info" -> {
                Owned.Role role = owned(args);
                if (role == null) info(sender, placement(args));
                else info(sender, role);
            }
            case "place" -> place(sender, args);
            case "edit" -> {
                if (args.length > 1) editor.edit(player(sender), placement(args).id());
                else editor.list(player(sender));
            }
            case "move" -> move(sender, args);
            case "turn" -> {
                var one = placement(args);
                float yaw = args.length > 2 ? yaw(args[2]) : (float) player(sender).yaw;
                save(sender, one.at(one.world(), one.x(), one.y(), one.z(), yaw), "msg.turned");
            }
            case "remove" -> remove(sender, args);
            case "show" -> save(sender, placement(args).hidden(false), "msg.shown");
            case "hide" -> save(sender, placement(args).hidden(true), "msg.hidden");
            case "name" -> name(sender, args);
            case "pack-set" -> {
                var one = placement(args);
                save(sender, one.packed(pack(args, 2).pack()), "msg.packSet");
            }
            case "time" -> time(sender, args);
            case "path" -> path(sender, args);
            case "tp" -> {
                Owned.Role role = owned(args);
                if (role == null) {
                    var one = placement(args);
                    teleport(player(sender), one.world(), one.x(), one.y(), one.z());
                } else {
                    var at = now(role);
                    teleport(player(sender), at.world(), at.x(), at.y(), at.z());
                }
            }
            case "pack" -> packs(sender, args);
            case "actions" -> actions(sender);
            case "reload" -> {
                Reloaded result = reloader.all();
                sender.sendMessage(texts.text(result.placements() == null ? "msg.reloaded" : "msg.reloadedPartly"));
                if (result.placements() != null) sender.sendMessage(texts.text("pack.note", result.placements()));
                failures(sender, result.packs());
            }
            case "status" -> sender.sendMessage(texts.text("msg.status", packs.all().size(), placements.all().size(),
                    settings.get().maxNpcs(), spawner.present().size(), actions.actions().size(), actions.conditions().size()));
            default -> throw new Note.Refused("err.usage");
        }
    }

    // ---- arguments

    private static String need(String[] args, int index) {
        if (args.length <= index) throw new Note.Refused("err.usage");
        return args[index];
    }

    private static Player player(CommandSender sender) {
        if (sender instanceof Player player) return player;
        throw new Note.Refused("err.player");
    }

    private Placement placement(String[] args) {
        String id = need(args, 1);
        Placement found = placements.get(id.toLowerCase(Locale.ROOT));
        Owned.Role role = found == null ? owned(args) : null;
        if (role != null) throw new Note.Refused("err.owned", role.id(), role.owner());
        if (found == null) throw new Note.Refused("err.placement", id);
        return found;
    }

    /** The role of another plugin with this ID, or null. */
    private Owned.Role owned(String[] args) { return owned.get(need(args, 1).toLowerCase(Locale.ROOT)); }

    private void teleport(Player player, String world, double x, double y, double z) {
        player.teleport(new Location(x, y, z, player.yaw, 0, level(world)));
    }

    /** The role with the position it has at this moment: it may have walked or ridden away. */
    private Owned.Role now(Owned.Role role) {
        var npc = spawner.live(role.id());
        if (npc == null) return role;
        var at = npc.entity();
        return new Owned.Role(role.id(), role.owner(), role.pack(), at.getLevel().getFolderName(), at.x, at.y, at.z, (float) at.yaw, role.overrides());
    }

    private PackRegistry.Loaded pack(String[] args, int index) {
        String id = need(args, index);
        PackRegistry.Loaded found = packs.get(id.toLowerCase(Locale.ROOT));
        if (found == null) throw new Note.Refused("err.packUnknown", id);
        return found;
    }

    private Level level(String name) {
        Level level = server.getLevelByName(name);
        if (level == null) throw new Note.Refused("err.world", name);
        return level;
    }

    /** The feet of the player, or what follows the word at: world, x, y, z and maybe the direction. */
    private Spot spot(CommandSender sender, String[] args, int index) {
        if (args.length <= index) {
            Player player = player(sender);
            return new Spot(player.getLevel().getFolderName(), round(player.x), round(player.y), round(player.z), (float) player.yaw);
        }
        if (!args[index].equalsIgnoreCase("at") || args.length < index + 5 || args.length > index + 6) throw new Note.Refused("err.usage");
        Player here = sender instanceof Player player ? player : null;
        return new Spot(level(args[index + 1]).getFolderName(), coordinate(args[index + 2], here == null ? null : here.x, true),
                coordinate(args[index + 3], here == null ? null : here.y, false), coordinate(args[index + 4], here == null ? null : here.z, true),
                args.length > index + 5 ? yaw(args[index + 5]) : null);
    }

    private static double round(double value) { return Math.round(value * 100) / 100.0; }

    /**
     * @param here   what ~ stands for, null on the console
     * @param centre whether a whole number means the middle of that block
     */
    static double coordinate(String text, Double here, boolean centre) {
        boolean relative = text.startsWith("~");
        if (relative && here == null) throw new Note.Refused("err.number", text);
        String number = relative ? text.substring(1) : text;
        double value = relative && number.isEmpty() ? 0 : number(number);
        if (relative) return round(here + value);
        return centre && number.matches("-?\\d+") ? value + 0.5 : value;
    }

    private static double number(String text) {
        if (!text.matches("[+-]?\\d{1,8}(\\.\\d{1,8})?")) throw new Note.Refused("err.number", text);
        return Double.parseDouble(text);
    }

    private static float yaw(String text) { return (float) (((number(text) % 360) + 360) % 360); }

    // ---- placements

    private void save(CommandSender sender, Placement next, String message) {
        placements.put(next);
        spawner.refresh(next.id());
        refresh();
        sender.sendMessage(texts.text(message, next.id(), where(next), next.pack()));
    }

    private static String where(Placement one) { return where(one.world(), one.x(), one.y(), one.z()); }

    private static String where(String world, double x, double y, double z) {
        return String.format(Locale.ROOT, "%s %.2f %.2f %.2f", world, x, y, z);
    }

    private void place(CommandSender sender, String[] args) {
        var pack = pack(args, 1).pack();
        boolean named = args.length > 2 && !args[2].equalsIgnoreCase("at");
        String id = named ? args[2] : placements.nextId(pack.id());
        if (!PlacementStore.validId(id)) throw new Note.Refused("err.id", id);
        if (placements.get(id) != null) throw new Note.Refused("err.taken", id);
        if (placements.all().size() >= settings.get().maxNpcs()) throw new Note.Refused("err.full", settings.get().maxNpcs());
        Spot spot = spot(sender, args, named ? 3 : 2);
        save(sender, new Placement(id, pack.id(), pack.identity().uuid(), spot.world(), spot.x(), spot.y(), spot.z(), spot.yaw() == null ? 0 : spot.yaw(),
                false, "", Schedule.ALWAYS, Map.of(), Map.of()), "msg.placed");
        if (sender instanceof Player) sender.sendMessage(texts.text("msg.placedHint", id));
    }

    /** Moving to one's feet keeps the direction; there is turn for that. */
    private void move(CommandSender sender, String[] args) {
        var one = placement(args);
        Spot spot = spot(sender, args, 2);
        var next = one.at(spot.world(), spot.x(), spot.y(), spot.z(), args.length > 2 && spot.yaw() != null ? spot.yaw() : one.yaw());
        save(sender, next, "msg.moved");
        if (!one.path().isEmpty()) sender.sendMessage(texts.text(next.path().isEmpty() ? "msg.pathDropped" : "msg.pathMoved", next.id(), next.path().size()));
        if (!next.path().isEmpty()) blocked(sender, next.id(), true);
    }

    /** Warns about the parts of a patrol where the role would stop in front of blocks. */
    private void blocked(CommandSender sender, String id, boolean all) {
        var stretches = spawner.blocked(id, all);
        if (stretches == null) sender.sendMessage(texts.text("msg.pathUnchecked"));
        else for (var one : stretches) sender.sendMessage(texts.text("msg.pathBlocked", point(one.from()), point(one.to())));
    }

    private static Note point(int number) { return number == 0 ? new Note("msg.pathHome") : new Note("msg.pathPoint", number); }

    /** /npc path <id> add [seconds] | undo | clear [confirm] | list */
    private void path(CommandSender sender, String[] args) {
        var one = placement(args);
        String step = need(args, 2).toLowerCase(Locale.ROOT);
        switch (step) {
            case "add" -> {
                Player player = player(sender);
                if (!player.getLevel().getFolderName().equalsIgnoreCase(one.world())) throw new Note.Refused("err.pathWorld", one.world());
                if (one.path().size() >= Placement.maxPoints()) throw new Note.Refused("err.pathFull", Placement.maxPoints());
                int wait = args.length > 3 ? (int) Math.min(3600, number(args[3])) : 0;
                save(sender, one.routed(new double[]{round(player.x), round(player.y), round(player.z), Math.max(0, wait)}, false), "msg.pathAdded");
                blocked(sender, one.id(), false);
                sender.sendMessage(texts.text("msg.pathHint"));
            }
            case "undo" -> {
                if (one.path().isEmpty()) throw new Note.Refused("err.pathEmpty", one.id());
                save(sender, one.routed(null, false), "msg.pathUndone");
            }
            case "clear" -> {
                if (one.path().isEmpty()) throw new Note.Refused("err.pathEmpty", one.id());
                if (confirmed(args, 3)) save(sender, one.routed(null, true), "msg.pathCleared");
                else sender.sendMessage(texts.text("msg.confirmPathClear", one.id(), one.path().size()));
            }
            case "list" -> {
                var stops = one.stops();
                if (stops.isEmpty()) throw new Note.Refused("err.pathEmpty", one.id());
                sender.sendMessage(texts.text("msg.pathHead", one.id(), stops.size()));
                for (int i = 0; i < stops.size(); i++) {
                    double[] at = stops.get(i);
                    sender.sendMessage(texts.text("msg.pathRow", i + 1, String.format(Locale.ROOT, "%.2f %.2f %.2f", at[0], at[1], at[2]), (int) at[3]));
                }
            }
            default -> throw new Note.Refused("err.usage");
        }
    }

    private static boolean confirmed(String[] args, int index) { return args.length > index && args[index].equalsIgnoreCase("confirm"); }

    private void remove(CommandSender sender, String[] args) {
        var one = placement(args);
        if (!confirmed(args, 2)) {
            sender.sendMessage(texts.text("msg.confirmRemove", one.id(), where(one)));
            return;
        }
        placements.remove(one.id());
        spawner.refresh(one.id());
        refresh();
        sender.sendMessage(texts.text("msg.removed", one.id()));
    }

    private void name(CommandSender sender, String[] args) {
        var one = placement(args);
        need(args, 2);
        String name = String.join(" ", Arrays.copyOfRange(args, 2, args.length)).strip();
        if (name.isEmpty() || name.codePointCount(0, name.length()) > 48) throw new Note.Refused("err.name");
        save(sender, one.named(name.equals("-") ? "" : name), "msg.named");
    }

    /** Sets the first and last moment and keeps the days and times of the rule. */
    private void time(CommandSender sender, String[] args) {
        var one = placement(args);
        need(args, 3);
        if (one.when() == null) throw new Note.Refused("err.when", one.id());
        var rule = new LinkedHashMap<>(one.whenText());
        bound(rule, "from", args[2]);
        bound(rule, "until", args[3]);
        try {
            save(sender, one.during(Schedule.parse(rule, settings.get().zone())), "msg.timed");
        } catch (Note.Refused refused) {
            throw refused;
        } catch (IllegalArgumentException wrong) {
            throw new Note.Refused("err.time", wrong.getMessage());
        }
    }

    private static void bound(Map<String, Object> rule, String field, String value) {
        if (value.equals("-")) rule.remove(field);
        else rule.put(field, value.toUpperCase(Locale.ROOT));
    }

    // ---- lists

    private void help(CommandSender sender, boolean admin, String[] args) {
        var lines = texts.lines("help.lines").stream().filter(line -> admin || !line.startsWith("admin|")).map(line -> line.substring(line.indexOf('|') + 1)).toList();
        page(sender, texts.text("help.title"), lines, args, "help");
    }

    private void page(CommandSender sender, String title, List<String> lines, String[] args, String word) {
        var page = Pager.of(lines, PAGE, Pager.parse(args.length > 1 ? args[1] : null, 1));
        sender.sendMessage(title);
        page.lines().forEach(sender::sendMessage);
        if (page.pages() > 1) sender.sendMessage(texts.text("help.page", page.page(), page.pages(), word));
    }

    /** Why a placement is or is not there. */
    private Note state(Placement one) {
        if (one.hidden()) return new Note("state.hidden");
        if (spawner.pack(one) == null) return new Note("state.noPack");
        if (one.when() == null) return new Note("state.badWhen");
        if (!one.when().matches(Instant.now())) return new Note("state.notNow");
        return new Note(spawner.live(one.id()) != null ? "state.live" : "state.waiting");
    }

    private Note state(Owned.Role role) {
        try {
            if (owned.resolve(role) == null) return new Note("state.noPack");
        } catch (IllegalArgumentException wrong) {
            return new Note("state.broken", Note.of(wrong));
        }
        return new Note(spawner.live(role.id()) != null ? "state.live" : "state.waiting");
    }

    private void list(CommandSender sender, String[] args) {
        var lines = new ArrayList<>(placements.all().stream().map(one -> texts.text("list.row", one.id(), one.pack(), where(one), state(one))).toList());
        for (var role : owned.all())
            lines.add(texts.text("list.owned", role.id(), role.pack(), role.world() + " " + (int) Math.floor(role.x()) + " " + (int) Math.floor(role.y()) + " " + (int) Math.floor(role.z()), role.owner()));
        if (placements.broken() != null) sender.sendMessage(texts.text("err.file.broken", placements.broken()));
        page(sender, texts.text("list.title", lines.size()), lines.isEmpty() ? List.of(texts.text("list.empty")) : lines, args, "list");
    }

    private void info(CommandSender sender, Placement one) {
        sender.sendMessage(texts.text("info.head", one.id(), one.pack(), where(one), one.yaw(), state(one)));
        if (!one.name().isEmpty()) sender.sendMessage(texts.text("info.name", one.name()));
        if (!one.whenText().isEmpty()) sender.sendMessage(texts.text("info.when", one.whenText()));
        var loaded = spawner.pack(one);
        if (loaded != null) buttons(sender, loaded.pack());
    }

    /** A role of another plugin can only be looked at here. */
    private void info(CommandSender sender, Owned.Role role) {
        var at = now(role);
        Note state = state(role);
        sender.sendMessage(texts.text("info.head", role.id(), role.pack(), where(at.world(), at.x(), at.y(), at.z()), at.yaw(), state));
        sender.sendMessage(texts.text("info.owned", role.owner()));
        if (!state.key().equals("state.noPack") && !state.key().equals("state.broken")) buttons(sender, owned.resolve(role).pack());
    }

    /** The click, or every button of the first level, and the reactions, with what is wrong in them. */
    private void buttons(CommandSender sender, NpcPack pack) {
        if (pack.click() != null) {
            var notes = actions.problems(pack.click());
            if (notes.isEmpty()) sender.sendMessage(texts.text("info.clickOk", pack.click().action()));
            notes.forEach(note -> sender.sendMessage(texts.text("info.clickBad", note)));
        }
        var problems = actions.problems(pack.buttons());
        for (int i = 0; i < pack.buttons().size(); i++) {
            String at = String.valueOf(i + 1);
            if (problems.keySet().stream().noneMatch(key -> key.equals(at) || key.startsWith(at + ".")))
                sender.sendMessage(texts.text("info.buttonOk", at, pack.buttons().get(i).label()));
        }
        problems.forEach((at, notes) -> notes.forEach(note -> sender.sendMessage(texts.text("info.buttonBad", at, note))));
        for (var reaction : pack.reactions()) {
            var notes = actions.problems(reaction);
            if (notes.isEmpty()) sender.sendMessage(texts.text("info.reactionOk", reaction.row(), reaction.on()));
            notes.forEach(note -> sender.sendMessage(texts.text("info.reactionBad", reaction.row(), reaction.on(), note)));
        }
    }

    private void failures(CommandSender sender, List<Note> failed) {
        if (failed.isEmpty()) return;
        sender.sendMessage(texts.text("pack.failures", failed.size()));
        failed.forEach(one -> sender.sendMessage(texts.text(one)));
    }

    private void packs(CommandSender sender, String[] args) {
        switch (need(args, 1).toLowerCase(Locale.ROOT)) {
            case "list" -> {
                var all = packs.all();
                sender.sendMessage(texts.text("pack.title", all.size()));
                for (var one : all) sender.sendMessage(texts.text("pack.row", one.pack().id(), one.pack().identity().version(), one.pack().display("", dev.toka.npc.util.NameStyle.DEFAULT),
                        one.look().species() == null ? "player" : one.look().species().name(), one.notes().size()));
            }
            case "reload" -> {
                var failed = reloader.packs();
                spawner.refreshAll();
                refresh();
                sender.sendMessage(texts.text("pack.reloaded", packs.all().size()));
                failures(sender, failed);
            }
            case "check" -> {
                var one = pack(args, 2);
                sender.sendMessage(texts.text("pack.checked", one.pack().id(), one.pack().identity().version()));
                one.notes().forEach(note -> sender.sendMessage(texts.text("pack.note", note)));
                buttons(sender, one.pack());
            }
            default -> throw new Note.Refused("err.usage");
        }
    }

    private void actions(CommandSender sender) {
        var lines = new ArrayList<String>();
        for (var action : actions.actions())
            lines.add(texts.text("actions.row", action.id(), action.name(), args(action.required(), action.optional()), action.description(), action.owner().getName()));
        for (var condition : actions.conditions())
            lines.add(texts.text("actions.condition", condition.id(), args(condition.required(), condition.optional()), condition.description(), condition.owner().getName()));
        if (lines.isEmpty()) lines.add(texts.text("actions.empty"));
        lines.forEach(sender::sendMessage);
    }

    private static String args(List<String> required, List<String> optional) {
        var out = new ArrayList<String>();
        required.forEach(name -> out.add("<" + name + ">"));
        optional.forEach(name -> out.add("[" + name + "]"));
        return out.isEmpty() ? "-" : String.join(" ", out);
    }
}
