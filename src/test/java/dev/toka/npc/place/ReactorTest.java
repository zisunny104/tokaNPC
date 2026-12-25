package dev.toka.npc.place;

import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import dev.toka.npc.action.ActionRegistry;
import dev.toka.npc.entity.NpcEntity;
import dev.toka.npc.pack.NpcPackTest;
import dev.toka.npc.util.Texts;
import org.junit.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

public class ReactorTest {
    private final Texts texts = mock(Texts.class);
    private final Reactor reactor = new Reactor(mock(Spawner.class), new ActionRegistry(note -> fail(note.toString()), Runnable::run), () -> null, texts,
            Clock.fixed(Instant.parse("2026-12-25T12:00:00Z"), ZoneOffset.UTC));

    private static NpcEntity role(String reactions) {
        var pack = NpcPackTest.parse(NpcPackTest.HEAD + "reactions:\n" + reactions);
        NpcEntity npc = mock(NpcEntity.class);
        when(npc.role()).thenReturn(new NpcEntity.Role("demo-1", pack, null, "Demo", ""));
        when(npc.entity()).thenReturn(mock(Entity.class));
        return npc;
    }

    private static Player player() {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        return player;
    }

    /** Clicking on and on must not turn half a chance into a sure thing. */
    @Test public void aFailedChanceStartsTheCooldownToo() {
        when(texts.text(anyString(), any(Object[].class))).thenReturn("Hi");
        var npc = role("  - {on: click, say: Hi, chance: 50, cooldown: 60}\n");
        int lucky = 0;
        for (int i = 0; i < 40; i++) {
            Player player = player();
            for (int click = 0; click < 50; click++) if (reactor.react(player, npc, "click")) lucky++;
        }
        assertTrue(String.valueOf(lucky), lucky > 0 && lucky < 40);
    }

    @Test public void onlySpokenReactionsCountAsSpoken() {
        assertFalse(reactor.react(player(), role("  - {on: click, sound: mob.cat.meow}\n"), "click"));
        assertFalse(reactor.react(player(), role("  - {on: near, say: Hi}\n"), "click"));
    }
}
