package dev.toka.npc;

import cn.nukkit.Player;
import cn.nukkit.entity.Entity;
import cn.nukkit.event.player.PlayerFormRespondedEvent;
import cn.nukkit.form.window.FormWindowSimple;
import cn.nukkit.level.Level;
import cn.nukkit.plugin.Plugin;
import org.junit.Before;
import org.junit.Test;

import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

public class MenusTest {
    private final Main main = mock(Main.class);
    private final Spawner spawner = mock(Spawner.class);
    private final Actions actions = new Actions(note -> fail(note.toString()));
    private final Player player = mock(Player.class);
    private final Level level = mock(Level.class);
    private final List<FormWindowSimple> windows = new ArrayList<>();
    private final List<String> said = new ArrayList<>();
    private final AtomicInteger ran = new AtomicInteger();
    private final AtomicReference<Boolean> open = new AtomicReference<>(true);
    private final Menus menus = new Menus(main);
    private NpcBody body;

    @Before public void people() {
        when(main.registry()).thenReturn(actions);
        when(main.spawner()).thenReturn(spawner);
        when(main.settings()).thenReturn(new Main.Settings(ZoneOffset.UTC, 100, 5, 8));
        when(main.text(anyString(), any(Object[].class))).thenAnswer(call -> call.getArgument(0));
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.isOnline()).thenReturn(true);
        when(player.isAlive()).thenReturn(true);
        when(player.hasPermission(Main.USE)).thenReturn(true);
        when(player.getLevel()).thenReturn(level);
        when(player.showFormWindow(any())).thenAnswer(call -> { windows.add(call.getArgument(0)); return windows.size(); });
        doAnswer(call -> said.add(call.getArgument(0))).when(player).sendMessage(anyString());
        Plugin shop = mock(Plugin.class);
        when(shop.getName()).thenReturn("shop");
        actions.register(new Actions.Action(shop, "shop.open", "", "", List.of(), List.of(), (p, a) -> open.get(), (p, a) -> { ran.incrementAndGet(); return true; }));
    }

    private void role(String more) {
        var pack = NpcPackTest.parse(NpcPackTest.HEAD + more);
        CreatureNpc entity = mock(CreatureNpc.class);
        when(entity.entity()).thenReturn(entity);
        when(entity.getLevel()).thenReturn(level);
        when(entity.role()).thenReturn(new NpcBody.Role("demo-1", pack, null, pack.name(), ""));
        body = entity;
        when(spawner.live("demo-1")).thenReturn(body);
    }

    private List<String> buttons() { return windows.getLast().getButtons().stream().map(button -> button.getText()).toList(); }

    private void press(int button) { answer(windows.size(), button); }

    private void answer(int form, int button) {
        var window = windows.get(form - 1);
        window.setResponse(String.valueOf(button));
        menus.handle(new PlayerFormRespondedEvent(player, form, window));
    }

    @Test public void onlyUsableButtonsAreShownAndRun() {
        role("greeting: Hi\nbuttons: [{label: A, action: shop.none}, {label: B, action: shop.open, reply: Bye}, {label: C, text: T, permission: demo.no}]");
        menus.open(player, body);
        assertEquals("Hi", windows.getLast().getContent());
        assertEquals(List.of("B"), buttons());
        press(0);
        assertEquals(1, ran.get());
        assertEquals(List.of("menu.say"), said);
    }

    @Test public void withoutUsableButtonsOnlyTheGreetingIsSaid() {
        role("greeting: Meow\nbuttons: [{label: A, action: shop.none}]");
        menus.open(player, body);
        assertTrue(windows.isEmpty());
        assertEquals(List.of("menu.say"), said);
    }

    @Test public void guidesHavePagesAndSubmenusLeadBack() {
        role("buttons: [{label: A, buttons: [{label: B, text: [One, Two, Three]}]}]");
        menus.open(player, body);
        press(0);
        assertEquals(List.of("B", "menu.back"), buttons());
        press(0);
        assertEquals("One", windows.getLast().getContent());
        assertEquals(List.of("menu.next", "menu.back"), buttons());
        press(0);
        assertEquals(List.of("menu.next", "menu.previous", "menu.back"), buttons());
        press(0);
        assertEquals("Three", windows.getLast().getContent());
        press(0);
        assertEquals("Two", windows.getLast().getContent());
        press(2);
        assertEquals(List.of("B", "menu.back"), buttons());
        press(1);
        assertEquals(List.of("A"), buttons());
    }

    @Test public void answersAreCheckedAgain() {
        role("buttons: [{label: B, action: shop.open}]");
        menus.open(player, body);
        open.set(false);
        press(0);
        assertEquals(List.of("menu.unavailable"), said);
        open.set(true);

        menus.open(player, body);
        when(player.distanceSquared((Entity) body)).thenReturn(65.0);
        press(0);
        assertEquals("menu.far", said.getLast());
        when(player.distanceSquared((Entity) body)).thenReturn(64.0);

        menus.open(player, body);
        when(spawner.live("demo-1")).thenReturn(null);
        press(0);
        assertEquals("menu.expired", said.getLast());

        role("buttons: [{label: Other, action: shop.open}]");
        press(0);
        assertEquals(0, ran.get());
    }

    @Test public void aPackChangedMeanwhileIsNotUsedWithItsOldButtons() {
        role("buttons: [{label: B, action: shop.open}]");
        menus.open(player, body);
        role("buttons: [{label: B, action: shop.open, permission: vip}]");
        press(0);
        assertEquals(List.of("menu.unavailable"), said);
    }

    @Test public void oldAndForeignAnswersAreDropped() {
        role("buttons: [{label: B, action: shop.open}]");
        menus.open(player, body);
        menus.open(player, body);
        answer(1, 0);
        assertEquals(0, ran.get());
        answer(2, 0);
        answer(2, 0);
        assertEquals(1, ran.get());
        menus.open(player, body);
        menus.forget(player.getUniqueId());
        press(0);
        assertEquals(1, ran.get());

        var session = new Menus.Session(7, "demo-1", 1000, List.of(new Menus.Choice("B", "", List.of(), now -> { })));
        assertNull(session.answer(8, 0));
        assertNull(session.answer(7, 1));
        assertNull(session.answer(7, -1));
        assertNotNull(session.answer(7, 0));
        assertFalse(session.expired(999));
        assertTrue(session.expired(1000));
    }

    @Test public void clicksHalfASecondApartCount() {
        var clicks = new Clicks(main);
        UUID one = UUID.randomUUID();
        assertTrue(clicks.counts(one, 1000));
        assertFalse(clicks.counts(one, 1499));
        assertTrue(clicks.counts(UUID.randomUUID(), 1499));
        assertTrue(clicks.counts(one, 1500));
    }
}
