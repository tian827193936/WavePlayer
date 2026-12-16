package cn.tide.player;

import android.net.Uri;
import androidx.media3.common.MediaItem;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;
import org.json.*;

final class Bilibili {
    static final String PREFIX = "bili://video/";
    static final String HOME = "https://www.bilibili.com/";
    private static final Map<String, Integer> pagesByTrack = new java.util.concurrent.ConcurrentHashMap<>();

    static int page(String track) { return pagesByTrack.getOrDefault(track, 0); }
    private static final Pattern VIDEO = Pattern.compile(
            "(?i)https?://(?:(?:www|m)\\.)?bilibili\\.com/video/(BV[a-z0-9]{10})(?![a-z0-9])");
    private static final Pattern SHORT = Pattern.compile("(?i)https?://b23\\.tv/([a-z0-9_-]+)");

    static String extract(String text) {
        Matcher video = VIDEO.matcher(text);
        if (video.find()) return "BV" + video.group(1).substring(2);
        Matcher shortLink = SHORT.matcher(text);
        if (shortLink.find()) return "https://b23.tv/" + shortLink.group(1);
        return text.matches("BV[A-Za-z0-9]{10}") ? text : null;
    }

    private static HttpURLConnection connect(String url) throws IOException {
        HttpURLConnection http = (HttpURLConnection) new URL(url).openConnection();
        http.setConnectTimeout(7000);
        http.setReadTimeout(10000);
        http.setInstanceFollowRedirects(false);
        http.setRequestProperty("Referer", HOME);
        return http;
    }

    private static JSONObject get(String path) throws IOException, JSONException {
        HttpURLConnection http = connect("https://api.bilibili.com" + path);
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(http.getInputStream(), StandardCharsets.UTF_8))) {
            StringBuilder result = new StringBuilder();
            char[] buf = new char[8192];
            int n;
            while ((n = reader.read(buf)) != -1) {
                result.append(buf, 0, n);
                if (result.length() > 8_000_000) throw new IOException("Response too large");
            }
            JSONObject json = new JSONObject(result.toString());
            if (json.getInt("code") != 0) throw new IOException("Bilibili " + json.optInt("code"));
            return json.getJSONObject("data");
        } finally {
            http.disconnect();
        }
    }

    static List<MediaItem> load(String id) throws IOException, JSONException {
        if (id.startsWith("https://b23.tv/")) {
            HttpURLConnection http = connect(id);
            try {
                http.getResponseCode();
                String location = http.getHeaderField("Location");
                id = location == null ? null : extract(location);
            } finally { http.disconnect(); }
        }
        if (id == null || !id.matches("BV[A-Za-z0-9]{10}")) throw new IOException("Invalid video");
        return tracks(id, get("/x/web-interface/view?bvid=" + id));
    }

    static List<MediaItem> tracks(String id, JSONObject data) throws JSONException, IOException {
        JSONArray pages = data.getJSONArray("pages");
        List<MediaItem> items = new ArrayList<>();
        for (int i = 0; i < pages.length(); i++) {
            JSONObject page = pages.getJSONObject(i);
            long cid = page.getLong("cid");
            if (cid <= 0) continue;
            String title = page.optString("part").trim();
            if (pages.length() == 1 || title.isEmpty()) title = data.optString("title", id);
            String track = PREFIX + id + "/" + cid;
            pagesByTrack.put(track, page.optInt("page", i + 1));
            items.add(Track.create(track, title));
        }
        if (items.isEmpty()) throw new IOException("No available pages");
        return items;
    }

    static List<Uri> streams(Uri track) throws IOException {
        List<String> parts = track.getPathSegments();
        if (parts.size() != 2 || !parts.get(0).matches("BV[A-Za-z0-9]{10}")
                || !parts.get(1).matches("[0-9]+")) throw new IOException("Invalid track");
        try {
            if (page(track.toString()) == 0) load(parts.get(0));
            JSONObject data = get("/x/player/playurl?bvid=" + parts.get(0)
                    + "&cid=" + parts.get(1) + "&fnval=16&platform=android");
            return audioUrls(data.getJSONObject("dash").getJSONArray("audio"));
        } catch (JSONException e) {
            throw new IOException("No audio track", e);
        }
    }

    static List<Uri> audioUrls(JSONArray audio) throws JSONException, IOException {
        List<JSONObject> variants = new ArrayList<>();
        for (int i = 0; i < audio.length(); i++) {
            JSONObject stream = audio.getJSONObject(i);
            if (!stream.optString("codecs").startsWith("mp4a")) continue;
            variants.add(stream);
        }
        variants.sort((a, b) -> Long.compare(b.optLong("bandwidth"), a.optLong("bandwidth")));
        Set<Uri> urls = new LinkedHashSet<>();
        for (JSONObject variant : variants) {
            urls.add(Uri.parse(variant.optString("baseUrl", variant.optString("base_url"))));
            JSONArray backups = variant.optJSONArray("backupUrl");
            if (backups == null) backups = variant.optJSONArray("backup_url");
            if (backups != null) {
                for (int i = 0; i < backups.length(); i++) urls.add(Uri.parse(backups.getString(i)));
            }
        }
        urls.removeIf(url -> !"https".equalsIgnoreCase(url.getScheme()) || url.getHost() == null);
        if (urls.isEmpty()) throw new IOException("No available audio source");
        return new ArrayList<>(urls);
    }
}
