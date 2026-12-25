package dev.toka.npc.look;

import cn.nukkit.network.protocol.AnimatePacket;
import cn.nukkit.network.protocol.DataPacket;
import cn.nukkit.network.protocol.EmotePacket;

import java.util.Map;
import java.util.function.LongFunction;

/** The movements a reaction can play on a player model, each with the packet that shows it. */
public final class Animations {
    private static final Map<String, LongFunction<DataPacket>> ALL = Map.of(
            // The default "Waving" emote of the game.
            "wave", id -> emote(id, "4c8ae710-df2e-47cd-814d-cc7bf21a3d67"),
            // The default "Clapping" emote.
            "clap", id -> emote(id, "9a469a61-c83b-4ba9-b507-bdbe64430582"),
            "swing", Animations::swing);

    private Animations() {}

    public static boolean has(String name) { return ALL.containsKey(name); }

    /** @return the packet for one viewer of the entity, or null for an unknown name */
    public static DataPacket packet(String name, long entity) {
        var made = ALL.get(name);
        return made == null ? null : made.apply(entity);
    }

    private static DataPacket emote(long entity, String emote) {
        var packet = new EmotePacket();
        packet.runtimeId = entity;
        packet.emoteID = emote;
        // Without the second flag the client writes in chat that somebody is emoting.
        packet.flags = EmotePacket.FLAG_SERVER | EmotePacket.FLAG_MUTE_ANNOUNCEMENT;
        return packet;
    }

    private static DataPacket swing(long entity) {
        var packet = new AnimatePacket();
        packet.eid = entity;
        packet.action = AnimatePacket.Action.SWING_ARM;
        return packet;
    }
}
