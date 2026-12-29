package cn.tide.player;

import android.annotation.SuppressLint;
import android.content.Context;
import android.net.Uri;
import android.webkit.*;
import org.json.JSONArray;
import org.json.JSONException;
import java.util.List;

final class BiliPlayer extends WebView {
    final String track;
    long duration;
    long position;
    boolean playing;
    boolean ended;
    boolean recorded;
    private boolean started;
    private final boolean muted;

    @SuppressLint("SetJavaScriptEnabled")
    BiliPlayer(Context context, String track, boolean muted) {
        super(context);
        this.track = track;
        this.muted = muted;
        getSettings().setJavaScriptEnabled(true);
        getSettings().setDomStorageEnabled(true);
        getSettings().setMediaPlaybackRequiresUserGesture(false);
        getSettings().setAllowContentAccess(false);
        getSettings().setAllowFileAccess(false);
        setBackgroundColor(0xff0b1820);
        setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (!request.isForMainFrame()) return false;
                Uri url = request.getUrl();
                return !"https".equals(url.getScheme()) || !("player.bilibili.com".equals(url.getHost())
                        || ("www.bilibili.com".equals(url.getHost())
                        && "/blackboard/webplayer/mbplayer.html".equals(url.getPath())));
            }
        });
        List<String> ids = Uri.parse(track).getPathSegments();
        Uri url = Uri.parse("https://player.bilibili.com/player.html").buildUpon()
                .appendQueryParameter("bvid", ids.get(0))
                .appendQueryParameter("p", String.valueOf(Bilibili.page(track)))
                .appendQueryParameter("page", String.valueOf(Bilibili.page(track)))
                .appendQueryParameter("autoplay", "1").appendQueryParameter("danmaku", "0")
                .appendQueryParameter("poster", "0")
                .appendQueryParameter("muted", muted ? "1" : "0").build();
        loadUrl(url.toString());
    }

    private void control(String command) {
        evaluateJavascript("(()=>{const v=document.querySelector('video');if(v){" + command + "}})()", null);
    }

    void toggle() { control("if(v.paused){v.muted=false;v.play()}else{v.pause()}"); }
    void pauseVideo() { control("v.pause()"); }
    void seek(long ms) { control("v.currentTime=" + ms / 1000.0); }

    void poll(Runnable update) {
        evaluateJavascript("(()=>{const v=document.querySelector('video');"
                + "return v?[v.currentTime,v.duration,!v.paused&&!v.muted,v.ended]:null})()", value -> {
            if (value == null || !value.startsWith("[")) return;
            try {
                JSONArray state = new JSONArray(value);
                position = (long) (state.optDouble(0, 0) * 1000);
                duration = (long) (state.optDouble(1, 0) * 1000);
                playing = state.optBoolean(2);
                ended = state.optBoolean(3);
                if (!started) {
                    started = true;
                    control("v.muted=" + muted + ";v.play()");
                }
                update.run();
            } catch (JSONException ignored) { /* Page is navigating. */ }
        });
    }
}
