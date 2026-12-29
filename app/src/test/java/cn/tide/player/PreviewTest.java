package cn.tide.player;

import android.app.Dialog;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import androidx.media3.common.MediaItem;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "zh-rCN-w390dp-h844dp-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PreviewTest {
    @Test public void captureScreens() throws Exception {
        var service = Robolectric.buildService(PlaybackService.class).create();
        var name = new ComponentName(service.get(), PlaybackService.class);
        Intent intent = new Intent("androidx.media3.session.MediaSessionService").setComponent(name);
        shadowOf(RuntimeEnvironment.getApplication()).setComponentNameAndServiceForBindService(
                name, service.get().onBind(intent));
        var player = service.get().onGetSession(null).getPlayer();
        populate(MusicLibrary.get(service.get()), player.getCurrentMediaItem());
        try (var screen = Robolectric.buildActivity(MainActivity.class).setup()) {
            var activity = screen.get();
            var main = shadowOf(Looper.getMainLooper());
            main.idleFor(Duration.ofMillis(500));
            capture(activity.findViewById(android.R.id.content), "home.png");
            activity.findViewById(R.id.library).performClick();
            main.idleFor(Duration.ofMillis(500));
            Dialog dialog = ShadowDialog.getLatestDialog();
            assertNotNull(dialog);
            assertTrue(dialog.isShowing());
            capture(dialog.findViewById(android.R.id.content), "library.png");
            dialog.findViewById(R.id.playlists).performClick();
            main.idleFor(Duration.ofMillis(300));
            capture(dialog.findViewById(android.R.id.content), "playlists.png");
            dialog.dismiss();
            main.idle();

            var videos = List.of(
                    new Bilibili.Video("BV1Preview01", "海边钢琴日记｜从晨雾到晚霞 · 12 首",
                            "鲸屿琴房", "48:15"),
                    new Bilibili.Video("BV1Preview02", "钢琴与海浪 · 蓝湾的慢时光", "拾音小屋", "26:32"),
                    new Bilibili.Video("BV1Preview03", "沿海公路的夏天｜钢琴即兴现场", "晚风琴社", "05:43"));
            var bili = new LibraryDialog(activity, player, false,
                    (term, page) -> page == 1 ? videos : List.of(), video -> fail());
            bili.show();
            try {
                bili.findViewById(R.id.bili).performClick();
                EditText query = bili.findViewById(R.id.query);
                query.setText("海边钢琴");
                bili.findViewById(R.id.submit).performClick();
                TextView summary = bili.findViewById(R.id.summary);
                for (int i = 0; i < 200 && summary.length() == 0; i++) {
                    Thread.sleep(5);
                    main.idle();
                }
                assertEquals(activity.getString(R.string.bili_count, videos.size()), summary.getText().toString());
                main.idleFor(Duration.ofMillis(300));
                capture(bili.findViewById(android.R.id.content), "bili.png");
            } finally {
                bili.dismiss();
            }
        } finally {
            service.destroy();
        }
    }

    private static void populate(MusicLibrary library, MediaItem demo) {
        var hills = Track.create("content://preview/audio/1", "山间的第一班车");
        var night = Track.create("https://example.invalid/night.m3u8", "深夜电台 · 岸边来信");
        var mist = Track.create(Bilibili.PREFIX + "BV1Preview01/101", "晨雾里的灯塔 · 钢琴独奏");
        var sunset = Track.create(Bilibili.PREFIX + "BV1Preview01/102", "晚霞落在白帆上");
        var rain = Track.create("content://preview/audio/2", "玻璃窗上的小雨");
        var breeze = Track.create("https://example.invalid/breeze.mp3", "穿过松林的风");
        var moon = Track.create("content://preview/audio/3", "月台尽头的星光");
        library.toggleFavorite(demo);
        library.toggleFavorite(mist);
        library.toggleFavorite(hills);
        library.createPlaylist("睡前的海岸线");
        library.addToPlaylist("睡前的海岸线", List.of(demo, night, rain, mist, sunset));
        library.createPlaylist("周末去山里");
        library.addToPlaylist("周末去山里", List.of(hills, breeze, moon));
        for (var song : List.of(breeze, hills, mist, sunset, night, demo)) library.recordPlay(song);
    }

    private static void capture(View root, String name) throws IOException {
        int width = 1170, height = 2532;
        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, width, height);
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(bitmap));
        File dir = new File("build/previews");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        try (var output = new FileOutputStream(new File(dir, name))) {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output));
        } finally {
            bitmap.recycle();
        }
    }
}
