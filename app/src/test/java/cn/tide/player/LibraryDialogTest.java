package cn.tide.player;

import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Looper;
import android.view.View;
import android.widget.*;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import static org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class LibraryDialogTest {
    private ServiceController<PlaybackService> service;
    private ActivityController<MainActivity> screen;
    private MainActivity activity;
    private MusicLibrary library;
    private Player player;
    private LibraryDialog dialog;
    private final MediaItem local = Track.create("content://library/42", "Summer 海岸");
    private final MediaItem part = Track.create("bili://video/BV1234567890/2", "归途");

    @Before public void open() {
        service = Robolectric.buildService(PlaybackService.class).create();
        var name = new ComponentName(service.get(), PlaybackService.class);
        var intent = new Intent("androidx.media3.session.MediaSessionService").setComponent(name);
        shadowOf(RuntimeEnvironment.getApplication()).setComponentNameAndServiceForBindService(
                name, service.get().onBind(intent));
        player = service.get().onGetSession(null).getPlayer();
        screen = Robolectric.buildActivity(MainActivity.class).setup();
        activity = screen.get();
        library = MusicLibrary.get(activity);
        idle();
    }

    @After public void close() {
        if (dialog != null) dialog.dismiss();
        screen.close();
        service.destroy();
    }

    private void idle() { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100)); }

    private void browse(int id) {
        activity.findViewById(id).performClick();
        dialog = (LibraryDialog) ShadowDialog.getLatestDialog();
        assertTrue(dialog.isShowing());
    }

    private void filter(String text) { ((EditText) dialog.findViewById(R.id.query)).setText(text); }
    private ListView results() { return dialog.findViewById(R.id.results); }
    private void select(int index) { results().performItemClick(null, index, index); }

    @Test public void favoritesAndLibrarySearchReflectAllSourcesAndDeduplicate() {
        activity.findViewById(R.id.favorite).performClick();
        assertTrue(library.isFavorite(Track.DEMO));
        library.toggleFavorite(local);
        library.createPlaylist("夜航");
        library.addToPlaylist("夜航", List.of(local, part));
        library.recordPlay(part);
        browse(R.id.library);
        assertEquals(activity.getString(R.string.song_count, 3),
                ((TextView) dialog.findViewById(R.id.summary)).getText().toString());
        filter("  SUMMER  ");
        assertEquals(local, results().getItemAtPosition(0));
        filter("bv1234567890");
        assertEquals(part, results().getItemAtPosition(0));
        filter("B站");
        assertEquals(part, results().getItemAtPosition(0));
        filter("本地");
        assertEquals(local, results().getItemAtPosition(0));
        filter("不存在");
        assertEquals(View.VISIBLE, dialog.findViewById(R.id.empty).getVisibility());
        filter("夜航");
        select(0);
        assertEquals(local, results().getItemAtPosition(0));
        dialog.onBackPressed();
        assertEquals("夜航", results().getItemAtPosition(0));
        dialog.findViewById(R.id.favorites).performClick();
        assertEquals(local, results().getItemAtPosition(0));
        results().getAdapter().getView(1, null, results()).findViewById(R.id.heart).performClick();
        assertFalse(library.isFavorite(Track.DEMO));
        assertEquals(activity.getString(R.string.favorite), activity.findViewById(R.id.favorite).getContentDescription());
    }

    @Test public void addingAndRemovingSongsInAPlaylistDoesNotEditTheQueue() {
        library.createPlaylist("自选");
        browse(R.id.library);
        dialog.findViewById(R.id.playlists).performClick();
        select(0);
        dialog.findViewById(R.id.addTracks).performClick();
        select(0);
        select(0);
        assertEquals(1, library.tracks("自选").size());
        dialog.onBackPressed();
        results().getAdapter().getView(0, null, results()).findViewById(R.id.options).performClick();
        shadowOf(getLatestAlertDialog()).clickOnItem(1);
        assertTrue(library.tracks("自选").isEmpty());
        assertEquals(1, player.getMediaItemCount());
        assertEquals(Track.DEMO, player.getCurrentMediaItem().mediaId);
    }

    @Test public void localQueryCanBeReusedWithoutSendingItAutomatically() {
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        dialog = new LibraryDialog(activity, player, false, (term, page) -> {
            calls.incrementAndGet();
            return List.of();
        }, result -> fail());
        dialog.show();
        filter("海风");
        dialog.findViewById(R.id.bili).performClick();
        idle();
        assertEquals("海风", ((EditText) dialog.findViewById(R.id.query)).getText().toString());
        assertEquals(0, calls.get());
    }

    @Test public void selectingFilteredResultRemovesCorrectQueueItemAndKeepsSavedCopies() {
        player.addMediaItem(local);
        player.addMediaItem(part);
        library.toggleFavorite(part);
        idle();
        browse(R.id.queue);
        filter("归途");
        results().getAdapter().getView(0, null, results()).findViewById(R.id.options).performClick();
        shadowOf(getLatestAlertDialog()).clickOnItem(1);
        idle();
        assertEquals(2, player.getMediaItemCount());
        assertEquals(local.mediaId, player.getMediaItemAt(1).mediaId);
        assertTrue(library.isFavorite(part.mediaId));
    }

    @Test public void historyNeedsConfirmationAndPlaylistPlaybackKeepsOtherQueuedTracks() {
        library.recordPlay(local);
        library.createPlaylist("通勤");
        library.addToPlaylist("通勤", List.of(player.getCurrentMediaItem(), local));
        player.addMediaItem(part);
        idle();
        browse(R.id.library);
        dialog.findViewById(R.id.history).performClick();
        dialog.findViewById(R.id.manage).performClick();
        getLatestAlertDialog().cancel();
        assertEquals(List.of(local), library.history());
        dialog.findViewById(R.id.manage).performClick();
        getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        idle();
        assertTrue(library.history().isEmpty());
        dialog.findViewById(R.id.playlists).performClick();
        select(0);
        dialog.findViewById(R.id.playAll).performClick();
        idle();
        assertFalse(dialog.isShowing());
        assertEquals(3, player.getMediaItemCount());
        assertEquals(Track.DEMO, player.getCurrentMediaItem().mediaId);
        assertEquals(local.mediaId, player.getMediaItemAt(1).mediaId);
        assertEquals(part.mediaId, player.getMediaItemAt(2).mediaId);
        assertTrue(player.getPlayWhenReady());
    }

    @Test public void searchPreviewAndAddOnlySelectedPartsToANewPlaylist() throws Exception {
        var video = new Bilibili.Video("BV1234567890", "海边合辑", "测试", "12:00");
        MediaItem first = Track.create("bili://video/BV1234567890/1", "出发");
        dialog = new LibraryDialog(activity, player, false, (term, page) -> {
            assertEquals("海边", term);
            assertEquals(1, page);
            return List.of(video);
        }, selected -> {
            assertSame(video, selected);
            PlaylistDialogs.preview(activity, List.of(first, part), selected.title, items -> fail());
        });
        dialog.show();
        dialog.findViewById(R.id.bili).performClick();
        filter("海边");
        dialog.findViewById(R.id.submit).performClick();
        awaitVisible(R.id.results);
        select(0);
        AlertDialog preview = getLatestAlertDialog();
        shadowOf(preview).clickOnItem(0);
        preview.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
        shadowOf(getLatestAlertDialog()).clickOnItem(0);
        getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        assertEquals(List.of(part), library.tracks(video.title));
        assertEquals(1, player.getMediaItemCount());
        assertFalse(player.getPlayWhenReady());
    }

    @Test public void failedSearchOffersOfficialSiteWithEscapedQuery() throws Exception {
        dialog = new LibraryDialog(activity, player, false, (term, page) -> {
            throw new IOException("offline");
        }, selected -> fail());
        dialog.show();
        dialog.findViewById(R.id.bili).performClick();
        filter("海边 & 风");
        dialog.findViewById(R.id.submit).performClick();
        awaitVisible(R.id.openWeb);
        dialog.findViewById(R.id.openWeb).performClick();
        var url = shadowOf(activity).getNextStartedActivity().getData();
        assertEquals("search.bilibili.com", url.getHost());
        assertEquals("海边 & 风", url.getQueryParameter("keyword"));
    }

    private void awaitVisible(int id) throws InterruptedException {
        View target = dialog.findViewById(id);
        for (int i = 0; i < 200 && target.getVisibility() != View.VISIBLE; i++) {
            Thread.sleep(5);
            shadowOf(Looper.getMainLooper()).idle();
        }
        assertEquals(View.VISIBLE, target.getVisibility());
    }
}
