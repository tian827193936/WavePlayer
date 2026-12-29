package cn.tide.player;

import androidx.media3.common.FlagSet;
import androidx.media3.common.ForwardingPlayer;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import static androidx.media3.common.Player.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public class PlaybackHistoryTest {
    private ServiceController<PlaybackService> service;
    private MusicLibrary library;
    private MediaItem first;

    @Before public void open() {
        service = Robolectric.buildService(PlaybackService.class).create();
        library = MusicLibrary.get(service.get());
        first = service.get().onGetSession(null).getPlayer().getCurrentMediaItem();
    }

    @After public void close() { service.destroy(); }

    // Deliver Media3 states without starting a decoder or fetching any audio.
    private void dispatch(MediaItem item, @Player.State int state, boolean requested, @Player.Event int event) {
        Player player = new ForwardingPlayer(service.get().onGetSession(null).getPlayer()) {
            @Override public MediaItem getCurrentMediaItem() { return item; }
            @Override public int getPlaybackState() { return state; }
            @Override public boolean getPlayWhenReady() { return requested; }
            @Override public boolean isPlaying() { return requested && state == STATE_READY; }
        };
        service.get().onEvents(player, new Player.Events(new FlagSet.Builder().add(event).build()));
    }

    @Test public void restorePrepareAndFailedPlaybackDoNotCount() {
        assertNotNull(first);
        assertTrue(library.history().isEmpty());
        dispatch(first, STATE_READY, false, EVENT_PLAYBACK_STATE_CHANGED);
        dispatch(first, STATE_BUFFERING, true, EVENT_PLAYBACK_STATE_CHANGED);
        dispatch(first, STATE_IDLE, true, EVENT_PLAYER_ERROR);
        assertTrue(library.history().isEmpty());
    }

    @Test public void gaplessTransitionRecordsNextTrackWhileStillPlaying() {
        dispatch(first, STATE_READY, true, EVENT_IS_PLAYING_CHANGED);
        MediaItem next = Track.create("content://music/2", "下一首");
        dispatch(next, STATE_READY, true, EVENT_MEDIA_ITEM_TRANSITION);
        assertEquals(2, library.history().size());
        assertEquals(next.mediaId, library.history().get(0).mediaId);
        assertEquals(first.mediaId, library.history().get(1).mediaId);
    }

    @Test public void clearingDuringPlaybackSurvivesSeekingAndRebufferingUntilNewPlay() {
        dispatch(first, STATE_READY, true, EVENT_IS_PLAYING_CHANGED);
        library.clearHistory();
        dispatch(first, STATE_READY, true, EVENT_POSITION_DISCONTINUITY);
        dispatch(first, STATE_BUFFERING, true, EVENT_IS_PLAYING_CHANGED);
        dispatch(first, STATE_READY, true, EVENT_IS_PLAYING_CHANGED);
        dispatch(first, STATE_READY, false, EVENT_IS_PLAYING_CHANGED);
        assertTrue(library.history().isEmpty());
        dispatch(first, STATE_READY, true, EVENT_IS_PLAYING_CHANGED);
        assertEquals(1, library.history().size());
        assertEquals(first.mediaId, library.history().get(0).mediaId);
    }
}
