package cn.tide.player;

import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import java.util.*;

final class LibraryTracks {
    private LibraryTracks() {}

    static List<MediaItem> queue(Player player) {
        List<MediaItem> tracks = new ArrayList<>();
        for (int i = 0; i < player.getMediaItemCount(); i++) tracks.add(player.getMediaItemAt(i));
        return tracks;
    }

    // Keep the selected order, followed by songs that are only in the original queue.
    static List<MediaItem> merge(List<MediaItem> first, List<MediaItem> second) {
        Map<String, MediaItem> items = new LinkedHashMap<>();
        for (MediaItem item : first) items.putIfAbsent(item.mediaId, item);
        for (MediaItem item : second) items.putIfAbsent(item.mediaId, item);
        return new ArrayList<>(items.values());
    }

    static boolean matches(MediaItem item, String query) {
        String fields = item.mediaMetadata.title + " " + item.mediaMetadata.artist;
        if (item.mediaId.startsWith(Bilibili.PREFIX)) {
            fields += " B站 B 站 " + item.mediaId.substring(Bilibili.PREFIX.length());
        }
        return fields.toLowerCase(Locale.ROOT).contains(query);
    }

    static void remove(Player player, String id) {
        for (int i = 0; i < player.getMediaItemCount(); i++) {
            if (id.equals(player.getMediaItemAt(i).mediaId)) {
                player.removeMediaItem(i);
                return;
            }
        }
    }
}
