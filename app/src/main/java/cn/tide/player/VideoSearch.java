package cn.tide.player;

import android.os.Handler;
import android.os.Looper;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import org.json.JSONException;

/** User-initiated, paged searches. All results and callbacks are published on the main thread. */
final class VideoSearch {
    interface Source {
        List<Bilibili.Video> load(String term, int page) throws IOException, JSONException;
    }

    enum State { EMPTY, LOADING, READY, END, ERROR }

    final List<Bilibili.Video> videos = new ArrayList<>();
    State state = State.EMPTY;
    private final Set<String> ids = new HashSet<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newFixedThreadPool(2);
    private final Source source;
    private final Runnable changed;
    private Future<?> request;
    private int version;
    private int nextPage = 1;

    VideoSearch(Source source, Runnable changed) {
        this.source = source;
        this.changed = changed;
    }

    void reset() {
        version++;
        if (request != null) request.cancel(true);
        videos.clear();
        ids.clear();
        nextPage = 1;
        state = State.EMPTY;
    }

    void load(String term) {
        if (term.trim().isEmpty() || state == State.LOADING || state == State.END) return;
        int page = nextPage;
        int token = ++version;
        state = State.LOADING;
        changed.run();
        request = worker.submit(() -> {
            try {
                List<Bilibili.Video> rows = source.load(term, page);
                main.post(() -> {
                    if (token != version) return;
                    int before = videos.size();
                    for (Bilibili.Video row : rows) if (ids.add(row.id)) videos.add(row);
                    state = before == videos.size() ? State.END : State.READY;
                    nextPage++;
                    changed.run();
                });
            } catch (IOException | JSONException error) {
                main.post(() -> {
                    if (token != version) return;
                    state = State.ERROR;
                    changed.run();
                });
            }
        });
    }

    void close() {
        reset();
        worker.shutdownNow();
    }
}
