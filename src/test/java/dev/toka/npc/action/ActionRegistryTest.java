package dev.toka.npc.action;

import cn.nukkit.Player;
import cn.nukkit.Server;
import cn.nukkit.plugin.Plugin;
import dev.toka.npc.pack.NpcPack;
import dev.toka.npc.pack.NpcPackTest;
import dev.toka.npc.util.Note;
import org.junit.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class ActionRegistryTest {
    private final List<Note> warnings = new ArrayList<>();
    private final ActionRegistry actions = new ActionRegistry(warnings::add, Runnable::run);
    private final Player player = mock(Player.class);
    private final Map<String, String> about = Map.of("npc.id", "demo-1");
    private final Plugin shop = plugin("shop"), other = plugin("other");

    private static Plugin plugin(String name) {
        Plugin plugin = mock(Plugin.class);
        when(plugin.getName()).thenReturn(name);
        return plugin;
    }

    private void register(Plugin owner, String id, BiPredicate<Player, Map<String, String>> available, BiFunction<Player, Map<String, String>, CompletionStage<Map<String, String>>> run, String... required) {
        actions.register(new ActionRegistry.Action(owner, id, "Name", "Text", List.of(required), List.of("note"), available, run));
    }

    private static CompletionStage<Map<String, String>> done(boolean worked) { return CompletableFuture.completedFuture(Map.of("result", worked ? "done" : "used")); }

    /** The codes; "-" for nothing to say. */
    private List<String> run(String row) {
        var out = new ArrayList<String>();
        actions.run(buttons(row).getFirst(), player, about, result -> out.add(result == null ? "-" : result.code()));
        return out;
    }

    private static List<NpcPack.Button> buttons(String rows) { return NpcPackTest.parse(NpcPackTest.HEAD + "buttons: [" + rows + "]").buttons(); }

    private boolean usable(String row) { return actions.usable(buttons(row).getFirst(), player, about, Instant.parse("2026-12-25T12:00:00Z")); }

    @Test public void aReactionThatCanNeverHappenIsFound() {
        actions.register(new ActionRegistry.Condition(shop, "shop.vip", "", List.of("level"), List.of(), (p, a) -> true));
        var reactions = NpcPackTest.parse(NpcPackTest.HEAD + "reactions:\n  - {on: near}\n  - {on: near, say: a, require: [{id: quest.done}]}\n"
                + "  - {on: near, say: a, require: [{id: shop.vip}]}\n  - {on: near, say: a, require: [{id: shop.vip, args: {level: 1}}]}\n").reactions();
        assertEquals(List.of(List.of("check.condition"), List.of("check.missing"), List.of()),
                reactions.stream().map(one -> actions.problems(one).stream().map(Note::key).toList()).toList());
        // The one that cannot be read is left out, and the others keep their numbers of the file.
        assertEquals(List.of(2, 3, 4), reactions.stream().map(NpcPack.Reaction::row).toList());
    }

    @Test public void idsAreCheckedAndBelongToOnePlugin() {
        for (String id : List.of("open", "Shop.open", "s.open", "shop.o", "shop.open.now"))
            assertThrows(id, IllegalArgumentException.class, () -> register(shop, id, null, (p, a) -> done(true)));
        register(shop, "shop.open", null, (p, a) -> done(true));
        assertThrows(IllegalStateException.class, () -> register(other, "shop.open", null, (p, a) -> done(true)));
        register(plugin("shop"), "shop.open", null, (p, a) -> done(false));
        assertEquals(List.of("used"), run("{label: L, action: shop.open}"));
        actions.unregister(other, "shop.open");
        assertEquals(1, actions.actions().size());
        actions.unregister(shop, "shop.open");
        assertEquals(0, actions.actions().size());
    }

    @Test public void aDisabledPluginTakesItsOffersAway() {
        register(shop, "shop.open", null, (p, a) -> done(true));
        register(other, "other.open", null, (p, a) -> done(true));
        actions.register(new ActionRegistry.Condition(shop, "shop.vip", "", List.of(), List.of(), (p, a) -> true));
        assertTrue(usable("{label: L, action: shop.open, require: [{id: shop.vip}]}"));
        actions.drop(shop);
        assertFalse(usable("{label: L, action: shop.open}"));
        assertFalse(usable("{label: L, text: T, require: [{id: shop.vip}]}"));
        assertTrue(usable("{label: L, action: other.open}"));
    }

    @Test public void buttonsShowOnlyWhenEverythingFits() {
        register(shop, "shop.stall", (p, a) -> !a.get("stall").equals("closed"), (p, a) -> done(true), "stall");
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
        actions.register(new ActionRegistry.Condition(shop, "shop.level", "", List.of("min"), List.of("max"), (p, a) -> Integer.parseInt(a.get("min")) <= 5));
        assertTrue(usable("{label: L, text: T, require: [{id: shop.level, args: {min: 5}}]}"));
        assertFalse(usable("{label: L, text: T, require: [{id: shop.level, args: {min: 5}}, {id: shop.level, args: {min: 6}}]}"));
        assertFalse(usable("{label: L, text: T, require: [{id: shop.level}]}"));
        assertTrue(usable("{label: L, text: T, require: [{id: shop.level, args: {min: 5, max: 9}}]}"));
        // A misspelled limit must not open the button to everybody.
        assertFalse(usable("{label: L, text: T, require: [{id: shop.level, args: {min: 5, mxa: 9}}]}"));
        assertFalse(usable("{label: L, text: T, require: [{id: shop.level, args: {min: x}}]}"));
        assertEquals(1, warnings.size());
    }

    @Test public void callbacksGetTheirArgumentsAndCannotChangeThem() {
        var seen = new AtomicReference<Map<String, String>>();
        register(shop, "shop.open", null, (p, a) -> { seen.set(a); return done(true); });
        assertEquals(List.of("done"), run("{label: L, action: shop.open, args: {page: 2}}"));
        assertEquals(Map.of("page", "2", "npc.id", "demo-1"), seen.get());
        assertThrows(UnsupportedOperationException.class, () -> seen.get().put("x", "y"));
    }

    @Test public void failingCallbacksEndHereAndAreLoggedOnce() {
        register(shop, "shop.open", null, (p, a) -> { throw new IllegalStateException("broken"); });
        register(shop, "shop.link", (p, a) -> { throw new NoSuchMethodError("gone"); }, (p, a) -> done(true));
        for (int i = 0; i < 3; i++) {
            assertEquals(List.of("failed"), run("{label: L, action: shop.open}"));
            assertFalse(usable("{label: L, action: shop.link}"));
        }
        assertEquals(2, warnings.size());
    }

    @Test public void theOutcomeComesWhenTheActionEnds() {
        var ending = new AtomicReference<CompletableFuture<Map<String, String>>>();
        register(shop, "shop.pay", null, (p, a) -> { ending.set(new CompletableFuture<>()); return ending.get(); });
        String pay = "{label: L, action: shop.pay}";
        var paid = run(pay);
        assertTrue(paid.isEmpty());
        ending.get().complete(Map.of("result", "done"));
        assertEquals(List.of("done"), paid);
        var dropped = run(pay);
        ending.get().complete(null);
        assertEquals(List.of("-"), dropped);
        assertTrue(warnings.isEmpty());
        var broken = run(pay);
        ending.get().completeExceptionally(new IllegalStateException("no money left"));
        assertEquals(List.of("failed"), broken);
        assertEquals(1, warnings.size());
        register(shop, "shop.pay", null, (p, a) -> null);
        assertEquals(List.of("failed"), run(pay));
    }

    @Test public void theDataComesWithTheCode() {
        var data = new java.util.HashMap<String, String>();
        data.put("result", "used");
        data.put("next", "soon");
        data.put("left", null);
        register(shop, "shop.open", null, (p, a) -> CompletableFuture.completedFuture(data), "page");
        var out = new ArrayList<ActionRegistry.Result>();
        actions.run(buttons("{label: L, action: shop.open, args: {page: 1}}").getFirst(), player, about, out::add);
        assertEquals(List.of(new ActionRegistry.Result("used", Map.of("next", "soon"))), out);
        assertEquals("never without an argument it needs", List.of("failed"), run("{label: L, action: shop.open}"));
    }

    /** What a caller by reflection can get wrong: the compiler does not see it. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    @Test public void aWrongResultTypeIsAFailure() {
        register(shop, "shop.old", null, (BiFunction) (p, a) -> true);
        assertEquals(List.of("failed"), run("{label: L, action: shop.old}"));
        register(shop, "shop.old", null, (BiFunction) (p, a) -> CompletableFuture.completedFuture(true));
        assertEquals(List.of("failed"), run("{label: L, action: shop.old}"));
    }

    @Test public void resultsAreHandledOnTheServerThread() {
        var tasks = new ArrayList<Runnable>();
        var registry = new ActionRegistry(warnings::add, tasks::add);
        registry.register(new ActionRegistry.Action(shop, "shop.open", "", "", List.of(), List.of(), null, (p, a) -> done(true)));
        var out = new ArrayList<ActionRegistry.Result>();
        registry.run(buttons("{label: L, action: shop.open}").getFirst(), player, about, out::add);
        assertTrue(out.isEmpty());
        tasks.getFirst().run();
        assertEquals("done", out.getFirst().code());
    }

    @Test public void theCheckNamesWhatIsWrong() {
        register(shop, "shop.stall", null, (p, a) -> done(true), "stall");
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
}
