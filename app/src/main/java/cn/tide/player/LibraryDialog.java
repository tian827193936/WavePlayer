package cn.tide.player;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import java.util.*;
import java.util.function.Consumer;
import static android.view.View.GONE;
import static android.view.View.VISIBLE;

final class LibraryDialog extends Dialog implements Player.Listener {
    private enum Page { ALL, FAVORITES, PLAYLISTS, HISTORY, BILI, QUEUE, DETAIL, ADD }
    private final MainActivity host;
    private final Player player;
    private final MusicLibrary library;
    private final Runnable changed = this::refresh;
    private final VideoSearch search;
    private final Consumer<Bilibili.Video> preview;
    private final Rows rows = new Rows();
    private final List<String> lists = new ArrayList<>();
    private final Set<String> inPlaylist = new HashSet<>();
    private List<MediaItem> songs = Collections.emptyList();
    private Page page;
    private String playlist;
    private Page parent;
    private String parentQuery;
    private TextView heading, summary, emptyText;
    private Button manage, playAll, addTracks, submit, more;
    private EditText query;
    private ListView results;
    private View clearQuery, openWeb, tabs;

    LibraryDialog(MainActivity host, Player player, boolean queue) {
        this(host, player, queue, Bilibili::search, video -> host.importVideo(video.id, video.title));
    }

