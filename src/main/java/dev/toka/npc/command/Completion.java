package dev.toka.npc.command;

import cn.nukkit.command.data.CommandEnum;
import cn.nukkit.command.data.CommandParamType;
import cn.nukkit.command.data.CommandParameter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Tab completion of /npc. The client crashes on a list with a capital letter, and one list name must always hold the
 * same words, so every spelling has a name of its own.
 */
final class Completion {
    private Completion() {}

    /** @param owned the roles of other plugins, which can only be looked at */
    static Map<String, CommandParameter[]> forms(List<String> packs, List<String> ids, List<String> owned, List<String> worlds) {
        var pack = named("pack", "TokaNpcPack", packs);
        var id = named("id", "TokaNpcId", ids);
        var newId = CommandParameter.newType("newId", CommandParamType.STRING);
        var page = CommandParameter.newType("page", true, CommandParamType.INT);
        var yaw = CommandParameter.newType("yaw", true, CommandParamType.FLOAT);
        CommandParameter[] at = {word("at", "TokaNpcAt", "at"), named("world", "TokaNpcWorld", worlds),
                CommandParameter.newType("position", CommandParamType.POSITION), yaw};

        var out = new LinkedHashMap<String, CommandParameter[]>();
        out.put("help", form(word("action", "TokaNpcHelp", "help"), page));
        out.put("basic", form(word("action", "TokaNpcBasic", "actions", "reload", "status")));
        out.put("list", form(word("action", "TokaNpcList", "list"), page));
        out.put("one", form(word("action", "TokaNpcOne", "show", "hide"), id));
        var all = new ArrayList<>(ids);
        all.addAll(owned);
        out.put("look", form(word("action", "TokaNpcLook", "info", "tp"), named("id", "TokaNpcAnyId", all)));
        var anyId = named("id", "TokaNpcId", ids);
        anyId.optional = true;
        out.put("edit", form(word("action", "TokaNpcEdit", "edit"), anyId));
        var place = word("action", "TokaNpcPlace", "place");
        out.put("place", form(place, pack, CommandParameter.newType("newId", true, CommandParamType.STRING)));
        out.put("placeAt", form(new CommandParameter[]{place, pack}, at));
        out.put("placeIdAt", form(new CommandParameter[]{place, pack, newId}, at));
        var move = word("action", "TokaNpcMove", "move");
        out.put("move", form(move, id));
        out.put("moveAt", form(new CommandParameter[]{move, id}, at));
        out.put("turn", form(word("action", "TokaNpcTurn", "turn"), id, yaw));
        var confirm = CommandParameter.newEnum("confirm", true, new CommandEnum("TokaNpcConfirm", "confirm"));
        out.put("remove", form(word("action", "TokaNpcRemove", "remove"), id, confirm));
        out.put("name", form(word("action", "TokaNpcName", "name"), id, CommandParameter.newType("name", CommandParamType.RAWTEXT)));
        out.put("packSet", form(word("action", "TokaNpcPackSet", "pack-set"), id, pack));
        out.put("time", form(word("action", "TokaNpcTime", "time"), id, CommandParameter.newType("from", CommandParamType.STRING),
                CommandParameter.newType("until", CommandParamType.STRING)));
        var path = word("action", "TokaNpcPath", "path");
        out.put("path", form(path, id, word("step", "TokaNpcPathDo", "undo", "list")));
        out.put("pathAdd", form(path, id, word("step", "TokaNpcPathAdd", "add"), CommandParameter.newType("seconds", true, CommandParamType.INT)));
        out.put("pathClear", form(path, id, word("step", "TokaNpcPathClear", "clear"), confirm));
        var packAction = word("action", "TokaNpcPacks", "pack");
        out.put("pack", form(packAction, word("step", "TokaNpcPacksDo", "list", "reload")));
        out.put("packCheck", form(packAction, word("step", "TokaNpcPacksCheck", "check"), pack));
        return out;
    }

    private static CommandParameter[] form(CommandParameter... parameters) { return parameters; }

    private static CommandParameter[] form(CommandParameter[] first, CommandParameter[] rest) {
        var all = new ArrayList<>(List.of(first));
        all.addAll(List.of(rest));
        return all.toArray(CommandParameter[]::new);
    }

    private static CommandParameter word(String label, String name, String... values) {
        return CommandParameter.newEnum(label, false, new CommandEnum(name, values));
    }

    /** The names that exist now; plain text while there are none, because the client refuses an empty list. */
    private static CommandParameter named(String label, String name, List<String> names) {
        List<String> offered = names.stream().map(one -> one.toLowerCase(Locale.ROOT)).filter(one -> one.chars().noneMatch(Character::isWhitespace)).distinct().sorted().toList();
        return offered.isEmpty() ? CommandParameter.newType(label, CommandParamType.STRING)
                : CommandParameter.newEnum(label, false, new CommandEnum(name, offered));
    }
}
