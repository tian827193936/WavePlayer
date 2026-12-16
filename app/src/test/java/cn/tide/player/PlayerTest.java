package cn.tide.player;

import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.widget.EditText;
import android.widget.FrameLayout;
import androidx.media3.common.Player;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PlayerTest {
    private ServiceController<PlaybackService> bindPlayback() {
        var service = Robolectric.buildService(PlaybackService.class).create();
        var name = new ComponentName(service.get(), PlaybackService.class);
        Intent intent = new Intent("androidx.media3.session.MediaSessionService").setComponent(name);
        shadowOf(RuntimeEnvironment.getApplication()).setComponentNameAndServiceForBindService(
                name, service.get().onBind(intent));
        return service;
    }

    @Test public void acceptsAudioStreamsAndRejectsNonWebUris() {
        assertTrue(Track.validLink("https://example.org/歌曲.m3u8?x=1&t=2"));
        assertTrue(Track.validLink("http://127.0.0.1:8000/radio"));
        assertFalse(Track.validLink("file:///music.mp3"));
        assertFalse(Track.validLink("https://"));
        assertFalse(Track.validLink("http://a:b@example.org/track"));
        assertFalse(Track.validLink("https://a.example:70000"));
    }

    @Test public void musicPickerAllowsMultipleAudioDocuments() {
        var service = bindPlayback();
        try (var screen = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = screen.get();
            activity.findViewById(R.id.local).performClick();
            Intent intent = shadowOf(activity).getNextStartedActivityForResult().intent;
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, intent.getAction());
            assertEquals("audio/*", intent.getType());
            assertTrue(intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false));
        } finally { service.destroy(); }
    }

    @Test public void invalidLinkKeepsInputOpen() {
        var service = bindPlayback();
        try (var screen = Robolectric.buildActivity(MainActivity.class).setup()) {
            screen.get().findViewById(R.id.network).performClick();
            AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
            FrameLayout frame = (FrameLayout) shadowOf(dialog).getView();
            EditText input = (EditText) frame.getChildAt(0);
            input.setText("javascript:abc");
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            assertTrue(dialog.isShowing());
            assertNotNull(input.getError());
        } finally { service.destroy(); }
    }

    @Test public void mixedQueueAndSelectionSurviveServiceRestart() {
        var first = Robolectric.buildService(PlaybackService.class).create();
        Player player = first.get().onGetSession(null).getPlayer();
        assertEquals(Track.DEMO, player.getCurrentMediaItem().mediaId);
        player.addMediaItem(Track.create("content://music/12", "本地"));
        player.addMediaItem(Track.create("https://example.org/live.m3u8", "网络"));
        player.seekTo(2, 2300L);
        player.setRepeatMode(Player.REPEAT_MODE_ONE);
        first.destroy();
        var second = Robolectric.buildService(PlaybackService.class).create();
        player = second.get().onGetSession(null).getPlayer();
        assertEquals(3, player.getMediaItemCount());
        assertEquals("content://music/12", player.getMediaItemAt(1).mediaId);
        assertEquals("网络", player.getCurrentMediaItem().mediaMetadata.title);
        assertEquals(2300, player.getCurrentPosition());
        assertEquals(Player.REPEAT_MODE_ONE, player.getRepeatMode());
        assertFalse(player.getPlayWhenReady());
        second.destroy();
    }
}
