package cn.tide.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import androidx.media3.common.MediaItem;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowToast;
import static android.content.DialogInterface.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import static org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PlaylistDialogsTest {
    private ActivityController<Activity> screen;
    private Activity context;
    private MusicLibrary library;
    private final MediaItem first = Track.create("bili://video/BV172sU6YEoH/101", "第一首");
    private final MediaItem second = Track.create("bili://video/BV172sU6YEoH/102", "第二首");

    @Before public void open() {
        screen = Robolectric.buildActivity(Activity.class).setup();
        context = screen.get();
        library = MusicLibrary.get(context);
    }

    @After public void close() { screen.close(); }

    @Test public void choosingNewPlaylistUsesEditableSuggestionAndCountsUniqueTracks() {
        PlaylistDialogs.choose(context, Arrays.asList(first, second, first), "合集");
        shadowOf(getLatestAlertDialog()).clickOnItem(0);
        AlertDialog dialog = getLatestAlertDialog();
        EditText input = dialog.findViewById(android.R.id.edit);
        assertEquals("合集", input.getText().toString());
        input.setText("  夜晚  ");
        dialog.getButton(BUTTON_POSITIVE).performClick();
        assertEquals(Arrays.asList(first, second), library.tracks("夜晚"));
        assertEquals(context.getString(R.string.pd_added, "夜晚", 2), ShadowToast.getTextOfLatestToast());
    }

    @Test public void renameRejectsBlankAndDuplicateWithoutClosingOrLosingTracks() {
        library.createPlaylist("旧名");
        library.addToPlaylist("旧名", first);
        library.createPlaylist("Jazz");
        AtomicReference<String> saved = new AtomicReference<>();
        PlaylistDialogs.edit(context, "旧名", saved::set);
        AlertDialog dialog = getLatestAlertDialog();
        EditText input = dialog.findViewById(android.R.id.edit);
        assertEquals("旧名", input.getText().toString());
        input.setText("  ");
        dialog.getButton(BUTTON_POSITIVE).performClick();
        assertNotNull(input.getError());
        input.setText(" jazz ");
        dialog.getButton(BUTTON_POSITIVE).performClick();
        assertTrue(dialog.isShowing());
        assertNotNull(input.getError());
        assertNull(saved.get());
        input.setText("  海边 ");
        dialog.getButton(BUTTON_POSITIVE).performClick();
        assertEquals("海边", saved.get());
        assertEquals(first, library.tracks("海边").get(0));
        assertFalse(dialog.isShowing());
    }

    @Test @Config(qualifiers = "w320dp-h480dp")
    public void previewIncludesOffscreenPartsAndPlaysOnlyCheckedItemsInSourceOrder() {
        List<MediaItem> items = new ArrayList<>();
        for (int i = 0; i < 80; i++) items.add(Track.create("bili://video/BV172sU6YEoH/" + (101 + i), "曲目" + i));
        List<MediaItem> played = new ArrayList<>();
        PlaylistDialogs.preview(context, items, null, played::addAll);
        AlertDialog dialog = getLatestAlertDialog();
        Button all = dialog.findViewById(android.R.id.selectAll);
        TextView count = dialog.findViewById(android.R.id.summary);
        assertEquals(80, dialog.getListView().getCheckedItemCount());
        assertTrue(dialog.getListView().isItemChecked(79));
        all.performClick();
        assertFalse(dialog.getButton(BUTTON_POSITIVE).isEnabled());
        assertFalse(dialog.getButton(BUTTON_NEUTRAL).isEnabled());
        all.performClick();
        assertEquals(80, dialog.getListView().getCheckedItemCount());
        all.performClick();
        shadowOf(dialog).clickOnItem(79);
        shadowOf(dialog).clickOnItem(0);
        assertEquals(context.getString(R.string.pd_count, 2, 80), count.getText().toString());
        assertTrue(dialog.getButton(BUTTON_POSITIVE).isEnabled());
        dialog.getButton(BUTTON_POSITIVE).performClick();
        assertEquals(Arrays.asList(items.get(0), items.get(79)), played);
        assertFalse(dialog.isShowing());
    }

    @Test public void cancelingPickerKeepsSelectionAndSavingToExistingPlaylistDoesNotPlay() {
        library.createPlaylist("收藏集");
        PlaylistDialogs.preview(context, Arrays.asList(first, second), "合集", items -> fail());
        AlertDialog preview = getLatestAlertDialog();
        shadowOf(preview).clickOnItem(0);
        preview.getButton(BUTTON_NEUTRAL).performClick();
        getLatestAlertDialog().cancel();
        assertTrue(preview.isShowing());
        assertEquals(1, preview.getListView().getCheckedItemCount());
        preview.getButton(BUTTON_NEUTRAL).performClick();
        shadowOf(getLatestAlertDialog()).clickOnItem(1);
        assertFalse(preview.isShowing());
        assertEquals(1, library.tracks("收藏集").size());
        assertEquals(second, library.tracks("收藏集").get(0));
    }
}
