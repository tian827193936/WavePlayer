package cn.tide.player;

import android.app.Instrumentation;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.View;
import android.view.inspector.WindowInspector;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import static org.junit.Assert.*;

/** Uses public video metadata only. No playback, playlist edits or global input injection. */
@SdkSuppress(minSdkVersion = 29)
public class LibrarySearchTest {
    private final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();

    private View visible(int id) {
        for (View root : WindowInspector.getGlobalWindowViews()) {
            View view = root.findViewById(id);
            if (view != null && view.isShown()) return view;
        }
        return null;
    }

    private View waitFor(int id) {
        long end = SystemClock.elapsedRealtime() + 35000;
        AtomicReference<View> found = new AtomicReference<>();
        while (found.get() == null && SystemClock.elapsedRealtime() < end) {
            instrumentation.runOnMainSync(() -> found.set(visible(id)));
            if (found.get() == null) SystemClock.sleep(150);
        }
        assertNotNull("Missing view " + instrumentation.getTargetContext().getResources().getResourceName(id),
                found.get());
        return found.get();
    }

    @Test public void searchesPublicVideosAndOpensPartPicker() throws IOException {
        try (var launch = new ParcelFileDescriptor.AutoCloseInputStream(
                instrumentation.getUiAutomation().executeShellCommand("am start -W -n cn.tide.player/.MainActivity"))) {
            while (launch.read() != -1) { /* Wait for the launch to complete. */ }
        }
        var resumed = new AtomicReference<MainActivity>();
        instrumentation.runOnMainSync(() -> {
            for (var screen : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)) {
                if (screen instanceof MainActivity main) resumed.set(main);
            }
        });
        var activity = resumed.get();
        assertNotNull("MainActivity did not start", activity);
        try {
            long end = SystemClock.elapsedRealtime() + 8000;
            AtomicReference<View> tab = new AtomicReference<>();
            while (tab.get() == null && SystemClock.elapsedRealtime() < end) {
                instrumentation.runOnMainSync(() -> {
                    activity.findViewById(R.id.library).performClick();
                    tab.set(visible(R.id.bili));
                });
                if (tab.get() == null) SystemClock.sleep(200);
            }
            assertNotNull("Music library did not open", tab.get());
            instrumentation.runOnMainSync(() -> {
                tab.get().performClick();
                ((EditText) visible(R.id.query)).setText("Android Studio 教程");
                visible(R.id.submit).performClick();
            });
            ListView results = (ListView) waitFor(R.id.results);
            instrumentation.runOnMainSync(() -> {
                assertTrue(results.getItemAtPosition(0) instanceof Bilibili.Video);
                android.util.Log.i("TideSearch", "Results: " + ((TextView) visible(R.id.summary)).getText());
                results.performItemClick(null, 0, 0);
            });
            View selectAll = waitFor(android.R.id.selectAll);
            instrumentation.runOnMainSync(() -> {
                TextView count = (TextView) visible(android.R.id.summary);
                assertNotNull(count);
                String before = count.getText().toString();
                android.util.Log.i("TideSearch", "Parts: " + before);
                selectAll.performClick();
                assertNotEquals(before, count.getText().toString());
                visible(android.R.id.button2).performClick();
                visible(R.id.back).performClick();
            });
        } finally {
            instrumentation.runOnMainSync(activity::finish);
        }
    }
}
