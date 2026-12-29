package cn.tide.player;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.media3.common.MediaItem;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONException;

/** Shared by the playback service and UI on the main thread, independently of the queue. */
final class MusicLibrary {
    private static final int HISTORY_LIMIT = 100;
    private static MusicLibrary instance;

    private static final class Playlist {
        String name;
        final Map<String, MediaItem> tracks;

        Playlist(String name, Map<String, MediaItem> tracks) {
            this.name = name;
            this.tracks = tracks;
        }
    }

    private final SharedPreferences prefs;
    private final Map<String, MediaItem> favorites;
    private final List<Playlist> playlists = new ArrayList<>();
    private final List<MediaItem> history;
    private final Set<Runnable> listeners = new LinkedHashSet<>();

    static MusicLibrary get(Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences("music_library", Context.MODE_PRIVATE);
        if (instance == null || instance.prefs != prefs) instance = new MusicLibrary(prefs);
        return instance;
    }

    MusicLibrary(SharedPreferences prefs) {
        this.prefs = prefs;
        favorites = decode(read("favorites"));
        history = new ArrayList<>(decode(read("history")).values());
        if (history.size() > HISTORY_LIMIT) history.subList(HISTORY_LIMIT, history.size()).clear();
        JSONArray lists = read("playlists");
        for (int i = 0; i < lists.length(); i++) {
            JSONArray row = lists.optJSONArray(i);
            if (row == null || !(row.opt(0) instanceof String label) || row.optJSONArray(1) == null) continue;
            String name = label.trim();
            if (!name.isEmpty() && find(name) == null) playlists.add(new Playlist(name, decode(row.optJSONArray(1))));
        }
    }

    void addListener(Runnable listener) { listeners.add(listener); }
    void removeListener(Runnable listener) { listeners.remove(listener); }

    List<MediaItem> favorites() {
        List<MediaItem> items = new ArrayList<>(favorites.values());
        Collections.reverse(items);
        return items;
    }

    boolean isFavorite(String id) { return favorites.containsKey(id); }

    boolean toggleFavorite(MediaItem item) {
        boolean added = favorites.remove(item.mediaId) == null;
        if (added) favorites.put(item.mediaId, Track.playable(item));
        save("favorites", encode(favorites.values()));
        return added;
    }

    List<String> playlists() {
        List<String> names = new ArrayList<>();
        for (Playlist list : playlists) names.add(list.name);
        return names;
    }

    private Playlist find(String name) {
        if (name == null) return null;
        String label = name.trim();
        for (Playlist list : playlists) if (list.name.equalsIgnoreCase(label)) return list;
        return null;
    }

    boolean createPlaylist(String name) {
        if (name == null || name.trim().isEmpty() || find(name) != null) return false;
        playlists.add(new Playlist(name.trim(), new LinkedHashMap<>()));
        savePlaylists();
        return true;
    }

    boolean renamePlaylist(String name, String newName) {
        Playlist list = find(name);
        if (list == null || newName == null || newName.trim().isEmpty()) return false;
        Playlist other = find(newName);
        if (other != null && other != list) return false;
        if (list.name.equals(newName.trim())) return true;
        list.name = newName.trim();
        savePlaylists();
        return true;
    }

    boolean deletePlaylist(String name) {
        if (!playlists.remove(find(name))) return false;
        savePlaylists();
        return true;
    }

    List<MediaItem> tracks(String name) {
        Playlist list = find(name);
        return list == null ? new ArrayList<>() : new ArrayList<>(list.tracks.values());
    }

    boolean addToPlaylist(String name, MediaItem item) {
        return addToPlaylist(name, Collections.singletonList(item)) > 0;
    }

    int addToPlaylist(String name, List<MediaItem> items) {
        Playlist list = find(name);
        if (list == null) return 0;
        int added = 0;
        for (MediaItem item : items) {
            if (list.tracks.containsKey(item.mediaId)) continue;
            list.tracks.put(item.mediaId, Track.playable(item));
            added++;
        }
        if (added > 0) savePlaylists();
        return added;
    }

    boolean removeFromPlaylist(String name, String id) {
        Playlist list = find(name);
        if (list == null || list.tracks.remove(id) == null) return false;
        savePlaylists();
        return true;
    }

    List<MediaItem> history() { return new ArrayList<>(history); }

    void recordPlay(MediaItem item) {
        MediaItem track = Track.playable(item);
        if (!history.isEmpty() && history.get(0).equals(track)) return;
        history.removeIf(entry -> entry.mediaId.equals(track.mediaId));
        history.add(0, track);
        if (history.size() > HISTORY_LIMIT) history.remove(HISTORY_LIMIT);
        save("history", encode(history));
    }

    boolean removeHistory(String id) {
        if (!history.removeIf(entry -> entry.mediaId.equals(id))) return false;
        save("history", encode(history));
        return true;
    }

    void clearHistory() {
        if (history.isEmpty()) return;
        history.clear();
        save("history", new JSONArray());
    }

    boolean contains(String id) {
        if (favorites.containsKey(id)) return true;
        for (Playlist list : playlists) if (list.tracks.containsKey(id)) return true;
        for (MediaItem item : history) if (item.mediaId.equals(id)) return true;
        return false;
    }

    List<MediaItem> allTracks() {
        Map<String, MediaItem> items = new LinkedHashMap<>();
        for (MediaItem item : favorites()) items.put(item.mediaId, item);
        for (Playlist list : playlists) list.tracks.forEach(items::putIfAbsent);
        for (MediaItem item : history) items.putIfAbsent(item.mediaId, item);
        return new ArrayList<>(items.values());
    }

    private JSONArray read(String key) {
        try {
            return new JSONArray(prefs.getString(key, "[]"));
        } catch (JSONException | ClassCastException invalid) {
            return new JSONArray();
        }
    }

    private static Map<String, MediaItem> decode(JSONArray entries) {
        Map<String, MediaItem> tracks = new LinkedHashMap<>();
        for (int i = 0; i < entries.length(); i++) {
            JSONArray row = entries.optJSONArray(i);
            if (row == null || !(row.opt(0) instanceof String id) || id.isEmpty()
                    || !(row.opt(1) instanceof String title)) continue;
            tracks.putIfAbsent(id, Track.create(id, title));
        }
        return tracks;
    }

    private static JSONArray encode(Collection<MediaItem> items) {
        JSONArray entries = new JSONArray();
        for (MediaItem item : items) entries.put(new JSONArray().put(item.mediaId).put(item.mediaMetadata.title));
        return entries;
    }

    private void savePlaylists() {
        JSONArray lists = new JSONArray();
        for (Playlist list : playlists) lists.put(new JSONArray().put(list.name).put(encode(list.tracks.values())));
        save("playlists", lists);
    }

    private void save(String key, JSONArray data) {
        prefs.edit().putString(key, data.toString()).apply();
        for (Runnable listener : new ArrayList<>(listeners)) listener.run();
    }
}
