package cn.tide.player;

import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import java.net.URI;
import java.util.Locale;

final class Track {
    static final String DEMO = "asset:///moon.wav";

    static boolean validLink(String link) {
        try {
            URI uri = URI.create(link);
            return ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null && uri.getUserInfo() == null && uri.getPort() <= 65535;
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    static String label(String name) {
        return name.replaceFirst("(?i)\\.(mp3|aac|wav|ogg|m4a|flac|opus|m3u8|mp4)$", "");
    }

    static String time(long millis) {
        if (millis < 0) return "--:--";
        long seconds = millis / 1000;
        return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
    }

    // A MediaController may only return the ID and metadata for a queued item.
    static MediaItem playable(MediaItem item) {
        CharSequence title = item.mediaMetadata.title;
        return create(item.mediaId, title == null ? "" : title.toString());
    }

    static MediaItem create(String uri, String name) {
        String source = uri.equals(DEMO) ? "潮汐原创  ·  试听曲"
                : uri.startsWith(Bilibili.PREFIX) ? "哔哩哔哩  ·  在线音频"
                : uri.startsWith("content:") ? "本地音乐" : "网络音乐";
        return new MediaItem.Builder().setUri(uri).setMediaId(uri)
                .setMediaMetadata(new MediaMetadata.Builder().setTitle(name).setArtist(source).build())
                .build();
    }
}
