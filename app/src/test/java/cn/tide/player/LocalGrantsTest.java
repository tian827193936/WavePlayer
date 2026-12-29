package cn.tide.player;

import android.content.ContentResolver;
import android.content.Intent;
import android.net.Uri;
import android.os.Looper;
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
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class LocalGrantsTest {
    private final Uri uri = Uri.parse("content://music/42");
    private final MediaItem track = Track.create(uri.toString(), "海岸");
    private ServiceController<PlaybackService> service;
    private ContentResolver resolver;
    private Player player;

    @Before public void queueLocalTrack() {
        service = Robolectric.buildService(PlaybackService.class).create();
        resolver = service.get().getContentResolver();
        resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        player = service.get().onGetSession(null).getPlayer();
        player.setMediaItem(track);
        assertTrue(hasReadGrant());
    }

    @After public void close() { service.destroy(); }

    private boolean hasReadGrant() {
        shadowOf(Looper.getMainLooper()).idle();
        return resolver.getPersistedUriPermissions().stream()
                .anyMatch(grant -> grant.isReadPermission() && uri.equals(grant.getUri()));
    }

    @Test public void keepsGrantUntilLastLibraryReferenceIsRemoved() {
        MusicLibrary library = MusicLibrary.get(service.get());
        library.toggleFavorite(track);
        player.removeMediaItem(0);
        assertTrue(hasReadGrant());

        library.recordPlay(track);
        library.toggleFavorite(track);
        assertTrue(hasReadGrant());

        library.createPlaylist("通勤");
        library.createPlaylist("晚安");
        library.addToPlaylist("通勤", track);
        library.addToPlaylist("晚安", track);
        library.clearHistory();
        assertTrue(hasReadGrant());
        library.deletePlaylist("通勤");
        assertTrue(hasReadGrant());
        library.removeFromPlaylist("晚安", track.mediaId);
        assertFalse(hasReadGrant());
    }

    @Test public void removingQueueOnlyTrackReleasesGrant() {
        player.removeMediaItem(0);
        assertFalse(hasReadGrant());
    }
}