    LibraryDialog(MainActivity host, Player player, boolean queue, VideoSearch.Source source,
                  Consumer<Bilibili.Video> preview) {
        super(host, R.style.Tide);
        this.host = host;
        this.player = player;
        library = MusicLibrary.get(host);
        search = new VideoSearch(source, this::refresh);
        this.preview = preview;
        page = queue ? Page.QUEUE : Page.ALL;
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.library);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        heading = findViewById(R.id.heading);
        summary = findViewById(R.id.summary);
        manage = findViewById(R.id.manage);
        playAll = findViewById(R.id.playAll);
        addTracks = findViewById(R.id.addTracks);
        tabs = findViewById(R.id.tabs);
        query = findViewById(R.id.query);
        clearQuery = findViewById(R.id.clearQuery);
        submit = findViewById(R.id.submit);
        openWeb = findViewById(R.id.openWeb);
        emptyText = findViewById(R.id.emptyText);
        results = findViewById(R.id.results);
        more = new Button(getContext(), null, android.R.attr.buttonBarButtonStyle);
        more.setOnClickListener(v -> search.load(term()));
        results.addFooterView(more, null, false);
        results.setAdapter(rows);
        results.setOnItemClickListener((list, view, index, id) -> select(index));
        findViewById(R.id.back).setOnClickListener(v -> onBackPressed());
        findViewById(R.id.all).setOnClickListener(v -> showPage(Page.ALL));
        findViewById(R.id.favorites).setOnClickListener(v -> showPage(Page.FAVORITES));
        findViewById(R.id.playlists).setOnClickListener(v -> showPage(Page.PLAYLISTS));
        findViewById(R.id.history).setOnClickListener(v -> showPage(Page.HISTORY));
        findViewById(R.id.bili).setOnClickListener(v -> {
            if (page == Page.BILI) return;
            String keyword = term();
            showPage(Page.BILI);
            query.setText(keyword);
            query.setSelection(keyword.length());
        });
        clearQuery.setOnClickListener(v -> query.setText(""));
        submit.setOnClickListener(v -> submitQuery());
        manage.setOnClickListener(v -> managePage());
        playAll.setOnClickListener(v -> playCollection(0));
        addTracks.setOnClickListener(v -> showPage(Page.ADD));
        openWeb.setOnClickListener(v -> openSearch());
        query.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH && (event == null
                    || event.getKeyCode() != KeyEvent.KEYCODE_ENTER || event.getAction() != KeyEvent.ACTION_DOWN)) {
                return false;
            }
            submitQuery();
            return true;
        });
        query.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            public void afterTextChanged(Editable s) {
                search.reset();
                refresh();
                results.setSelection(0);
            }
        });
        showPage(page);
    }

    @Override protected void onStart() {
        super.onStart();
        library.addListener(changed);
        player.addListener(this);
    }

    @Override protected void onStop() {
        library.removeListener(changed);
        player.removeListener(this);
        search.close();
        super.onStop();
    }

    @Override public void onEvents(Player player, Player.Events events) {
        if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)) refresh();
    }

    @Override public void onBackPressed() {
        if (page == Page.ADD) showPage(Page.DETAIL);
        else if (page == Page.DETAIL) {
            showPage(parent);
            query.setText(parentQuery);
        } else dismiss();
    }

    private String term() { return query.getText().toString().trim(); }

    private void showPage(Page next) {
        page = next;
        heading.setText(page == Page.QUEUE ? host.getString(R.string.queue)
                : page == Page.DETAIL ? playlist
                : host.getString(page == Page.ADD ? R.string.add_tracks : R.string.library));
        tabs.setVisibility(page == Page.QUEUE || page == Page.DETAIL || page == Page.ADD ? GONE : VISIBLE);
        findViewById(R.id.all).setSelected(page == Page.ALL);
        findViewById(R.id.favorites).setSelected(page == Page.FAVORITES);
        findViewById(R.id.playlists).setSelected(page == Page.PLAYLISTS);
        findViewById(R.id.history).setSelected(page == Page.HISTORY);
        findViewById(R.id.bili).setSelected(page == Page.BILI);
        submit.setVisibility(page == Page.BILI ? VISIBLE : GONE);
        query.setHint(page == Page.BILI ? R.string.bili_hint : page == Page.PLAYLISTS ? R.string.search_lists
                : page == Page.ALL ? R.string.all_tracks_hint : R.string.search_hint);
        addTracks.setVisibility(page == Page.DETAIL ? VISIBLE : GONE);
        query.setText("");
        if (page == Page.QUEUE) results.setSelection(player.getCurrentMediaItemIndex());
    }

    private void submitQuery() {
        host.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(query.getWindowToken(), 0);
        if (page != Page.BILI || term().isEmpty()) return;
        search.reset();
        search.load(term());
        results.setSelection(0);
    }

    private void openSearch() {
        Uri url = Uri.parse("https://search.bilibili.com/all").buildUpon()
                .appendQueryParameter("keyword", term()).build();
        try {
            host.startActivity(new Intent(Intent.ACTION_VIEW, url));
        } catch (ActivityNotFoundException missing) {
            Toast.makeText(host, R.string.browser_missing, Toast.LENGTH_SHORT).show();
        }
    }

    private void refresh() {
        String filter = term().toLowerCase(Locale.ROOT);
        clearQuery.setVisibility(query.length() > 0 ? VISIBLE : GONE);
        lists.clear();
        inPlaylist.clear();
        if (page == Page.PLAYLISTS || (page == Page.ALL && !filter.isEmpty())) {
            for (String name : library.playlists()) {
                if (name.toLowerCase(Locale.ROOT).contains(filter)) lists.add(name);
            }
        }
        if (page == Page.ADD) {
            for (MediaItem item : library.tracks(playlist)) inPlaylist.add(item.mediaId);
        }
        songs = switch (page) {
            case FAVORITES -> library.favorites();
            case HISTORY -> library.history();
            case QUEUE -> LibraryTracks.queue(player);
            case DETAIL -> library.tracks(playlist);
            case ALL, ADD -> LibraryTracks.merge(LibraryTracks.queue(player), library.allTracks());
            default -> new ArrayList<>();
        };
        if (!filter.isEmpty()) songs.removeIf(item -> !LibraryTracks.matches(item, filter));
        int action = switch (page) {
            case PLAYLISTS -> R.string.new_playlist;
            case DETAIL -> R.string.manage;
            case HISTORY -> library.history().isEmpty() ? 0 : R.string.clear_history;
            default -> 0;
        };
        manage.setVisibility(action == 0 ? GONE : VISIBLE);
        if (action != 0) manage.setText(action);
        playAll.setVisibility(page != Page.ADD && !songs.isEmpty() ? VISIBLE : GONE);
        more.setVisibility(page == Page.BILI && !search.videos.isEmpty() ? VISIBLE : GONE);
        more.setText(switch (search.state) {
            case LOADING -> R.string.bili_wait;
            case END -> R.string.bili_end;
            case ERROR -> R.string.bili_retry;
            default -> R.string.bili_more;
        });
        more.setEnabled(search.state == VideoSearch.State.READY || search.state == VideoSearch.State.ERROR);
        openWeb.setVisibility(page == Page.BILI && search.state == VideoSearch.State.ERROR ? VISIBLE : GONE);
        int count = rows.getCount();
        boolean empty = count == 0;
        summary.setText(empty ? "" : page == Page.BILI ? host.getString(R.string.bili_count, count)
                : page == Page.PLAYLISTS ? host.getString(R.string.list_count, count)
                : host.getString(R.string.song_count, songs.size())
                + (lists.isEmpty() ? "" : "   ·   " + host.getString(R.string.list_count, lists.size())));
        results.setVisibility(empty ? GONE : VISIBLE);
        findViewById(R.id.empty).setVisibility(empty ? VISIBLE : GONE);
        if (empty) emptyText.setText(emptyMessage());
        rows.notifyDataSetChanged();
    }

    private int emptyMessage() {
        if (page == Page.BILI) return switch (search.state) {
            case EMPTY -> R.string.bili_help;
            case LOADING -> R.string.bili_wait;
            case ERROR -> R.string.bili_failed;
            default -> R.string.no_match;
        };
        if (!term().isEmpty()) return R.string.no_match;
        return switch (page) {
            case DETAIL -> R.string.empty_playlist;
            case PLAYLISTS -> R.string.empty_playlists;
            case FAVORITES -> R.string.empty_favorites;
            case HISTORY -> R.string.empty_history;
            case QUEUE -> R.string.empty_queue;
            default -> R.string.empty_all;
        };
    }

    private void openPlaylist(String name) {
        parent = page;
        parentQuery = term();
        playlist = name;
        showPage(Page.DETAIL);
    }

    private void select(int index) {
        if (index < 0 || index >= rows.getCount()) return;
        if (page == Page.BILI) {
            preview.accept(search.videos.get(index));
        } else if (index < lists.size()) {
            openPlaylist(lists.get(index));
        } else {
            int position = index - lists.size();
            MediaItem item = songs.get(position);
            if (page == Page.ADD) library.addToPlaylist(playlist, item);
            else if (page == Page.DETAIL) playCollection(position);
            else {
                dismiss();
                host.playFromLibrary(item);
            }
        }
    }

    private void playCollection(int index) {
        dismiss();
        host.playCollection(songs, index);
    }

    private void managePage() {
        if (page == Page.PLAYLISTS) PlaylistDialogs.edit(host, null, this::openPlaylist);
        else if (page == Page.DETAIL) editPlaylist(playlist);
        else if (page == Page.HISTORY) {
            confirm(R.string.clear_history, host.getString(R.string.clear_history_prompt), library::clearHistory);
        }
    }

    private void confirm(int action, String message, Runnable run) {
        new AlertDialog.Builder(host).setMessage(message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(action, (dialog, which) -> run.run()).show();
    }

    private void editPlaylist(String name) {
        String[] labels = {host.getString(R.string.edit_name), host.getString(R.string.delete_playlist)};
        new AlertDialog.Builder(host).setTitle(name).setItems(labels, (dialog, which) -> {
            if (which == 0) {
                PlaylistDialogs.edit(host, name, next -> {
                    if (page == Page.DETAIL) {
                        playlist = next;
                        heading.setText(next);
                        refresh();
                    }
                });
            } else {
                confirm(R.string.delete_playlist, host.getString(R.string.delete_list_prompt, name), () -> {
                    library.deletePlaylist(name);
                    if (page == Page.DETAIL) onBackPressed();
                });
            }
        }).show();
    }

    private void options(MediaItem item) {
        int remove = switch (page) {
            case QUEUE -> R.string.remove_from_queue;
            case DETAIL -> R.string.remove_from_playlist;
            case HISTORY -> R.string.remove_from_history;
            default -> 0;
        };
        if (remove == 0) {
            PlaylistDialogs.choose(host, Collections.singletonList(item), null);
            return;
        }
        String[] labels = {host.getString(R.string.add_to_playlist), host.getString(remove)};
        new AlertDialog.Builder(host).setTitle(item.mediaMetadata.title).setItems(labels, (dialog, which) -> {
            if (which == 0) PlaylistDialogs.choose(host, Collections.singletonList(item), null);
            else if (page == Page.QUEUE) LibraryTracks.remove(player, item.mediaId);
            else if (page == Page.HISTORY) library.removeHistory(item.mediaId);
            else library.removeFromPlaylist(playlist, item.mediaId);
        }).show();
    }

    private final class Rows extends BaseAdapter {
        @Override public int getCount() {
            return page == Page.BILI ? search.videos.size() : lists.size() + songs.size();
        }

        @Override public Object getItem(int index) {
            if (page == Page.BILI) return search.videos.get(index);
            return index < lists.size() ? lists.get(index) : songs.get(index - lists.size());
        }

        @Override public long getItemId(int index) { return index; }

        @Override public View getView(int index, View row, ViewGroup parent) {
            if (row == null) row = getLayoutInflater().inflate(R.layout.library_row, parent, false);
            TextView number = row.findViewById(R.id.number);
            TextView name = row.findViewById(R.id.name);
            TextView detail = row.findViewById(R.id.detail);
            ImageButton heart = row.findViewById(R.id.heart);
            ImageButton options = row.findViewById(R.id.options);
            number.setText(String.valueOf(index + 1));
            number.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0);
            name.setTextColor(0xffedf6f8);
            heart.setVisibility(GONE);
            Object entry = getItem(index);
            if (entry instanceof Bilibili.Video video) {
                name.setText(video.title);
                detail.setText(video.duration.isEmpty() ? video.author : video.author.isEmpty() ? video.duration
                        : host.getString(R.string.detail_pair, video.author, video.duration));
                options.setImageResource(R.drawable.ic_chevron);
                options.setContentDescription(host.getString(R.string.bili_preview));
                options.setOnClickListener(v -> preview.accept(video));
            } else if (entry instanceof String list) {
                number.setText("");
                number.setCompoundDrawablesRelativeWithIntrinsicBounds(0, R.drawable.ic_library, 0, 0);
                name.setText(list);
                detail.setText(host.getString(R.string.song_count, library.tracks(list).size()));
                options.setImageResource(R.drawable.ic_more);
                options.setContentDescription(host.getString(R.string.manage));
                options.setOnClickListener(v -> editPlaylist(list));
            } else if (entry instanceof MediaItem item) {
                MediaItem active = player.getCurrentMediaItem();
                boolean current = active != null && item.mediaId.equals(active.mediaId);
                number.setText(String.valueOf(index - lists.size() + 1));
                name.setText(item.mediaMetadata.title);
                if (current) name.setTextColor(0xff76e8cd);
                detail.setText(current ? host.getString(R.string.detail_pair,
                        host.getString(R.string.playing_now), item.mediaMetadata.artist) : item.mediaMetadata.artist);
                if (page == Page.ADD) {
                    boolean added = inPlaylist.contains(item.mediaId);
                    options.setImageResource(added ? R.drawable.ic_check : R.drawable.ic_add_list);
                    options.setContentDescription(host.getString(added ? R.string.added : R.string.add_to_playlist));
                    options.setOnClickListener(v -> library.addToPlaylist(playlist, item));
                } else {
                    heart.setVisibility(VISIBLE);
                    boolean saved = library.isFavorite(item.mediaId);
                    heart.setImageResource(saved ? R.drawable.ic_favorite : R.drawable.ic_heart);
                    heart.setContentDescription(host.getString(saved ? R.string.unfavorite : R.string.favorite));
                    heart.setOnClickListener(v -> library.toggleFavorite(item));
                    boolean menu = page == Page.DETAIL || page == Page.QUEUE || page == Page.HISTORY;
                    options.setImageResource(menu ? R.drawable.ic_more : R.drawable.ic_add_list);
                    options.setContentDescription(host.getString(menu ? R.string.more_actions : R.string.add_to_playlist));
                    options.setOnClickListener(v -> options(item));
                }
            }
            return row;
        }
    }
}
