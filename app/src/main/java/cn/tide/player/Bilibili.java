package cn.tide.player;

import android.net.Uri;
import android.text.Html;
import androidx.media3.common.MediaItem;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.regex.*;
import org.json.*;

final class Bilibili {
    static final String PREFIX = "bili://video/";
    static final String HOME = "https://www.bilibili.com/";
    static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
            + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
    private static final Map<String, Integer> pagesByTrack = new java.util.concurrent.ConcurrentHashMap<>();
    private static final int[] MIXIN_TAB = {
            46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35,
            27, 43, 5, 49, 33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13,
            37, 48, 7, 16, 24, 55, 40, 61, 26, 17, 0, 1, 60, 51, 30, 4,
            22, 25, 54, 21, 56, 59, 6, 63, 57, 62, 11, 36, 20, 34, 44, 52
    };
    private static final Object WBI_LOCK = new Object();
    private static final Pattern WBI_IGNORED = Pattern.compile("[!'()*]");
    private static String wbiKey;
    private static long wbiExpires;

    static int page(String track) { return pagesByTrack.getOrDefault(track, 0); }
    private static final Pattern VIDEO = Pattern.compile(
            "(?i)https?://(?:(?:www|m)\\.)?bilibili\\.com/video/(BV[a-z0-9]{10})(?![a-z0-9])");
    private static final Pattern SHORT = Pattern.compile("(?i)https?://b23\\.tv/([a-z0-9_-]+)");

    static final class Video {
        final String id, title, author, duration;

        Video(String id, String title, String author, String duration) {
            this.id = id;
            this.title = title;
            this.author = author;
            this.duration = duration;
        }
    }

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
        http.setRequestProperty("User-Agent", USER_AGENT);
        return http;
    }

    private static JSONObject request(String url) throws IOException, JSONException {
        HttpURLConnection http = connect(url);
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(http.getInputStream(), StandardCharsets.UTF_8))) {
            StringBuilder result = new StringBuilder();
            char[] buf = new char[8192];
            int n;
            while ((n = reader.read(buf)) != -1) {
                result.append(buf, 0, n);
                if (result.length() > 8_000_000) throw new IOException("Response too large");
            }
            return new JSONObject(result.toString());
        } finally {
            http.disconnect();
        }
    }

    private static JSONObject get(String path) throws IOException, JSONException {
        JSONObject json = request("https://api.bilibili.com" + path);
        if (json.getInt("code") != 0) throw new IOException("Bilibili " + json.optInt("code"));
        return json.getJSONObject("data");
    }

    static String mixinKey(String imgKey, String subKey) {
        String raw = imgKey + subKey;
        StringBuilder mixed = new StringBuilder(32);
        for (int i = 0; i < 32; i++) mixed.append(raw.charAt(MIXIN_TAB[i]));
        return mixed.toString();
    }

    static String signedQuery(Map<String, String> params, String mixinKey) {
        StringBuilder query = new StringBuilder();
        for (Map.Entry<String, String> entry : new TreeMap<>(params).entrySet()) {
            if (query.length() > 0) query.append('&');
            String value = WBI_IGNORED.matcher(entry.getValue()).replaceAll("");
            query.append(encode(entry.getKey())).append('=').append(encode(value));
        }
        String encoded = query.toString();
        return encoded + "&w_rid=" + md5(encoded + mixinKey);
    }

    private static String encode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8").replace("+", "%20");
        } catch (java.io.UnsupportedEncodingException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private static String md5(String value) {
        try {
            byte[] hash = MessageDigest.getInstance("MD5").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) hex.append(String.format(Locale.ROOT, "%02x", b & 0xff));
            return hex.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private static String wbiMixin() throws IOException, JSONException {
        synchronized (WBI_LOCK) {
            long now = System.currentTimeMillis();
            if (wbiKey != null && now < wbiExpires) return wbiKey;
            JSONObject nav = request("https://api.bilibili.com/x/web-interface/nav");
            JSONObject data = nav.optJSONObject("data");
            JSONObject images = data == null ? null : data.optJSONObject("wbi_img");
            if (images == null) throw new IOException("No WBI key");
            String imgKey = wbiPart(images.optString("img_url"));
            String subKey = wbiPart(images.optString("sub_url"));
            if (imgKey.length() != 32 || subKey.length() != 32) throw new IOException("Invalid WBI key");
            wbiKey = mixinKey(imgKey, subKey);
            wbiExpires = now + 60 * 60 * 1000L;
            return wbiKey;
        }
    }

    private static String wbiPart(String url) {
        int slash = url.lastIndexOf('/');
        int dot = url.indexOf('.', slash + 1);
        if (dot < 0) dot = url.length();
        return slash < 0 || dot <= slash + 1 ? url : url.substring(slash + 1, dot);
    }

    private static JSONObject signedPlayUrl(String id, String cid) throws IOException, JSONException {
        Map<String, String> params = new TreeMap<>();
        params.put("bvid", id);
        params.put("cid", cid);
        params.put("fnval", "16");
        params.put("fnver", "0");
        params.put("fourk", "1");
        params.put("wts", String.valueOf(System.currentTimeMillis() / 1000));
        return get("/x/player/wbi/playurl?" + signedQuery(params, wbiMixin()));
    }

    static List<Video> search(String keyword, int page) throws IOException, JSONException {
        String term = keyword == null ? "" : keyword.replaceAll("[\\s\\p{Z}]+", " ").trim();
        if (page < 1 || WBI_IGNORED.matcher(term).replaceAll("").trim().isEmpty()) {
            throw new IOException("Invalid search");
        }
        Map<String, String> params = new TreeMap<>();
        params.put("search_type", "video");
        params.put("keyword", term);
        params.put("page", Integer.toString(page));
        params.put("wts", Long.toString(System.currentTimeMillis() / 1000));
        return searchResults(get("/x/web-interface/wbi/search/type?" + signedQuery(params, wbiMixin())));
    }

    static List<Video> searchResults(JSONObject data) throws JSONException {
        if (data.isNull("result") && data.optInt("numResults", -1) == 0) return Collections.emptyList();
        JSONArray rows = data.getJSONArray("result");
        List<Video> videos = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null || !"video".equals(row.optString("type", "video"))) continue;
            String id = row.optString("bvid");
            if (!id.matches("BV[A-Za-z0-9]{10}") || seen.contains(id)) continue;
            String title = plainText(row.opt("title"));
            if (title.isEmpty()) continue;
            seen.add(id);
            videos.add(new Video(id, title, plainText(row.opt("author")), plainText(row.opt("duration"))));
        }
        if (rows.length() > 0 && videos.isEmpty()) throw new JSONException("Invalid video results");
        return videos;
    }

    private static String plainText(Object value) {
        if (!(value instanceof String text)) return "";
        if (text.contains("<") || text.contains("&")) {
            text = Html.fromHtml(text, Html.FROM_HTML_MODE_COMPACT).toString();
        }
        return text.replaceAll("[\\s\\p{Z}]+", " ").trim();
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
            if (page(track.toString()) == 0) {
                try {
                    load(parts.get(0));
                } catch (IOException | JSONException ignored) {
                    // Page metadata is only needed for the WebView fallback.
                }
            }
            JSONObject data;
            try {
                data = signedPlayUrl(parts.get(0), parts.get(1));
            } catch (IOException | JSONException signedFailure) {
                data = get("/x/player/playurl?bvid=" + parts.get(0)
                        + "&cid=" + parts.get(1) + "&fnval=16&platform=android");
            }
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
