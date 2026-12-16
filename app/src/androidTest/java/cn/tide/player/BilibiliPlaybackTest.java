package cn.tide.player;

import android.os.SystemClock;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.Assert.assertTrue;

/** Live network test. A separate muted player leaves the user's saved queue intact. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public class BilibiliPlaybackTest {
    @Test public void playsSeveralParts() throws Exception {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        var context = instrumentation.getTargetContext();
        var tracks = Bilibili.load("BV172sU6YEoH");
        try (var launch = new android.os.ParcelFileDescriptor.AutoCloseInputStream(
                instrumentation.getUiAutomation().executeShellCommand(
                        "am start -W -n cn.tide.player/.MainActivity"))) {
            while (launch.read() != -1) { /* Wait for Android to finish launching the activity. */ }
        }
        MainActivity[] active = new MainActivity[1];
        for (int i = 0; i < 100 && active[0] == null; i++) {
            instrumentation.runOnMainSync(() -> {
                for (var activity : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)) {
                    if (activity instanceof MainActivity main) active[0] = main;
                }
            });
            SystemClock.sleep(200);
        }
        var screen = active[0];
        assertTrue("Open MainActivity for the playback check", screen != null);
        instrumentation.runOnMainSync(() -> screen.getWindow().addFlags(
                android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON));
        var expected = new long[]{299, 234, 262, 269};
        var failures = new ArrayList<Integer>();
        for (int index : new int[]{1, 2, 3}) {
            var elapsed = new AtomicLong();
            var duration = new AtomicLong();
            ExoPlayer[] instance = new ExoPlayer[1];
            instrumentation.runOnMainSync(() -> {
                ExoPlayer p = new ExoPlayer.Builder(context)
                        .setMediaSourceFactory(TrackDataSource.factory(context)).build();
                instance[0] = p;
                p.setVolume(0f);
                p.setMediaItem(tracks.get(index));
                p.prepare();
                p.play();
            });
            try {
                long deadline = SystemClock.elapsedRealtime() + 24000;
                while (SystemClock.elapsedRealtime() < deadline) {
                    SystemClock.sleep(250);
                    instrumentation.runOnMainSync(() -> {
                        Player p = instance[0];
                        elapsed.set(p.getPlayerError() == null ? p.getCurrentPosition() : -1);
                        duration.set(p.getDuration());
                    });
                    if (elapsed.get() < 0 || elapsed.get() > 1200) break;
                }
                if (elapsed.get() < 1200) {
                    BiliPlayer[] web = new BiliPlayer[1];
                    instrumentation.runOnMainSync(() -> {
                        web[0] = new BiliPlayer(screen, tracks.get(index).mediaId, true);
                        screen.addContentView(web[0], new android.view.ViewGroup.LayoutParams(-1, -1));
                    });
                    for (int i = 0; i < 40 && elapsed.get() < 1200; i++) {
                        SystemClock.sleep(400);
                        instrumentation.runOnMainSync(() -> web[0].poll(() -> {
                            elapsed.set(web[0].position);
                            duration.set(web[0].duration);
                        }));
                    }
                    instrumentation.runOnMainSync(() -> {
                        ((android.view.ViewGroup) web[0].getParent()).removeView(web[0]);
                        web[0].destroy();
                    });
                    if (elapsed.get() < 1200) failures.add(index + 1);
                }
                if (Math.abs(duration.get() - expected[index] * 1000) > 2000) failures.add(index + 1);
                android.util.Log.i("TideTest", "P" + (index + 1) + " elapsed=" + elapsed.get()
                        + " duration=" + duration.get());
            } finally {
                instrumentation.runOnMainSync(instance[0]::release);
            }
        }
        assertTrue("Failed parts " + failures, failures.isEmpty());
    }
}
