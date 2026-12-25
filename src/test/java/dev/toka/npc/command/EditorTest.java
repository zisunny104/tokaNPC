package dev.toka.npc.command;

import cn.nukkit.Player;
import cn.nukkit.event.player.PlayerFormRespondedEvent;
import cn.nukkit.form.window.FormWindow;
import dev.toka.npc.pack.PackRegistry;
import dev.toka.npc.place.PlacementStore;
import dev.toka.npc.util.Permissions;
import dev.toka.npc.util.Texts;
import org.junit.Test;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

public class EditorTest {
    private final NpcCommand command = mock(NpcCommand.class);
    private final PlacementStore placements = mock(PlacementStore.class);
    private final Editor editor = new Editor(command, mock(Texts.class), mock(PackRegistry.class), placements);
    private final Player player = mock(Player.class);

    public EditorTest() {
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(placements.all()).thenReturn(List.of());
    }

    @Test public void onlyAdministratorsGetAWindow() {
        editor.list(player);
        verify(player, never()).showFormWindow(any(FormWindow.class));
    }

    @Test public void anAnswerWithoutThePermissionDoesNothing() {
        when(player.hasPermission(Permissions.ADMIN)).thenReturn(true);
        when(player.showFormWindow(any(FormWindow.class))).thenReturn(7);
        editor.list(player);
        when(player.hasPermission(Permissions.ADMIN)).thenReturn(false);
        var event = mock(PlayerFormRespondedEvent.class);
        when(event.getPlayer()).thenReturn(player);
        when(event.getFormID()).thenReturn(7);
        when(event.getResponse()).thenReturn(mock(cn.nukkit.form.response.FormResponseSimple.class));
        editor.onForm(event);
        verify(player, times(1)).showFormWindow(any(FormWindow.class));
        verifyNoInteractions(command);
    }
}
