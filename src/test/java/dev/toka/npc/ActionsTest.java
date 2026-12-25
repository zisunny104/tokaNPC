package dev.toka.npc;

import cn.nukkit.Player;
import cn.nukkit.Server;
import cn.nukkit.plugin.Plugin;
import org.junit.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiPredicate;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class ActionsTest {
    private final List<Note> warnings = new ArrayList<>();
    private final Actions actions = new Actions(warnings::add);
    private final Player player = mock(Player.class);
    private final Map<String, String> about = Map.of("npc.id", "demo-1");
    private final Plugin shop = plugin("shop"), other = plugin("other");

    private static Plugin plugin(String name) {
        Plugin plugin = mock(Plugin.class);
        when(plugin.getName()).thenReturn(name);
        return plugin;
    }

    private void register(Plugin owner, String id, BiPredicate<Player, Map<String, String>> available, BiPredicate<Player, Map<String, String>> run, String... required) {
        actions.register(new Actions.Action(owner, id, "Name", "Text", List.of(required), List.of("note"), available, run));
    }

    private static List<NpcPack.Button> buttons(String rows) { return NpcPackTest.parse(NpcPackTest.HEAD + "buttons: [" + rows + "]").buttons(); }

    private boolean usable(String row) { return actions.usable(buttons(row).getFirst(), player, about, Instant.parse("2026-12-25T12:00:00Z")); }

    @Test public void idsAreCheckedAndBelongToOnePlugin() {
        for (String id : List.of("open", "Shop.open", "s.open", "shop.o", "shop.open.now"))
            assertThrows(id, IllegalArgumentException.class, () -> register(shop, id, null, (p, a) -> true));
        register(shop, "shop.open", null, (p, a) -> true);
        assertThrows(IllegalStateException.class, () -> register(other, "shop.open", null, (p, a) -> true));
        register(plugin("shop"), "shop.open", null, (p, a) -> false);
        assertEquals(Actions.Outcome.REFUSED, actions.run(buttons("{label: L, action: shop.open}").getFirst(), player, about));
        actions.unregister(other, "shop.open");
        assertEquals(1, actions.actions().size());
        actions.unregister(shop, "shop.open");
        assertEquals(0, actions.actions().size());
    }

    @Test public void aDisabledPluginTakesItsOffersAway() {
        register(shop, "shop.open", null, (p, a) -> true);
        register(other, "other.open", null, (p, a) -> true);
        actions.register(new Actions.Condition(shop, "shop.vip", "", List.of(), (p, a) -> true));
        assertTrue(usable("{label: L, action: shop.open, require: [{id: shop.vip}]}"));
        actions.drop(shop);
        assertFalse(usable("{label: L, action: shop.open}"));
        assertFalse(usable("{label: L, text: T, require: [{id: shop.vip}]}"));
        assertTrue(usable("{label: L, action: other.open}"));
    }

    @Test public void buttonsShowOnlyWhenEverythingFits() {
        register(shop, "shop.stall", (p, a) -> !a.get("stall").equals("closed"), (p, a) -> true, "stall");
        assertTrue(usable("{label: L, action: shop.stall, args: {stall: one}}"));
        assertFalse(usable("{label: L, action: shop.stall, args: {stall: closed}}"));
        assertFalse(usable("{label: L, action: shop.stall}"));
        assertFalse(usable("{label: L, action: shop.none}"));
        assertTrue(usable("{label: L, text: T}"));
        assertFalse(usable("{label: L, text: T, later: x}"));
        assertFalse(usable("{label: L, text: T, permission: demo.vip}"));
        when(player.hasPermission("demo.vip")).thenReturn(true);
        assertTrue(usable("{label: L, text: T, permission: demo.vip}"));
        assertTrue(usable("{label: L, text: T, when: {times: ['12:00-13:00']}}"));
        assertFalse(usable("{label: L, text: T, when: {times: ['13:00-14:00']}}"));
        // A submenu shows while something in it does.
        assertFalse(usable("{label: L, buttons: [{label: M, action: shop.none}]}"));
        assertTrue(usable("{label: L, buttons: [{label: M, action: shop.none}, {label: N, text: T}]}"));
    }

    @Test public void conditionsNeedTheirArgumentsAndMustAllHold() {
        actions.register(new Actions.Condition(shop, "shop.level", "", List.of("min"), (p, a) -> Integer.parseInt(a.get("min")) <= 5));
        assertTrue(usable("{label: L, text: T, require: [{id: shop.level, args: {min: 5}}]}"));
        assertFalse(usable("{label: L, text: T, require: [{id: shop.level, args: {min: 5}}, {id: shop.level, args: {min: 6}}]}"));
        assertFalse(usable("{label: L, text: T, require: [{id: shop.level}]}"));
        assertFalse(usable("{label: L, text: T, require: [{id: shop.level, args: {min: x}}]}"));
        assertEquals(1, warnings.size());
    }

    @Test public void callbacksGetTheirArgumentsAndCannotChangeThem() {
        var seen = new AtomicReference<Map<String, String>>();
        register(shop, "shop.open", null, (p, a) -> { seen.set(a); return true; });
        assertEquals(Actions.Outcome.DONE, actions.run(buttons("{label: L, action: shop.open, args: {page: 2}}").getFirst(), player, about));
        assertEquals(Map.of("page", "2", "npc.id", "demo-1"), seen.get());
        assertThrows(UnsupportedOperationException.class, () -> seen.get().put("x", "y"));
    }

    @Test public void failingCallbacksEndHereAndAreLoggedOnce() {
        register(shop, "shop.open", null, (p, a) -> { throw new IllegalStateException("broken"); });
        register(shop, "shop.link", (p, a) -> { throw new NoSuchMethodError("gone"); }, (p, a) -> true);
        var open = buttons("{label: L, action: shop.open}").getFirst();
        for (int i = 0; i < 3; i++) {
            assertEquals(Actions.Outcome.FAILED, actions.run(open, player, about));
            assertFalse(usable("{label: L, action: shop.link}"));
        }
        assertEquals(2, warnings.size());
    }

    @Test public void theCheckNamesWhatIsWrong() {
        register(shop, "shop.stall", null, (p, a) -> true, "stall");
        actions.check(shop, "shop.stall", args -> args.get("stall").equals("one") ? null : "no such stall");
        assertThrows(IllegalStateException.class, () -> actions.check(other, "shop.stall", args -> null));
        var problems = actions.problems(buttons("{label: A, action: shop.stall, args: {stall: one}}, {label: B, action: shop.stall, args: {stall: two}},"
                + "{label: C, buttons: [{label: D, action: shop.stall}, {label: E, action: shop.none}]}, {label: F, action: shop.stall, args: {stall: one, sort: x}},"
                + "{label: G, text: T, require: [{id: shop.vip}], odd: 1}"));
        assertEquals("[2, 3.1, 3.2, 4, 5]", problems.keySet().toString());
        assertEquals("check.refused", problems.get("2").getFirst().key());
        assertEquals("check.missing", problems.get("3.1").getFirst().key());
        assertEquals("check.action", problems.get("3.2").getFirst().key());
        assertEquals("check.unknown", problems.get("4").getFirst().key());
        assertEquals(List.of("hidden.field", "check.condition"), problems.get("5").stream().map(Note::key).toList());
    }

    /** The way another plugin calls: no class of tokaNPC on its side, only a lambda. */
    @Test public void theApiWorksByReflectionWithALambda() throws Exception {
        Class<?> api = Class.forName("dev.toka.npc.Main");
        var register = api.getMethod("registerAction", Plugin.class, String.class, String.class, String.class,
                String[].class, String[].class, BiPredicate.class, BiPredicate.class);
        BiPredicate<Player, Map<String, String>> run = (p, args) -> true;
        Object[] call = {shop, "shop.open", "Open", "Opens", new String[0], new String[0], null, run};
        var early = assertThrows(java.lang.reflect.InvocationTargetException.class, () -> register.invoke(null, call));
        assertTrue(early.getCause() instanceof IllegalStateException);

        Main main = mock(Main.class);
        Server server = mock(Server.class);
        when(main.isEnabled()).thenReturn(true);
        when(main.getServer()).thenReturn(server);
        when(server.isPrimaryThread()).thenReturn(true);
        set(main, "registry", actions);
        set(null, "instance", main);
        try {
            register.invoke(null, call);
            assertEquals(List.of("shop.open"), api.getMethod("actions").invoke(null));
            api.getMethod("registerCondition", Plugin.class, String.class, String.class, String[].class, BiPredicate.class)
                    .invoke(null, shop, "shop.vip", "VIP", null, run);
            assertTrue(usable("{label: L, action: shop.open, require: [{id: shop.vip}]}"));
            when(server.isPrimaryThread()).thenReturn(false);
            assertThrows(java.lang.reflect.InvocationTargetException.class, () -> register.invoke(null, call));
        } finally {
            set(null, "instance", null);
        }
    }

    static void set(Main main, String name, Object value) throws ReflectiveOperationException {
        var field = Main.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(main, value);
    }
}
