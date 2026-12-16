package cn.tide.player;

import android.app.PendingIntent;
import android.content.Intent;
import android.content.SharedPreferences;
import androidx.media3.common.*;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.session.MediaSession;
import androidx.media3.session.MediaSessionService;
import java.util.ArrayList;
import org.json.JSONArray;
import org.json.JSONException;

public final class PlaybackService extends MediaSessionService implements Player.Listener {
    private ExoPlayer player;
    private MediaSession session;
    private SharedPreferences prefs;

    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
    @Override public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences("playback", MODE_PRIVATE);
        player = new ExoPlayer.Builder(this)
                .setMediaSourceFactory(TrackDataSource.factory(this))
                .setAudioAttributes(AudioAttributes.DEFAULT, true)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .build();
        restore();
        player.addListener(this);
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE);
        session = new MediaSession.Builder(this, player).setSessionActivity(open).build();
    }

    @Override public MediaSession onGetSession(MediaSession.ControllerInfo controller) {
        return session;
    }

    private void restore() {
        ArrayList<MediaItem> items = new ArrayList<>();
        try {
            JSONArray data = new JSONArray(prefs.getString("tracks", "[]"));
            for (int i = 0; i < data.length(); i++) {
                JSONArray entry = data.getJSONArray(i);
                items.add(Track.create(entry.getString(0), entry.getString(1)));
            }
        } catch (JSONException invalid) {
            items.clear();
        }
        if (!prefs.contains("tracks")) items.add(Track.create(Track.DEMO, "月落青屿"));
        int index = Math.max(0, Math.min(items.size() - 1, prefs.getInt("index", 0)));
        player.setRepeatMode(prefs.getInt("repeat", Player.REPEAT_MODE_ALL));
        player.setShuffleModeEnabled(prefs.getBoolean("shuffle", false));
        if (!items.isEmpty()) player.setMediaItems(items, index, prefs.getLong("position", 0));
    }

    @Override public void onEvents(Player player, Player.Events events) {
        if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_POSITION_DISCONTINUITY,
                Player.EVENT_REPEAT_MODE_CHANGED, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED)) {
            save(events.contains(Player.EVENT_TIMELINE_CHANGED));
        }
    }

    private void save(boolean listChanged) {
        SharedPreferences.Editor edit = prefs.edit();
        if (listChanged) {
            JSONArray tracks = new JSONArray();
            for (int i = 0; i < player.getMediaItemCount(); i++) {
                MediaItem item = player.getMediaItemAt(i);
                tracks.put(new JSONArray().put(item.mediaId).put(item.mediaMetadata.title));
            }
            edit.putString("tracks", tracks.toString());
        }
        edit.putInt("index", player.getCurrentMediaItemIndex())
                .putLong("position", player.getPlaybackState() == Player.STATE_ENDED ? 0 : player.getCurrentPosition())
                .putInt("repeat", player.getRepeatMode())
                .putBoolean("shuffle", player.getShuffleModeEnabled()).apply();
    }

    @Override public void onDestroy() {
        save(true);
        player.removeListener(this);
        session.release();
        player.release();
        super.onDestroy();
    }
}
