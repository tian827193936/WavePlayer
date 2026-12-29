package cn.tide.player;

import android.os.Looper;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import static cn.tide.player.VideoSearch.State.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@LooperMode(LooperMode.Mode.PAUSED)
public class VideoSearchTest {
    private final Bilibili.Video first = new Bilibili.Video("BV1000000001", "甲", "", "");
    private final Bilibili.Video second = new Bilibili.Video("BV1000000002", "乙", "", "");
    private final List<VideoSearch.State> changes = new ArrayList<>();
    private VideoSearch search;

    private void start(VideoSearch.Source source) {
        shadowOf(Looper.getMainLooper()).idle();
        search = new VideoSearch(source, () -> {
            assertSame(Looper.getMainLooper(), Looper.myLooper());
            changes.add(search.state);
        });
    }

    @After public void close() {
        if (search != null) search.close();
    }

    // Keep the main looper paused until the worker has posted its response.
    private void awaitPostedResult() throws InterruptedException {
        var main = shadowOf(Looper.getMainLooper());
        for (int i = 0; i < 1000 && main.isIdle(); i++) Thread.sleep(2);
        assertFalse("No search response was posted", main.isIdle());
    }

    private void loadPage(VideoSearch.State expected) throws InterruptedException {
        search.load("测试");
        assertEquals(LOADING, search.state);
        awaitPostedResult();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(expected, search.state);
    }

    @Test public void pagesKeepFirstMatchPerIdAndStopWhenNoNewVideosArrive() throws Exception {
        var duplicate = new Bilibili.Video(first.id, "重复", "", "");
        start((term, page) -> switch (page) {
            case 1 -> List.of(first, duplicate);
            case 2 -> List.of(duplicate, second);
            default -> List.of(duplicate);
        });
        search.load("  ");
        assertEquals(EMPTY, search.state);
        loadPage(READY);
        assertEquals(List.of(first), search.videos);
        loadPage(READY);
        assertEquals(List.of(first, second), search.videos);
        loadPage(END);
        search.load("测试");
        assertEquals(List.of(LOADING, READY, LOADING, READY, LOADING, END), changes);
        assertEquals(List.of(first, second), search.videos);
    }

    @Test public void retryUsesFailedPageAndRetainsPreviousResults() throws Exception {
        List<Integer> pages = new ArrayList<>();
        start((term, page) -> {
            pages.add(page);
            if (pages.size() == 2) throw new IOException("offline");
            return List.of(page == 1 ? first : second);
        });
        loadPage(READY);
        loadPage(ERROR);
        assertEquals(List.of(first), search.videos);
        loadPage(READY);
        assertEquals(List.of(1, 2, 2), pages);
        assertEquals(List.of(first, second), search.videos);
    }

    @Test public void resetDiscardsPostedResultsAndErrorsFromPreviousSearch() throws Exception {
        start((term, page) -> {
            if (term.equals("失败")) throw new IOException("offline");
            return List.of(term.equals("旧") ? first : second);
        });
        for (String term : List.of("旧", "失败")) {
            search.load(term);
            search.load(term);
            awaitPostedResult();
            search.reset();
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(EMPTY, search.state);
            assertTrue(search.videos.isEmpty());
        }
        loadPage(READY);
        assertEquals(List.of(second), search.videos);
        assertEquals(List.of(LOADING, LOADING, LOADING, READY), changes);
    }
}
