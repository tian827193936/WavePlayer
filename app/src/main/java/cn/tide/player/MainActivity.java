package cn.tide.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import androidx.media3.common.*;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;
import com.google.common.util.concurrent.ListenableFuture;
import java.util.*;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity implements Player.Listener {
    private static final int PICK = 10;
    private ListenableFuture<MediaController> connection;
    private MediaController player;
    private TextView title, subtitle, position, duration;
    private ImageButton play, shuffle, repeat;
    private SeekBar seek;
    private Seascape cover;
    private BiliPlayer embedded;
    private boolean dragging;
    private final List<MediaItem> pending = new ArrayList<>();
    private final ExecutorService imports = Executors.newSingleThreadExecutor();

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.main);
        title = findViewById(R.id.title);
        subtitle = findViewById(R.id.subtitle);
        position = findViewById(R.id.position);
        duration = findViewById(R.id.duration);
        play = findViewById(R.id.play);
        shuffle = findViewById(R.id.shuffle);
        repeat = findViewById(R.id.repeat);
        seek = findViewById(R.id.seek);
        cover = findViewById(R.id.cover);

        play.setOnClickListener(v -> {
            if (player == null) return;
            if (embedded != null) { embedded.toggle(); return; }
            if (player.getMediaItemCount() == 0) { pick(); return; }
            if (wantsPlayback()) player.pause();
            else {
                if (player.getPlaybackState() == Player.STATE_ENDED) player.seekToDefaultPosition();
                player.prepare();
                player.play();
            }
        });
        findViewById(R.id.prev).setOnClickListener(v -> skip(false));
        findViewById(R.id.next).setOnClickListener(v -> skip(true));
        findViewById(R.id.queue).setOnClickListener(v -> showQueue());
        findViewById(R.id.local).setOnClickListener(v -> pick());
        findViewById(R.id.network).setOnClickListener(v -> showLink(""));
        shuffle.setOnClickListener(v -> {
            if (player == null) return;
            boolean enabled = !player.getShuffleModeEnabled();
            player.setShuffleModeEnabled(enabled);
            toast(enabled ? "随机播放已开启" : "随机播放已关闭");
        });
        repeat.setOnClickListener(v -> {
            if (player == null) return;
            int mode = player.getRepeatMode();
            int next = mode == Player.REPEAT_MODE_ALL ? Player.REPEAT_MODE_ONE
                    : mode == Player.REPEAT_MODE_ONE ? Player.REPEAT_MODE_OFF : Player.REPEAT_MODE_ALL;
            player.setRepeatMode(next);
            toast(modeName(next));
        });
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar bar) { dragging = true; }
            public void onProgressChanged(SeekBar bar, int value, boolean user) {
                if (!user || player == null || length() <= 0) return;
                long target = length() * value / bar.getMax();
                position.setText(Track.time(target));
                if (!dragging) seekTo(target);
            }
            public void onStopTrackingTouch(SeekBar bar) {
                dragging = false;
                if (player != null && length() > 0)
                    seekTo(length() * bar.getProgress() / bar.getMax());
            }
        });
        SessionToken token = new SessionToken(this, new ComponentName(this, PlaybackService.class));
        connection = new MediaController.Builder(this, token).buildAsync();
        connection.addListener(() -> {
            if (isDestroyed() || connection.isCancelled()) return;
            try {
                player = connection.get();
                player.addListener(this);
                if (!pending.isEmpty()) {
                    add(pending);
                    pending.clear();
                }
                render();
            } catch (ExecutionException | InterruptedException failure) {
                subtitle.setText("播放服务连接失败，请重新打开应用");
            }
        }, action -> title.post(action));
        if (state == null) handleShare(getIntent());
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleShare(intent);
    }

    private void handleShare(Intent intent) {
        if (!Intent.ACTION_SEND.equals(intent.getAction())) return;
        String text = intent.getStringExtra(Intent.EXTRA_TEXT);
        if (text == null) return;
        String id = Bilibili.extract(text.trim());
        if (id != null) importVideo(id);
        else showLink(text.trim());
    }

    @Override protected void onDestroy() {
        closeEmbed();
        imports.shutdownNow();
        if (player != null) player.removeListener(this);
        MediaController.releaseFuture(connection);
        super.onDestroy();
    }

    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            progress();
            seek.postDelayed(this, 500);
        }
    };

    @Override protected void onStart() { super.onStart(); refresh.run(); }
    @Override protected void onStop() {
        if (embedded != null) embedded.pauseVideo();
        seek.removeCallbacks(refresh);
        super.onStop();
    }
    @Override public void onEvents(Player player, Player.Events events) { render(); }

    private boolean wantsPlayback() {
        if (embedded != null) return embedded.playing;
        return player.getPlayWhenReady() && player.getPlaybackState() != Player.STATE_ENDED
                && player.getPlaybackState() != Player.STATE_IDLE;
    }

    private String modeName(int mode) {
        return mode == Player.REPEAT_MODE_ALL ? "列表循环" : mode == Player.REPEAT_MODE_ONE ? "单曲循环" : "顺序播放";
    }

    private void render() {
        MediaItem item = player.getCurrentMediaItem();
        if (embedded != null && (item == null || !embedded.track.equals(item.mediaId)
                || player.getPlayerError() == null)) closeEmbed();
        title.setText(item == null ? "添加第一首歌" : item.mediaMetadata.title);
        cover.setSeed(item == null || Track.DEMO.equals(item.mediaId) ? 0 : item.mediaId.hashCode());
        if (item == null) subtitle.setText("选择本地音乐或粘贴音频链接");
        else if (player.getPlayerError() != null && Bilibili.page(item.mediaId) > 0) {
            if (embedded == null) {
                embedded = new BiliPlayer(this, item.mediaId, false);
                cover.setVisibility(View.INVISIBLE);
                FrameLayout frame = findViewById(R.id.art);
                frame.addView(embedded, new FrameLayout.LayoutParams(-1, -1));
            }
            subtitle.setText("B 站官方播放器  ·  仅前台播放");
        } else if (player.getPlayerError() != null) {
            subtitle.setText(item.mediaId.startsWith(Bilibili.PREFIX) ? "无法定位分 P，请检查网络后重试"
                    : item.mediaId.startsWith("content:")
                    ? "文件无法播放，请检查文件或重新选择" : "播放失败，请检查网络和音频直链");
        } else if (player.getPlaybackState() == Player.STATE_BUFFERING) subtitle.setText("正在缓冲…");
        else subtitle.setText(item.mediaMetadata.artist);
        play.setImageResource(wantsPlayback() ? R.drawable.ic_pause : R.drawable.ic_play);
        play.setContentDescription(wantsPlayback() ? "暂停" : "播放");
        shuffle.setAlpha(player.getShuffleModeEnabled() ? 1f : .5f);
        shuffle.setContentDescription(player.getShuffleModeEnabled() ? "关闭随机播放" : "开启随机播放");
        int mode = player.getRepeatMode();
        repeat.setImageResource(mode == Player.REPEAT_MODE_ONE ? R.drawable.ic_one : R.drawable.ic_repeat);
        repeat.setAlpha(mode == Player.REPEAT_MODE_OFF ? .5f : 1f);
        repeat.setContentDescription(modeName(mode));
        progress();
    }

    private void closeEmbed() {
        if (embedded == null) return;
        ((ViewGroup) embedded.getParent()).removeView(embedded);
        embedded.destroy();
        embedded = null;
        cover.setVisibility(View.VISIBLE);
    }

    private long length() { return embedded == null ? player.getDuration() : embedded.duration; }

    private void seekTo(long ms) {
        if (embedded == null) player.seekTo(ms);
        else embedded.seek(ms);
    }

    private void progress() {
        if (player == null || dragging) return;
        if (embedded != null) {
            BiliPlayer web = embedded;
            web.poll(() -> {
                if (web != embedded || dragging) return;
                play.setImageResource(web.playing ? R.drawable.ic_pause : R.drawable.ic_play);
                play.setContentDescription(web.playing ? "暂停" : "播放");
                if (web.ended && player.getRepeatMode() == Player.REPEAT_MODE_ONE) web.toggle();
                else if (web.ended && player.hasNextMediaItem()) skip(true);
            });
        }
        long length = length();
        long current = embedded == null ? player.getCurrentPosition() : embedded.position;
        seek.setEnabled(length > 0 && (embedded != null || player.isCurrentMediaItemSeekable()));
        seek.setProgress(length > 0 ? (int) (current * seek.getMax() / length) : 0);
        position.setText(Track.time(current));
        duration.setText(Track.time(length));
    }

    private void skip(boolean forward) {
        if (player == null || player.getMediaItemCount() == 0) return;
        int index = forward ? player.getNextMediaItemIndex() : player.getPreviousMediaItemIndex();
        if (index == C.INDEX_UNSET) index = forward ? 0 : player.getMediaItemCount() - 1;
        start(index);
    }

    private void start(int index) {
        closeEmbed();
        player.seekToDefaultPosition(index);
        player.prepare();
        player.play();
    }

    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_SHORT).show(); }

    private void add(List<MediaItem> tracks) {
        if (tracks.isEmpty()) return;
        if (player == null) { pending.addAll(tracks); return; }
        Map<String, Integer> indices = new HashMap<>();
        for (int i = 0; i < player.getMediaItemCount(); i++) indices.put(player.getMediaItemAt(i).mediaId, i);
        List<MediaItem> fresh = new ArrayList<>();
        for (MediaItem track : tracks) {
            if (indices.containsKey(track.mediaId)) continue;
            indices.put(track.mediaId, player.getMediaItemCount() + fresh.size());
            fresh.add(track);
        }
        if (!fresh.isEmpty()) player.addMediaItems(fresh);
        start(indices.get(tracks.get(0).mediaId));
    }

    private void pick() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("audio/*")
                .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(intent, PICK);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK || result != RESULT_OK || data == null) return;
        ClipData clip = data.getClipData();
        List<MediaItem> tracks = new ArrayList<>();
        for (int i = 0; i < (clip == null ? 1 : clip.getItemCount()); i++) {
            Uri uri = clip == null ? data.getData() : clip.getItemAt(i).getUri();
            if (uri == null) continue;
            try {
                getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException denied) { toast("文件仅在本次授权期间可用"); }
            String name = uri.getLastPathSegment();
            try (Cursor cursor = getContentResolver().query(uri,
                    new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) name = cursor.getString(0);
            } catch (RuntimeException ignored) { /* Some providers do not expose display names. */ }
            tracks.add(Track.create(uri.toString(), name == null ? "本地音乐" : Track.label(name)));
        }
        add(tracks);
    }

    private void showLink(String initial) {
        EditText input = new EditText(this);
        input.setHint("B 站视频链接、BV 号或音频直链");
        input.setText(initial);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setSingleLine();
        FrameLayout container = new FrameLayout(this);
        container.setPadding(dp(20), dp(8), dp(20), dp(8));
        container.addView(input);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("网络链接")
                .setMessage("B 站多 P 视频会按分 P 导入。也支持普通音频直链和 M3U8。")
                .setView(container)
                .setNegativeButton("取消", null).setPositiveButton("添加并播放", null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String raw = input.getText().toString().trim();
            String id = Bilibili.extract(raw);
            if (id != null) {
                dialog.dismiss();
                importVideo(id);
                return;
            }
            if (!Track.validLink(raw)) {
                input.setError("请输入完整的 HTTP 或 HTTPS 地址");
                return;
            }
            Uri uri = Uri.parse(raw).normalizeScheme();
            String name = uri.getLastPathSegment();
            add(Collections.singletonList(Track.create(uri.toString(),
                    name == null || name.isEmpty() ? uri.getHost() : Track.label(name))));
            dialog.dismiss();
        });
    }

    private void importVideo(String id) {
        AlertDialog loading = new AlertDialog.Builder(this).setMessage("正在读取 B 站曲目…")
                .setNegativeButton("取消", null).show();
        var request = imports.submit(() -> {
            try {
                List<MediaItem> tracks = Bilibili.load(id);
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing() || !loading.isShowing()) return;
                    loading.dismiss();
                    StringBuilder preview = new StringBuilder();
                    for (int i = 0; i < Math.min(4, tracks.size()); i++) {
                        preview.append(i + 1).append(".  ").append(tracks.get(i).mediaMetadata.title).append('\n');
                    }
                    if (tracks.size() > 4) preview.append("…\n");
                    preview.append("\n将按分 P 顺序加入播放列表，自动跳过重复曲目。");
                    new AlertDialog.Builder(this).setTitle("B 站音频  ·  " + tracks.size() + " 首")
                            .setMessage(preview).setNegativeButton("取消", null)
                            .setPositiveButton("导入并播放", (d, which) -> add(tracks)).show();
                });
            } catch (java.io.IOException | org.json.JSONException error) {
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing() || !loading.isShowing()) return;
                    loading.dismiss();
                    toast("无法读取 B 站曲目，请检查网络或使用公开的 BV 视频链接");
                });
            }
        });
        loading.setOnDismissListener(d -> request.cancel(true));
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private void showQueue() {
        if (player == null) return;
        int count = player.getMediaItemCount();
        if (count == 0) { toast("播放列表为空"); return; }
        ListView list = new ListView(this);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("播放列表  ·  " + count)
                .setView(list).setPositiveButton("完成", null).create();
        list.setAdapter(new BaseAdapter() {
            public int getCount() { return player.getMediaItemCount(); }
            public MediaItem getItem(int i) { return player.getMediaItemAt(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View recycled, ViewGroup parent) {
                LinearLayout row = new LinearLayout(MainActivity.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(18), dp(4), dp(8), dp(4));
                TextView name = new TextView(MainActivity.this);
                name.setText(getItem(i).mediaMetadata.title);
                name.setTextSize(16);
                name.setMaxLines(2);
                name.setTextColor(i == player.getCurrentMediaItemIndex() ? 0xff76e8cd : 0xffedf6f8);
                name.setGravity(Gravity.CENTER_VERTICAL);
                name.setOnClickListener(v -> { start(i); dialog.dismiss(); });
                row.addView(name, new LinearLayout.LayoutParams(0, dp(54), 1));
                ImageButton remove = new ImageButton(MainActivity.this);
                remove.setBackgroundColor(0);
                remove.setImageResource(R.drawable.ic_remove);
                remove.setContentDescription("移除 " + name.getText());
                remove.setOnClickListener(v -> {
                    Uri uri = Uri.parse(getItem(i).mediaId);
                    player.removeMediaItem(i);
                    if ("content".equals(uri.getScheme())) {
                        try {
                            getContentResolver().releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        } catch (SecurityException ignored) { /* Temporary access only. */ }
                    }
                    if (getCount() == 0) dialog.dismiss();
                    else {
                        dialog.setTitle("播放列表  ·  " + getCount());
                        notifyDataSetChanged();
                    }
                });
                row.addView(remove, dp(48), dp(48));
                return row;
            }
        });
        list.setSelection(player.getCurrentMediaItemIndex());
        dialog.show();
    }
}
