package cn.tide.player;

import android.net.Uri;
import androidx.media3.datasource.*;
import androidx.media3.common.C;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy;
import java.io.IOException;
import java.util.*;

/** Resolve expiring audio URLs on Media3's loader thread, including on seeks. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class TrackDataSource implements DataSource {
    private final DataSource upstream;

    TrackDataSource(DataSource upstream) { this.upstream = upstream; }

    static DefaultMediaSourceFactory factory(android.content.Context context) {
        DefaultDataSource.Factory sources = new DefaultDataSource.Factory(context);
        return new DefaultMediaSourceFactory(() -> new TrackDataSource(sources.createDataSource()))
                .setLoadErrorHandlingPolicy(new DefaultLoadErrorHandlingPolicy() {
                    @Override public long getRetryDelayMsFor(LoadErrorInfo info) {
                        if (info.loadEventInfo.dataSpec.uri.toString().startsWith(Bilibili.PREFIX)
                                && info.exception instanceof HttpDataSource.InvalidResponseCodeException http
                                && http.responseCode == 403) return C.TIME_UNSET;
                        return super.getRetryDelayMsFor(info);
                    }
                });
    }

    @Override public long open(DataSpec spec) throws IOException {
        if (!spec.uri.toString().startsWith(Bilibili.PREFIX)) return upstream.open(spec);
        Map<String, String> headers = new HashMap<>();
        headers.put("Referer", Bilibili.HOME + "video/" + spec.uri.getPathSegments().get(0) + "/");
        headers.put("Origin", "https://www.bilibili.com");
        headers.put("User-Agent", Bilibili.USER_AGENT);
        if (spec.position == 0 && spec.length == -1) headers.put("Range", "bytes=0-");
        IOException failure = new IOException("No audio available");
        for (Uri stream : Bilibili.streams(spec.uri)) {
            if (Thread.currentThread().isInterrupted()) throw failure;
            try {
                return upstream.open(spec.withUri(stream).withAdditionalHeaders(headers));
            } catch (IOException error) {
                upstream.close();
                failure = error;
            }
        }
        throw failure;
    }

    @Override public void addTransferListener(TransferListener listener) {
        upstream.addTransferListener(listener);
    }

    @Override public int read(byte[] buffer, int offset, int length) throws IOException {
        return upstream.read(buffer, offset, length);
    }

    @Override public Uri getUri() { return upstream.getUri(); }
    @Override public Map<String, List<String>> getResponseHeaders() { return upstream.getResponseHeaders(); }
    @Override public void close() throws IOException { upstream.close(); }
}
