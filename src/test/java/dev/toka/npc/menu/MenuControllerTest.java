package dev.toka.npc.menu;

import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import cn.nukkit.event.player.PlayerFormRespondedEvent;
import cn.nukkit.form.window.FormWindowSimple;
import cn.nukkit.level.Level;
import cn.nukkit.plugin.Plugin;
import dev.toka.npc.action.ActionRegistry;
import dev.toka.npc.entity.NpcEntity;
import dev.toka.npc.pack.NpcPackTest;
import dev.toka.npc.place.Spawner;
import dev.toka.npc.util.Permissions;
import dev.toka.npc.util.Settings;
import dev.toka.npc.util.Texts;
import org.junit.Before;
import org.junit.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

public class MenuControllerTest {
    private final Texts texts = mock(Texts.class);
    private final Spawner spawner = mock(Spawner.class);
    private final ActionRegistry actions = new ActionRegistry(note -> fail(note.toString()), Runnable::run);
    private final Player player = mock(Player.class);
    private final Level level = mock(Level.class);
    private final List<FormWindowSimple> windows = new ArrayList<>();
    private final List<String> said = new ArrayList<>();
    private final AtomicInteger ran = new AtomicInteger();
    private final AtomicReference<Boolean> open = new AtomicReference<>(true);
    private CompletableFuture<Map<String, String>> ending = CompletableFuture.completedFuture(Map.of("result", "done"));
    private final Clock clock = mock(Clock.class);
    private final ActionRunner runner = new ActionRunner(actions, () -> new Settings(ZoneOffset.UTC, 100, 5, 8, "§d"), texts, clock);
    private final MenuController menus = new MenuController(actions, runner, spawner, () -> new Settings(ZoneOffset.UTC, 100, 5, 8, "§d"), texts);
    private NpcEntity npc;

