package cn.tide.player;

import android.app.AlertDialog;
import android.content.Context;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import androidx.media3.common.MediaItem;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import static android.content.DialogInterface.*;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

final class PlaylistDialogs {
    private PlaylistDialogs() {}

    static void choose(Context context, List<MediaItem> items, String suggestion) {
        choose(context, items, suggestion, () -> {});
    }

    private static void choose(Context context, List<MediaItem> items, String suggestion, Runnable done) {
        MusicLibrary library = MusicLibrary.get(context);
        List<String> names = library.playlists();
        String[] choices = new String[names.size() + 1];
        choices[0] = context.getString(R.string.pd_create);
        for (int i = 0; i < names.size(); i++) choices[i + 1] = names.get(i);
        Consumer<String> add = name -> {
            int added = library.addToPlaylist(name, items);
            String message = added == 0 ? context.getString(R.string.pd_already_added, name)
                    : context.getString(R.string.pd_added, name, added);
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
            done.run();
        };
        new AlertDialog.Builder(context).setTitle(R.string.pd_choose)
                .setItems(choices, (dialog, which) -> {
                    if (which == 0) edit(context, null, suggestion, add);
                    else add.accept(choices[which]);
                })
                .setNegativeButton(R.string.pd_cancel, null).show();
    }

    static void edit(Context context, String oldName, Consumer<String> onSuccess) {
        edit(context, oldName, oldName, onSuccess);
    }

    private static void edit(Context context, String oldName, String initial, Consumer<String> onSuccess) {
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        EditText input = new EditText(builder.getContext());
        input.setId(android.R.id.edit);
        input.setHint(R.string.pd_hint);
        input.setSingleLine();
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setText(initial);
        input.setSelection(input.length());
        FrameLayout box = new FrameLayout(context);
        int unit = Math.round(4 * context.getResources().getDisplayMetrics().density);
        box.setPadding(5 * unit, 2 * unit, 5 * unit, 2 * unit);
        box.addView(input, FrameLayout.LayoutParams.MATCH_PARENT, WRAP_CONTENT);
        AlertDialog dialog = builder.setTitle(oldName == null ? R.string.pd_create : R.string.pd_rename)
                .setView(box).setPositiveButton(R.string.pd_save, null)
                .setNegativeButton(R.string.pd_cancel, null).show();
        Button save = dialog.getButton(BUTTON_POSITIVE);
        save.setOnClickListener(v -> {
            String name = input.getText().toString().trim();
            if (name.isEmpty()) {
                input.setError(context.getString(R.string.pd_empty));
                return;
            }
            MusicLibrary library = MusicLibrary.get(context);
            boolean saved = oldName == null ? library.createPlaylist(name) : library.renamePlaylist(oldName, name);
            if (!saved) {
                input.setError(context.getString(R.string.pd_duplicate));
                return;
            }
            dialog.dismiss();
            onSuccess.accept(name);
        });
        input.setOnEditorActionListener((v, action, event) ->
                action == EditorInfo.IME_ACTION_DONE && save.performClick());
    }

    static void preview(Context context, List<MediaItem> items, String suggestion, Consumer<List<MediaItem>> play) {
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        Context themed = builder.getContext();
        LinearLayout header = new LinearLayout(themed);
        int unit = Math.round(4 * context.getResources().getDisplayMetrics().density);
        header.setPadding(6 * unit, 4 * unit, 3 * unit, 2 * unit);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout labels = new LinearLayout(themed);
        labels.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(themed);
        title.setTextAppearance(android.R.style.TextAppearance_Material_Title);
        title.setText(R.string.pd_preview);
        labels.addView(title);
        TextView count = new TextView(themed);
        count.setId(android.R.id.summary);
        labels.addView(count);
        header.addView(labels, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        Button all = new Button(themed, null, android.R.attr.buttonBarButtonStyle);
        all.setId(android.R.id.selectAll);
        header.addView(all, WRAP_CONTENT, WRAP_CONTENT);

        String[] parts = new String[items.size()];
        for (int i = 0; i < items.size(); i++) {
            parts[i] = context.getString(R.string.pd_part, i + 1, items.get(i).mediaMetadata.title);
        }
        AlertDialog dialog = builder.setCustomTitle(header)
                .setMultiChoiceItems(parts, null, (d, i, checked) -> update((AlertDialog) d, count, all))
                .setNegativeButton(R.string.pd_cancel, null)
                .setNeutralButton(R.string.pd_choose, null)
                .setPositiveButton(R.string.pd_play, null).show();
        ListView list = dialog.getListView();
        all.setOnClickListener(v -> setAll(dialog, count, all, list.getCheckedItemCount() != parts.length));
        setAll(dialog, count, all, true);
        dialog.getButton(BUTTON_NEUTRAL).setOnClickListener(v ->
                choose(context, selected(list, items), suggestion, dialog::dismiss));
        dialog.getButton(BUTTON_POSITIVE).setOnClickListener(v -> {
            List<MediaItem> selection = selected(list, items);
            dialog.dismiss();
            play.accept(selection);
        });
    }

    private static void setAll(AlertDialog dialog, TextView count, Button all, boolean select) {
        ListView list = dialog.getListView();
        for (int i = 0; i < list.getCount(); i++) list.setItemChecked(i, select);
        update(dialog, count, all);
    }

    private static void update(AlertDialog dialog, TextView count, Button all) {
        ListView list = dialog.getListView();
        int size = list.getCount();
        int selected = list.getCheckedItemCount();
        count.setText(dialog.getContext().getString(R.string.pd_count, selected, size));
        all.setText(selected == size ? R.string.pd_none : R.string.pd_all);
        all.setEnabled(size > 0);
        dialog.getButton(BUTTON_NEUTRAL).setEnabled(selected > 0);
        dialog.getButton(BUTTON_POSITIVE).setEnabled(selected > 0);
    }

    private static List<MediaItem> selected(ListView list, List<MediaItem> items) {
        List<MediaItem> result = new ArrayList<>(list.getCheckedItemCount());
        for (int i = 0; i < items.size(); i++) if (list.isItemChecked(i)) result.add(items.get(i));
        return result;
    }
}
