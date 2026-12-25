package dev.toka.npc;

import cn.nukkit.Player;
import cn.nukkit.command.Command;
import cn.nukkit.command.CommandSender;
import cn.nukkit.command.data.CommandDataVersions;
import cn.nukkit.level.Level;
import cn.nukkit.level.Location;
import dev.toka.i18n.Pager;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** /npc: the guide for everybody, and for administrators everything about packs and placements. */
final class NpcCommand extends Command {
    private static final int PAGE = 6;
    private static final String HELP_FORM = "help";
    private final Main plugin;
    private List<List<String>> offered;

    /** A place in a world, and a direction when one was given. */
    private record Spot(String world, double x, double y, double z, Float yaw) {}

    NpcCommand(Main plugin) {
        super("npc", plugin.text("cmd.description"), "/npc help");
        this.plugin = plugin;
        setPermission(Main.USE + ";" + Main.ADMIN);
    }

    /** Offers the packs, placements and worlds of now; sent to the players only when they changed. */
    void refresh() {
        var worlds = plugin.getServer().getLevels().values().stream().map(Level::getFolderName).toList();
        var next = List.of(plugin.packs().ids(), plugin.placements().ids(), worlds);
        if (next.equals(offered)) return;
        offered = next;
        // Swapped in whole: the network thread encodes the command list at any moment.
        setCommandParameters(Completion.forms(next.get(0), next.get(1), next.get(2)));
        plugin.getServer().getOnlinePlayers().values().forEach(Player::sendCommandData);
    }

    /** Players without the admin permission are offered the help only. */
    @Override public CommandDataVersions generateCustomCommandData(Player player) {
        var data = super.generateCustomCommandData(player);
        if (data != null && !player.hasPermission(Main.ADMIN)) data.versions.forEach(version -> version.overloads.keySet().retainAll(List.of(HELP_FORM)));
        return data;
    }

    @Override public boolean execute(CommandSender sender, String label, String[] args) {
        try {
            run(sender, args);
        } catch (Note.Refused refused) {
            sender.sendMessage(plugin.text(refused.note()));
        }
        return true;
    }