    @Before public void people() {
        when(texts.text(anyString(), any(Object[].class))).thenAnswer(call -> call.getArgument(0));
        when(texts.text(eq("menu.say"), any(Object[].class))).thenAnswer(call -> call.getArgument(1) + ": " + call.getArgument(2));
        when(texts.lines(anyString())).thenAnswer(call -> List.of(call.<String>getArgument(0)));
        now(Instant.parse("2026-12-25T12:00:00Z"));
        when(player.getName()).thenReturn("Ann");
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.isOnline()).thenReturn(true);
        when(player.isAlive()).thenReturn(true);
        when(player.hasPermission(Permissions.USE)).thenReturn(true);
        when(player.getLevel()).thenReturn(level);
        when(player.showFormWindow(any())).thenAnswer(call -> { windows.add(call.getArgument(0)); return windows.size(); });
        doAnswer(call -> said.add(call.getArgument(0))).when(player).sendMessage(anyString());
        Plugin shop = mock(Plugin.class);
        when(shop.getName()).thenReturn("shop");
        actions.register(new ActionRegistry.Action(shop, "shop.open", "", "", List.of(), List.of(), (p, a) -> open.get(), (p, a) -> { ran.incrementAndGet(); return ending; }));
    }

    private void now(Instant now) {
        when(clock.instant()).thenReturn(now);
        when(clock.millis()).thenReturn(now.toEpochMilli());
    }

    private void role(String more) {
        var pack = NpcPackTest.parse(NpcPackTest.HEAD + more);
        Entity entity = mock(Entity.class, withSettings().extraInterfaces(NpcEntity.class));
        npc = (NpcEntity) entity;
        when(npc.entity()).thenReturn(entity);
        when(entity.getLevel()).thenReturn(level);
        when(npc.role()).thenReturn(new NpcEntity.Role("demo-1", pack, null, pack.name(), ""));
        when(spawner.live("demo-1")).thenReturn(npc);
    }

    private List<String> buttons() { return windows.getLast().getButtons().stream().map(button -> button.getText()).toList(); }

    private void press(int button) { answer(windows.size(), button); }

    private void answer(int form, int button) {
        var window = windows.get(form - 1);
        window.setResponse(String.valueOf(button));
        menus.handle(new PlayerFormRespondedEvent(player, form, window));
    }

    @Test public void onlyUsableButtonsAreShownAndRun() {
        role("greeting: Hi\nbuttons: [{label: A, action: shop.none}, {label: B, action: shop.open, reply: Bye}, {label: C, text: T, permission: demo.no}, {label: D, text: T}]");
        menus.click(player, npc, false);
        assertEquals("Hi", windows.getLast().getContent());
        assertEquals(List.of("B", "D"), buttons());
        press(0);
        assertEquals(1, ran.get());
        assertEquals(List.of("Demo: Bye"), said);
    }

    @Test public void withoutUsableButtonsOnlyTheGreetingIsSaid() {
        role("greeting: Meow\nbuttons: [{label: A, action: shop.none}]");
        menus.click(player, npc, false);
        assertTrue(windows.isEmpty());
        assertEquals(List.of("Demo: Meow"), said);
        role("greeting: Meow");
        menus.click(player, npc, false);
        assertEquals("Demo: Meow", said.getLast());
        role("buttons: [{label: A, action: shop.none}]");
        menus.click(player, npc, false);
        assertEquals("a click is never left without an answer", "Demo: reply.closed", said.getLast());
    }

    @Test public void aReactionThatSpokeStandsForTheGreeting() {
        role("greeting: Meow");
        menus.click(player, npc, true);
        assertTrue(said.isEmpty());
        role("buttons: [{label: A, action: shop.none}]");
        menus.click(player, npc, true);
        assertEquals(List.of("Demo: reply.closed"), said);
    }

    @Test public void submenusLeadBackAndGuidesAreSaid() {
        role("buttons: [{label: A, buttons: [{label: B, text: [One, Two]}, {label: C, text: T}]}, {label: D, text: T}]");
        menus.click(player, npc, false);
        press(0);
        assertEquals(List.of("B", "C", "menu.back"), buttons());
        press(2);
        assertEquals(List.of("A", "D"), buttons());
        press(0);
        int open = windows.size();
        press(0);
        assertEquals(open, windows.size());
        assertEquals(List.of("Demo: One", "Demo: Two"), said);
    }

    @Test public void aSingleUsableButtonNeedsNoWindow() {
        role("buttons: [{label: A, action: shop.open, reply: Bye}, {label: B, action: shop.none}]");
        menus.click(player, npc, false);
        assertEquals(List.of("Demo: Bye"), said);
        role("buttons: [{label: A, text: [One, Two]}]");
        menus.click(player, npc, false);
        assertEquals("Demo: Two", said.getLast());
        assertTrue(windows.isEmpty());
        role("buttons: [{label: A, buttons: [{label: B, text: T}, {label: C, text: T}]}]");
        menus.click(player, npc, false);
        assertEquals("no way back to a level without a choice", List.of("B", "C"), buttons());
    }

    /** The click of a role with its own action: no window, one result at a time, and always an answer. */
    @Test public void aClickRunsTheActionAtOnce() {
        role("click: {action: shop.open, permission: demo.vip, reply: {done: 'Here, {player} - {amount}', closed: Shut}}");
        menus.click(player, npc, false);
        assertEquals(List.of("Demo: Shut"), said);
        when(player.hasPermission("demo.vip")).thenReturn(true);
        open.set(false); // available only hides buttons; the action itself says that it is closed
        ending = new CompletableFuture<>();
        var first = ending;
        menus.click(player, npc, false);
        menus.click(player, npc, false);
        assertEquals(1, ran.get());
        first.complete(Map.of("result", "done", "amount", "4"));
        assertEquals("Demo: Here, Ann - 4", said.getLast());
        ending = CompletableFuture.completedFuture(Map.of("result", "closed"));
        menus.click(player, npc, false);
        assertEquals(2, ran.get());
        assertEquals("Demo: Shut", said.getLast());
        ending = new CompletableFuture<>();
        menus.click(player, npc, false);
        now(Instant.parse("2026-12-25T12:00:10Z"));
        menus.click(player, npc, false);
        assertEquals("a result that never comes does not block for ever", 4, ran.get());
        role("click: {action: shop.none}");
        menus.forget(player.getUniqueId());
        menus.click(player, npc, false);
        assertEquals("Demo: reply.failed", said.getLast());
        assertTrue(windows.isEmpty());
    }

    /** An action that takes a while: the role says nothing until it is settled. */
    @Test public void theReplyWaitsForTheEndOfTheAction() {
        role("click: {action: shop.open, reply: Bye}");
        for (String end : new String[]{"used", null, "done"}) {
            ending = new CompletableFuture<>();
            menus.click(player, npc, false);
            assertTrue(said.isEmpty());
            ending.complete(end == null ? null : Map.of("result", end));
            if (end != null) assertEquals(end.equals("done") ? "Demo: Bye" : "Demo: reply.used", said.removeLast());
        }
        ending = new CompletableFuture<>();
        menus.click(player, npc, false);
        when(player.isOnline()).thenReturn(false);
        ending.complete(Map.of("result", "done"));
        assertTrue(said.isEmpty());
    }

    @Test public void answersAreCheckedAgain() {
        role("buttons: [{label: B, action: shop.open}, {label: Z, text: T}]");
        menus.click(player, npc, false);
        open.set(false);
        press(0);
        assertEquals(List.of("menu.unavailable"), said);
        open.set(true);

        menus.click(player, npc, false);
        when(player.distanceSquared((Entity) npc)).thenReturn(65.0);
        press(0);
        assertEquals("menu.far", said.getLast());
        when(player.distanceSquared((Entity) npc)).thenReturn(64.0);

        menus.click(player, npc, false);
        when(spawner.live("demo-1")).thenReturn(null);
        press(0);
        assertEquals("menu.expired", said.getLast());

        role("buttons: [{label: Other, action: shop.open}, {label: Z, text: T}]");
        press(0);
        assertEquals(0, ran.get());
    }

    @Test public void aPackChangedMeanwhileIsNotUsedWithItsOldButtons() {
        role("buttons: [{label: B, action: shop.open}, {label: Z, text: T}]");
        menus.click(player, npc, false);
        role("buttons: [{label: B, action: shop.open, permission: vip}, {label: Z, text: T}]");
        press(0);
        assertEquals(List.of("menu.unavailable"), said);
    }

    @Test public void oldAndForeignAnswersAreDropped() {
        role("buttons: [{label: B, action: shop.open}, {label: Z, text: T}]");
        menus.click(player, npc, false);
        menus.click(player, npc, false);
        answer(1, 0);
        assertEquals(0, ran.get());
        answer(2, 0);
        answer(2, 0);
        assertEquals(1, ran.get());
        menus.click(player, npc, false);
        menus.forget(player.getUniqueId());
        press(0);
        assertEquals(1, ran.get());

        var session = new MenuController.Session(7, "demo-1", 1000, List.of(new MenuController.Choice("B", "", List.of(), now -> { })));
        assertNull(session.answer(8, 0));
        assertNull(session.answer(7, 1));
        assertNull(session.answer(7, -1));
        assertNotNull(session.answer(7, 0));
        assertFalse(session.expired(999));
        assertTrue(session.expired(1000));
    }

    @Test public void clicksHalfASecondApartCount() {
        var clicks = new ClickListener(menus, (who, role) -> true, (who, role) -> false);
        UUID one = UUID.randomUUID();
        assertTrue(clicks.counts(one, 1000));
        assertFalse(clicks.counts(one, 1499));
        assertTrue(clicks.counts(UUID.randomUUID(), 1499));
        assertTrue(clicks.counts(one, 1500));
    }
}
