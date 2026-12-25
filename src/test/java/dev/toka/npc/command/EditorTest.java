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

    /** The administrator clicks a button of a window whose placement somebody removed meanwhile. */
    @Test public void aPlacementRemovedMeanwhileIsNotFound() {
        when(player.hasPermission(Permissions.ADMIN)).thenReturn(true);
        when(player.showFormWindow(any(FormWindow.class))).thenReturn(7);
        var one = mock(dev.toka.npc.place.Placement.class);
        for (int button : new int[]{3, 4, 5}) {
            when(placements.get("baker-1")).thenReturn(one);
            editor.edit(player, "baker-1");
            when(placements.get("baker-1")).thenReturn(null);
            var response = mock(cn.nukkit.form.response.FormResponseSimple.class);
            when(response.getClickedButtonId()).thenReturn(button);
            var window = mock(cn.nukkit.form.window.FormWindowSimple.class);
            when(window.getResponse()).thenReturn(response);
            var event = mock(PlayerFormRespondedEvent.class);
            when(event.getPlayer()).thenReturn(player);
            when(event.getFormID()).thenReturn(7);
            when(event.getWindow()).thenReturn(window);
            when(event.getResponse()).thenReturn(response);
            editor.onForm(event);
        }
        verify(command, times(3)).execute(player, "npc", new String[]{"info", "baker-1"});
    }

    /** The role looks at where the player stands, wherever the player looks, and moving asks first. */
    @Test public void facesThePositionOfThePlayerAndAsksBeforeMoving() {
        when(player.hasPermission(Permissions.ADMIN)).thenReturn(true);
        when(player.showFormWindow(any(FormWindow.class))).thenReturn(7);
        var level = mock(cn.nukkit.level.Level.class);
        when(level.getFolderName()).thenReturn("world");
        when(player.getLevel()).thenReturn(level);
        var one = mock(dev.toka.npc.place.Placement.class);
        when(one.world()).thenReturn("world");
        when(placements.get("baker-1")).thenReturn(one);
        player.x = -5;
        player.yaw = 200;
        press(1);
        verify(command).execute(player, "npc", new String[]{"turn", "baker-1", "90"});
        press(0);
        verifyNoMoreInteractions(command);
        verify(player).showFormWindow(any(cn.nukkit.form.window.FormWindowModal.class));
    }

    private void press(int button) {
        editor.edit(player, "baker-1");
        var response = mock(cn.nukkit.form.response.FormResponseSimple.class);
        when(response.getClickedButtonId()).thenReturn(button);
        var window = mock(cn.nukkit.form.window.FormWindowSimple.class);
        when(window.getResponse()).thenReturn(response);
        var event = mock(PlayerFormRespondedEvent.class);
        when(event.getPlayer()).thenReturn(player);
        when(event.getFormID()).thenReturn(7);
        when(event.getWindow()).thenReturn(window);
        when(event.getResponse()).thenReturn(response);
        editor.onForm(event);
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
