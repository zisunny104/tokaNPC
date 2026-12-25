package dev.toka.npc;

import cn.nukkit.Player;
import cn.nukkit.Server;
import cn.nukkit.plugin.Plugin;
import dev.toka.npc.menu.ActionRegistry;
import org.junit.Test;

import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

/** The public methods as other plugins use them. */
public class MainApiTest {
    private final ActionRegistry actions = new ActionRegistry(note -> fail(note.toString()));
    private final Plugin shop = mock(Plugin.class);

    /** The way another plugin calls: no class of tokaNPC on its side, only a lambda. */
    @Test public void theApiWorksByReflectionWithALambda() throws Exception {
        when(shop.getName()).thenReturn("shop");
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
            assertEquals("shop.vip", actions.conditions().getFirst().id());
            when(server.isPrimaryThread()).thenReturn(false);
            assertThrows(java.lang.reflect.InvocationTargetException.class, () -> register.invoke(null, call));
        } finally {
            set(null, "instance", null);
        }
    }

    private static void set(Main main, String name, Object value) throws ReflectiveOperationException {
        var field = Main.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(main, value);
    }
}
