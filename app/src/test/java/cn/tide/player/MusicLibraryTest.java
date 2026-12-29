package cn.tide.player;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import androidx.media3.common.MediaItem;
import java.util.Arrays;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class MusicLibraryTest {
    private final MediaItem local = Track.create("content://music/1", "海岸");
    private final MediaItem online = Track.create("https://example.org/song.mp3", "海岸");
    private final MediaItem part = Track.create("bili://video/BV1234567890/42", "第二首");
    private SharedPreferences prefs;
    private MusicLibrary library;

    @Before public void setUp() {
        prefs = RuntimeEnvironment.getApplication().getSharedPreferences("test_library", Context.MODE_PRIVATE);
        prefs.edit().clear().apply();
        library = new MusicLibrary(prefs);
    }

    @Test public void contextsInOneApplicationShareChangesAndNotifyOnce() {
        Context app = RuntimeEnvironment.getApplication();
        MusicLibrary first = MusicLibrary.get(app);
        MusicLibrary second = MusicLibrary.get(new ContextWrapper(app));
        assertSame(first, second);
        int[] changes = {0};
        Runnable listener = () -> changes[0]++;
        first.addListener(listener);
        first.addListener(listener);
        second.recordPlay(local);
        second.recordPlay(local);
        assertEquals(1, changes[0]);
        first.removeListener(listener);
        second.clearHistory();
        assertEquals(1, changes[0]);
        assertTrue(first.history().isEmpty());
    }

    @Test public void favoritesUseMediaIdsAndRecoverPlayableUrisFromControllerMetadata() {
        MediaItem fromController = new MediaItem.Builder().setMediaId(local.mediaId)
                .setMediaMetadata(local.mediaMetadata).build();
        assertTrue(library.toggleFavorite(fromController));
        assertTrue(library.toggleFavorite(online));
        library.favorites().clear();
        assertEquals(Arrays.asList(online, local), library.favorites());
        library = new MusicLibrary(prefs);
        assertEquals(Arrays.asList(online, local), library.favorites());
        assertFalse(library.toggleFavorite(Track.create(local.mediaId, "新标题")));
        assertFalse(new MusicLibrary(prefs).isFavorite(local.mediaId));
        assertTrue(library.isFavorite(online.mediaId));
    }

    @Test public void playlistsPreserveCreationAndTrackOrderAcrossRenameAndRestart() {
        assertTrue(library.createPlaylist("  Night  "));
        assertTrue(library.createPlaylist("通勤"));
        assertTrue(library.addToPlaylist("Night", part));
        assertTrue(library.addToPlaylist("Night", local));
        assertFalse(library.addToPlaylist("Night", Track.create(part.mediaId, "新标题")));
        assertTrue(library.addToPlaylist("通勤", part));
        assertTrue(library.renamePlaylist("Night", " 晚安 "));
        library = new MusicLibrary(prefs);
        library.playlists().clear();
        library.tracks("晚安").clear();
        assertEquals(Arrays.asList("晚安", "通勤"), library.playlists());
        assertEquals(Arrays.asList(part, local), library.tracks("晚安"));
        assertTrue(library.removeFromPlaylist("晚安", part.mediaId));
        assertEquals(Arrays.asList(local), new MusicLibrary(prefs).tracks("晚安"));
        assertTrue(library.deletePlaylist("晚安"));
        library = new MusicLibrary(prefs);
        assertFalse(library.contains(local.mediaId));
        assertEquals(Arrays.asList(part), library.tracks("通勤"));
        assertEquals(Arrays.asList("通勤"), library.playlists());
    }

    @Test public void batchImportAppendsOnlyNewPartsInOrderAndNotifiesOnce() {
        MediaItem first = Track.create("bili://video/BV1234567890/41", "第一首");
        MediaItem third = Track.create("bili://video/BV1234567890/43", "第三首");
        library.createPlaylist("合集");
        library.addToPlaylist("合集", first);
        int[] changes = {0};
        library.addListener(() -> changes[0]++);
        var parts = Arrays.asList(first, part, Track.create(part.mediaId, "重复"), third);
        assertEquals(2, library.addToPlaylist("合集", parts));
        assertEquals(0, library.addToPlaylist("合集", parts));
        assertEquals(0, library.addToPlaylist("未知", parts));
        assertEquals(1, changes[0]);
        assertEquals(Arrays.asList(first, part, third), new MusicLibrary(prefs).tracks("合集"));
    }

    @Test public void invalidNamesAndMissingPlaylistsLeaveDataUnchanged() {
        assertTrue(library.createPlaylist("Travel"));
        assertTrue(library.createPlaylist("通勤"));
        assertFalse(library.createPlaylist(" \t "));
        assertFalse(library.createPlaylist(" travel "));
        assertFalse(library.renamePlaylist("通勤", "TRAVEL"));
        assertFalse(library.renamePlaylist("通勤", " "));
        assertFalse(library.renamePlaylist("未知", "新歌单"));
        assertFalse(library.deletePlaylist("未知"));
        assertFalse(library.addToPlaylist("未知", local));
        assertFalse(library.removeFromPlaylist("通勤", local.mediaId));
        assertTrue(library.tracks("未知").isEmpty());
        assertEquals(Arrays.asList("Travel", "通勤"), new MusicLibrary(prefs).playlists());
    }

    @Test public void historyRetainsLastHundredDistinctTracksAndMovesReplaysToFront() {
        for (int i = 0; i <= 100; i++) library.recordPlay(Track.create("content://music/" + i, "第" + i + "首"));
        assertFalse(library.contains("content://music/0"));
        library.recordPlay(local);
        library = new MusicLibrary(prefs);
        library.history().clear();
        assertEquals(100, library.history().size());
        assertEquals(local, library.history().get(0));
        assertEquals("content://music/100", library.history().get(1).mediaId);
        assertEquals("content://music/2", library.history().get(99).mediaId);
        assertTrue(library.removeHistory(local.mediaId));
        assertFalse(library.removeHistory(local.mediaId));
        assertFalse(new MusicLibrary(prefs).contains(local.mediaId));
        library.clearHistory();
        assertTrue(new MusicLibrary(prefs).history().isEmpty());
    }

    @Test public void removingOneReferenceRetainsSongsInOtherCollections() {
        library.createPlaylist("通勤");
        library.addToPlaylist("通勤", local);
        library.addToPlaylist("通勤", part);
        library.toggleFavorite(local);
        library.recordPlay(local);
        library.recordPlay(online);
        assertEquals(Arrays.asList(local, part, online), library.allTracks());
        library.clearHistory();
        assertFalse(library.contains(online.mediaId));
        assertTrue(library.contains(local.mediaId));
        library.deletePlaylist("通勤");
        assertTrue(library.contains(local.mediaId));
        library.toggleFavorite(local);
        assertTrue(library.allTracks().isEmpty());
    }

    @Test public void brokenRowsAndInvalidJsonDoNotEraseOtherCollections() {
        prefs.edit().putString("favorites", "[null,[1,'错误'],['content://music/1','海岸'],['','无效']]")
                .putString("history", "{")
                .putString("playlists", "[['通勤',[]],null,['重复'],[' 通勤 ',[]]]").apply();
        library = new MusicLibrary(prefs);
        assertEquals(Arrays.asList(local), library.favorites());
        assertTrue(library.history().isEmpty());
        assertEquals(Arrays.asList("通勤"), library.playlists());
    }
}