    private void run(CommandSender sender, String[] args) {
        boolean admin = sender.hasPermission(Main.ADMIN);
        if (!admin && !sender.hasPermission(Main.USE)) throw new Note.Refused("err.permission");
        String action = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (action.isEmpty()) {
            plugin.lines("cmd.intro").forEach(sender::sendMessage);
            return;
        }
        if (action.equals("help")) {
            help(sender, admin, args);
            return;
        }
        if (!admin) throw new Note.Refused("err.permission");
        switch (action) {
            case "list" -> list(sender, args);
            case "info" -> info(sender, placement(args));
            case "place" -> place(sender, args);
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
            case "tp" -> {
                var one = placement(args);
                player(sender).teleport(new Location(one.x(), one.y(), one.z(), player(sender).yaw, 0, level(one.world())));
            }
            case "pack" -> packs(sender, args);
            case "actions" -> actions(sender);
            case "reload" -> {
                boolean read = plugin.reloadAll();
                sender.sendMessage(plugin.text(read ? "msg.reloaded" : "msg.reloadedPartly"));
            }
            case "status" -> sender.sendMessage(plugin.text("msg.status", plugin.packs().all().size(), plugin.placements().all().size(),
                    plugin.settings().maxNpcs(), plugin.spawner().count(), plugin.registry().actions().size(), plugin.registry().conditions().size()));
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
        Placement found = plugin.placements().get(id.toLowerCase(Locale.ROOT));
        if (found == null) throw new Note.Refused("err.placement", id);
        return found;
    }

    private Packs.Loaded pack(String[] args, int index) {
        String id = need(args, index);
        Packs.Loaded found = plugin.packs().get(id.toLowerCase(Locale.ROOT));
        if (found == null) throw new Note.Refused("err.packUnknown", id);
        return found;
    }

    private Level level(String name) {
        Level level = plugin.getServer().getLevelByName(name);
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
        plugin.placements().put(next);
        plugin.spawner().refresh(next.id());
        refresh();
        sender.sendMessage(plugin.text(message, next.id(), where(next), next.pack()));
    }

    private static String where(Placement one) {
        return String.format(Locale.ROOT, "%s %.2f %.2f %.2f", one.world(), one.x(), one.y(), one.z());
    }

    private void place(CommandSender sender, String[] args) {
        var pack = pack(args, 1).pack();
        boolean named = args.length > 2 && !args[2].equalsIgnoreCase("at");
        String id = named ? args[2] : plugin.placements().nextId(pack.id());
        if (!Placements.validId(id)) throw new Note.Refused("err.id", id);
        if (plugin.placements().get(id) != null) throw new Note.Refused("err.taken", id);
        if (plugin.placements().all().size() >= plugin.settings().maxNpcs()) throw new Note.Refused("err.full", plugin.settings().maxNpcs());
        Spot spot = spot(sender, args, named ? 3 : 2);
        save(sender, new Placement(id, pack.id(), pack.identity().uuid(), spot.world(), spot.x(), spot.y(), spot.z(), spot.yaw() == null ? 0 : spot.yaw(),
                false, "", Schedule.ALWAYS, Map.of(), Map.of()), "msg.placed");
    }

    /** Moving to one's feet keeps the direction; there is turn for that. */
    private void move(CommandSender sender, String[] args) {
        var one = placement(args);
        Spot spot = spot(sender, args, 2);
        save(sender, one.at(spot.world(), spot.x(), spot.y(), spot.z(), args.length > 2 && spot.yaw() != null ? spot.yaw() : one.yaw()), "msg.moved");
    }

    private void remove(CommandSender sender, String[] args) {
        var one = placement(args);
        if (args.length < 3 || !args[2].equalsIgnoreCase("confirm")) {
            sender.sendMessage(plugin.text("msg.confirmRemove", one.id(), where(one)));
            return;
        }
        plugin.placements().remove(one.id());
        plugin.spawner().refresh(one.id());
        refresh();
        sender.sendMessage(plugin.text("msg.removed", one.id()));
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
            save(sender, one.during(Schedule.parse(rule, plugin.settings().zone())), "msg.timed");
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
        var lines = plugin.lines("help.lines").stream().filter(line -> admin || !line.startsWith("admin|")).map(line -> line.substring(line.indexOf('|') + 1)).toList();
        page(sender, plugin.text("help.title"), lines, args, "help");
    }

    private void page(CommandSender sender, String title, List<String> lines, String[] args, String word) {
        var page = Pager.of(lines, PAGE, Pager.parse(args.length > 1 ? args[1] : null, 1));
        sender.sendMessage(title);
        page.lines().forEach(sender::sendMessage);
        if (page.pages() > 1) sender.sendMessage(plugin.text("help.page", page.page(), page.pages(), word));
    }

    /** Why a placement is or is not there. */
    private Note state(Placement one) {
        if (one.hidden()) return new Note("state.hidden");
        if (plugin.spawner().pack(one) == null) return new Note("state.noPack");
        if (one.when() == null) return new Note("state.badWhen");
        if (!one.when().matches(Instant.now())) return new Note("state.notNow");
        return new Note(plugin.spawner().live(one.id()) != null ? "state.live" : "state.waiting");
    }

    private void list(CommandSender sender, String[] args) {
        var lines = plugin.placements().all().stream().map(one -> plugin.text("list.row", one.id(), one.pack(), where(one), state(one))).toList();
        page(sender, plugin.text("list.title", lines.size()), lines.isEmpty() ? List.of(plugin.text("list.empty")) : lines, args, "list");
    }

    private void info(CommandSender sender, Placement one) {
        sender.sendMessage(plugin.text("info.head", one.id(), one.pack(), where(one), one.yaw(), state(one)));
        if (!one.name().isEmpty()) sender.sendMessage(plugin.text("info.name", one.name()));
        if (!one.whenText().isEmpty()) sender.sendMessage(plugin.text("info.when", one.whenText()));
        var loaded = plugin.spawner().pack(one);
        if (loaded != null) buttons(sender, loaded.pack());
    }

    /** Every button of the first level with what is wrong in it or below it. */
    private void buttons(CommandSender sender, NpcPack pack) {
        var problems = plugin.registry().problems(pack.buttons());
        for (int i = 0; i < pack.buttons().size(); i++) {
            String at = String.valueOf(i + 1);
            if (problems.keySet().stream().noneMatch(key -> key.equals(at) || key.startsWith(at + ".")))
                sender.sendMessage(plugin.text("info.buttonOk", at, pack.buttons().get(i).label()));
        }
        problems.forEach((at, notes) -> notes.forEach(note -> sender.sendMessage(plugin.text("info.buttonBad", at, note))));
    }

    private void packs(CommandSender sender, String[] args) {
        switch (need(args, 1).toLowerCase(Locale.ROOT)) {
            case "list" -> {
                var all = plugin.packs().all();
                sender.sendMessage(plugin.text("pack.title", all.size()));
                for (var one : all) sender.sendMessage(plugin.text("pack.row", one.pack().id(), one.pack().identity().version(), one.pack().name(),
                        one.look().species() == null ? "player" : one.look().species().name(), one.notes().size()));
            }
            case "reload" -> {
                plugin.readPacks();
                plugin.spawner().refreshAll();
                refresh();
                sender.sendMessage(plugin.text("pack.reloaded", plugin.packs().all().size()));
            }
            case "check" -> {
                var one = pack(args, 2);
                sender.sendMessage(plugin.text("pack.checked", one.pack().id(), one.pack().identity().version()));
                one.notes().forEach(note -> sender.sendMessage(plugin.text("pack.note", note)));
                buttons(sender, one.pack());
            }
            default -> throw new Note.Refused("err.usage");
        }
    }

    private void actions(CommandSender sender) {
        var lines = new ArrayList<String>();
        for (var action : plugin.registry().actions())
            lines.add(plugin.text("actions.row", action.id(), action.name(), args(action.required(), action.optional()), action.description(), action.owner().getName()));
        for (var condition : plugin.registry().conditions())
            lines.add(plugin.text("actions.condition", condition.id(), args(condition.required(), List.of()), condition.description(), condition.owner().getName()));
        if (lines.isEmpty()) lines.add(plugin.text("actions.empty"));
        lines.forEach(sender::sendMessage);
    }

    private static String args(List<String> required, List<String> optional) {
        var out = new ArrayList<String>();
        required.forEach(name -> out.add("<" + name + ">"));
        optional.forEach(name -> out.add("[" + name + "]"));
        return out.isEmpty() ? "-" : String.join(" ", out);
    }
}
