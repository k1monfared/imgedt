package com.imgedt.app;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.Gravity;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import com.imgedt.app.gallery.Album;
import com.imgedt.app.gallery.DateScroller;
import com.imgedt.app.gallery.MediaQuery;
import com.imgedt.app.gallery.PhotoCell;
import com.imgedt.app.gallery.PhotoItem;
import com.imgedt.app.gallery.SelectionModel;
import com.imgedt.app.gallery.ThumbnailLoader;
import com.imgedt.editor.EditorActivity;
import com.imgedt.editor.PhotoHistory;
import com.imgedt.editor.PhotoNavigator;
import com.imgedt.editor.ImageUtils;
import com.imgedt.editor.ShareIntents;
import com.imgedt.editor.Ui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Start screen: a grid of the device's photos, newest first, with albums and
 * Telegram-style numbered multi-select. Tap a photo to edit it; pick several
 * to edit them one by one or share them together.
 *
 * The grid needs photo access. Without it, the system photo picker still works
 * and needs no permission.
 */
public class MainActivity extends Activity {

    private static final int REQUEST_PERMISSION = 1;
    private static final int REQUEST_PICK = 2;
    private static final String PREFS = "gallery";
    private static final String PREF_ASKED = "asked_permission";
    private static final String STATE_SELECTION = "selection";
    private static final String STATE_ALBUM = "album";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final SelectionModel selection = new SelectionModel();
    private final Map<String, PhotoItem> byKey = new HashMap<>();
    private List<Album> albums = Collections.emptyList();
    private Album album;
    private long albumId = Album.ALL;

    private ThumbnailLoader thumbs;
    private GridView grid;
    private DateScroller dateScroller;
    private final java.text.SimpleDateFormat monthYear =
            new java.text.SimpleDateFormat("MMMM yyyy", java.util.Locale.getDefault());
    private PhotoAdapter adapter;
    private TextView albumButton;
    private View accessPanel;
    private TextView accessMessage;
    private TextView allowButton;
    private View partialBanner;
    private View emptyView;
    private LinearLayout selectionBar;
    private TextView selectionCount;
    private TextView shareButton;
    private TextView selectButton;
    /** Picking photos to share or edit together. Off, a tap opens the photo in the editor. */
    private boolean selecting;
    /** Photos edited in the app, by {@link PhotoHistory#keyFor}. */
    private Set<String> edited = Collections.emptySet();
    private static final String STATE_SELECTING = "selecting";

    private ContentObserver observer;
    private boolean mediaChanged = true;
    private boolean loading;
    private MediaQuery.Access lastAccess;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Ui.setupFullscreen(this);
        super.onCreate(savedInstanceState);
        ImageUtils.pruneShareFiles(this);

        if (savedInstanceState != null) {
            ArrayList<String> saved = savedInstanceState.getStringArrayList(STATE_SELECTION);
            selection.setAll(saved);
            selecting = savedInstanceState.getBoolean(STATE_SELECTING) || !selection.isEmpty();
            albumId = savedInstanceState.getLong(STATE_ALBUM, Album.ALL);
        }

        thumbs = new ThumbnailLoader(getContentResolver(), dp(128));
        setContentView(buildLayout());

        observer = new ContentObserver(main) {
            @Override
            public void onChange(boolean selfChange) {
                mediaChanged = true;
            }
        };
        getContentResolver().registerContentObserver(MediaQuery.COLLECTION, true, observer);

        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        if (savedInstanceState == null && MediaQuery.access(this) == MediaQuery.Access.NONE
                && !prefs.getBoolean(PREF_ASKED, false)) {
            requestAccess();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        MediaQuery.Access access = MediaQuery.access(this);
        if (access != lastAccess) mediaChanged = true;
        lastAccess = access;
        updateAccessViews(access);
        if (access != MediaQuery.Access.NONE && mediaChanged) {
            reload();
        } else if (adapter != null) {
            // A photo may have been edited or put back since: refresh the pencil marks.
            Set<String> now = PhotoHistory.keys(getApplicationContext());
            if (!now.equals(edited)) {
                edited = now;
                adapter.notifyDataSetChanged();
            }
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putStringArrayList(STATE_SELECTION, new ArrayList<>(selection.keys()));
        out.putLong(STATE_ALBUM, albumId);
        out.putBoolean(STATE_SELECTING, selecting);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        getContentResolver().unregisterContentObserver(observer);
        thumbs.shutdown();
        main.removeCallbacksAndMessages(null);
    }

    @Override
    public void onBackPressed() {
        if (selecting) {
            stopSelecting();
            return;
        }
        super.onBackPressed();
    }

    // ------------------------------------------------------------ layout

    private View buildLayout() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        root.addView(column, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Top bar: album chooser and Select
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(4), 0, dp(4), 0);
        top.setBackgroundColor(Ui.PANEL);
        albumButton = Ui.textButton(this, getString(R.string.all_photos) + "  ▾");
        albumButton.setTextSize(17);
        albumButton.setOnClickListener(this::showAlbums);
        top.addView(albumButton);
        Ui.addSpacer(top);
        selectButton = Ui.textButton(this, getString(R.string.select));
        selectButton.setOnClickListener(v -> {
            if (selecting) stopSelecting();
            else startSelecting();
        });
        top.addView(selectButton);
        column.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        // Shown when only some photos are allowed (Android 14+)
        LinearLayout banner = new LinearLayout(this);
        banner.setGravity(Gravity.CENTER_VERTICAL);
        banner.setBackgroundColor(0xFF1E2A30);
        banner.setPadding(dp(14), dp(6), dp(4), dp(6));
        TextView bannerText = new TextView(this);
        bannerText.setText(R.string.partial_access);
        bannerText.setTextColor(0xFFDDDDDD);
        bannerText.setTextSize(13);
        banner.addView(bannerText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView change = Ui.textButton(this, getString(R.string.change));
        change.setTextColor(Ui.ACCENT);
        change.setOnClickListener(v -> requestAccess());
        banner.addView(change);
        partialBanner = banner;
        column.addView(banner);

        FrameLayout body = new FrameLayout(this);
        column.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        grid = new GridView(this);
        grid.setNumColumns(GridView.AUTO_FIT);
        grid.setColumnWidth(dp(104));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setHorizontalSpacing(dp(2));
        grid.setVerticalSpacing(dp(2));
        grid.setSelector(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        grid.setClipToPadding(false);
        // The date handle below replaces the plain scroll bar.
        grid.setVerticalScrollBarEnabled(false);
        adapter = new PhotoAdapter();
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((parent, view, position, id) -> onPhotoTapped(adapter.getItem(position)));
        grid.setOnItemLongClickListener((parent, view, position, id) -> {
            if (!selecting) startSelecting();
            toggle(adapter.getItem(position));
            return true;
        });
        body.addView(grid, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Drag handle on the right edge to jump through the photos by date
        dateScroller = new DateScroller(this);
        dateScroller.setHost(new DateScroller.Host() {
            @Override public int count() { return adapter.getCount(); }
            @Override public int visibleCount() { return grid.getChildCount(); }
            @Override public int firstVisible() { return grid.getFirstVisiblePosition(); }
            @Override public void scrollTo(int position) { grid.setSelection(position); }
            @Override public String labelFor(int position) {
                if (album == null || position < 0 || position >= album.photos.size()) return null;
                return monthYear.format(new java.util.Date(album.photos.get(position).date));
            }
        });
        grid.setOnScrollListener(new android.widget.AbsListView.OnScrollListener() {
            private boolean moving;

            @Override public void onScrollStateChanged(android.widget.AbsListView view, int state) {
                moving = state != SCROLL_STATE_IDLE;
                if (moving) dateScroller.onScrolled();
            }

            @Override public void onScroll(android.widget.AbsListView view, int first, int visible, int total) {
                // Only while the person scrolls, not when the grid first lays out.
                if (moving) dateScroller.onScrolled();
            }
        });
        body.addView(dateScroller, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        TextView empty = new TextView(this);
        empty.setText(R.string.no_photos);
        empty.setTextColor(0xFF999999);
        empty.setGravity(Gravity.CENTER);
        emptyView = empty;
        body.addView(empty, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        body.addView(buildAccessPanel(), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        column.addView(buildSelectionBar(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        Ui.padForSystemBars(column);
        return root;
    }

    private View buildAccessPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER);
        panel.setBackgroundColor(Color.BLACK);
        panel.setPadding(dp(32), 0, dp(32), 0);

        TextView title = new TextView(this);
        title.setText(R.string.app_name);
        title.setTextColor(Color.WHITE);
        title.setTextSize(26);
        title.setGravity(Gravity.CENTER);
        panel.addView(title);

        accessMessage = new TextView(this);
        accessMessage.setText(R.string.access_message);
        accessMessage.setTextColor(0xFFBBBBBB);
        accessMessage.setTextSize(15);
        accessMessage.setGravity(Gravity.CENTER);
        accessMessage.setPadding(0, dp(12), 0, dp(24));
        panel.addView(accessMessage);

        allowButton = Ui.textButton(this, getString(R.string.allow_access));
        allowButton.setBackground(Ui.rounded(Ui.ACCENT, dp(22)));
        allowButton.setTextColor(Color.BLACK);
        allowButton.setPadding(dp(28), dp(12), dp(28), dp(12));
        allowButton.setOnClickListener(v -> onAllowTapped());
        panel.addView(allowButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView pick = Ui.textButton(this, getString(R.string.choose_photos));
        pick.setTextColor(Ui.ACCENT);
        pick.setPadding(dp(28), dp(16), dp(28), dp(12));
        pick.setOnClickListener(v -> openSystemPicker());
        panel.addView(pick);

        accessPanel = panel;
        return panel;
    }

    private View buildSelectionBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Ui.PANEL);
        bar.setPadding(dp(4), 0, dp(8), 0);

        TextView clear = Ui.textButton(this, getString(R.string.cancel));
        clear.setOnClickListener(v -> stopSelecting());
        bar.addView(clear);

        selectionCount = new TextView(this);
        selectionCount.setTextColor(Color.WHITE);
        selectionCount.setTextSize(15);
        selectionCount.setGravity(Gravity.CENTER);
        bar.addView(selectionCount, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView edit = Ui.textButton(this, getString(R.string.edit));
        edit.setOnClickListener(v -> {
            if (!selection.isEmpty()) openSelection(selectedUris());
        });
        bar.addView(edit);

        shareButton = Ui.textButton(this, getString(R.string.share));
        shareButton.setTextColor(Color.BLACK);
        shareButton.setBackground(Ui.rounded(Ui.ACCENT, dp(18)));
        shareButton.setOnClickListener(v -> share(selectedUris()));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        lp.leftMargin = dp(4);
        bar.addView(shareButton, lp);

        selectionBar = bar;
        bar.setVisibility(View.GONE);
        return bar;
    }

    // --------------------------------------------------------- photo access

    private void updateAccessViews(MediaQuery.Access access) {
        boolean none = access == MediaQuery.Access.NONE;
        accessPanel.setVisibility(none ? View.VISIBLE : View.GONE);
        partialBanner.setVisibility(access == MediaQuery.Access.PARTIAL ? View.VISIBLE : View.GONE);
        albumButton.setVisibility(none ? View.INVISIBLE : View.VISIBLE);
        if (none) {
            albums = Collections.emptyList();
            album = null;
            byKey.clear();
            selection.clear();
            adapter.notifyDataSetChanged();
            onSelectionChanged();
            boolean blocked = getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(PREF_ASKED, false)
                    && !canAskAgain();
            allowButton.setText(blocked ? R.string.open_settings : R.string.allow_access);
        }
        updateEmpty();
    }

    private boolean canAskAgain() {
        if (Build.VERSION.SDK_INT < 23) return true;
        for (String p : MediaQuery.permissions()) {
            if (shouldShowRequestPermissionRationale(p)) return true;
        }
        return false;
    }

    private void onAllowTapped() {
        boolean asked = getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(PREF_ASKED, false);
        if (asked && !canAskAgain()) {
            // Android won't show the prompt again; the app's settings page is the way back
            Intent settings = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null));
            try {
                startActivity(settings);
            } catch (Exception e) {
                Toast.makeText(this, R.string.settings_failed, Toast.LENGTH_SHORT).show();
            }
            return;
        }
        requestAccess();
    }

    private void requestAccess() {
        if (Build.VERSION.SDK_INT < 23) return;
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(PREF_ASKED, true).apply();
        requestPermissions(MediaQuery.permissions(), REQUEST_PERMISSION);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        if (requestCode != REQUEST_PERMISSION) return;
        MediaQuery.Access access = MediaQuery.access(this);
        lastAccess = access;
        mediaChanged = true;
        updateAccessViews(access);
        if (access != MediaQuery.Access.NONE) reload();
    }

    // ------------------------------------------------------------ loading

    private void reload() {
        if (loading) return;
        loading = true;
        mediaChanged = false;
        new Thread(() -> {
            List<PhotoItem> photos = MediaQuery.load(getContentResolver());
            Set<String> editedKeys = PhotoHistory.keys(getApplicationContext());
            List<Album> grouped = Album.group(photos, getString(R.string.all_photos));
            main.post(() -> {
                loading = false;
                if (isFinishing()) return;
                albums = grouped;
                edited = editedKeys;
                byKey.clear();
                for (PhotoItem p : photos) byKey.put(p.key(), p);
                selection.retainOnly(byKey.keySet());
                showAlbum(albumId);
                onSelectionChanged();
                if (mediaChanged) reload();
            });
        }, "ImgEdtGallery").start();
    }

    private void showAlbum(long id) {
        Album found = null;
        for (Album a : albums) {
            if (a.id == id) found = a;
        }
        if (found == null && !albums.isEmpty()) found = albums.get(0);
        album = found;
        albumId = found != null ? found.id : Album.ALL;
        albumButton.setText((found != null ? found.name : getString(R.string.all_photos)) + "  ▾");
        adapter.notifyDataSetChanged();
        updateEmpty();
    }

    private void updateEmpty() {
        boolean none = accessPanel.getVisibility() == View.VISIBLE;
        boolean empty = album == null || album.photos.isEmpty();
        emptyView.setVisibility(!none && empty && !loading ? View.VISIBLE : View.GONE);
    }

    private void showAlbums(View anchor) {
        if (albums.size() <= 1) return;
        PopupMenu menu = new PopupMenu(this, anchor);
        Menu m = menu.getMenu();
        for (int i = 0; i < albums.size(); i++) {
            Album a = albums.get(i);
            m.add(Menu.NONE, i, i, a.name + "  (" + a.photos.size() + ")");
        }
        menu.setOnMenuItemClickListener(item -> {
            showAlbum(albums.get(item.getItemId()).id);
            grid.setSelection(0);
            return true;
        });
        menu.show();
    }

    // ---------------------------------------------------------- selection

    private void startSelecting() {
        selecting = true;
        onSelectionChanged();
    }

    private void stopSelecting() {
        selecting = false;
        selection.clear();
        onSelectionChanged();
    }

    private void onPhotoTapped(PhotoItem p) {
        if (selecting) {
            toggle(p);
            return;
        }
        Uri uri = MediaQuery.uriFor(p.id);
        // The editor swipes through the photos in this album, in the grid's order.
        ArrayList<Uri> order = new ArrayList<>();
        if (album != null) {
            for (PhotoItem item : album.photos) order.add(MediaQuery.uriFor(item.id));
        }
        PhotoNavigator.setPhotos(order);
        Intent editor = new Intent(this, EditorActivity.class);
        editor.putExtra(EditorActivity.EXTRA_IMAGE_URI, uri);
        editor.setData(uri);
        startActivity(editor);
    }

    private void toggle(PhotoItem p) {
        if (!selection.toggle(p.key())) {
            Toast.makeText(this, getString(R.string.selection_limit, selection.max()),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        onSelectionChanged();
    }

    private void onSelectionChanged() {
        int n = selection.size();
        if (n > 0) selecting = true;
        selectionBar.setVisibility(selecting ? View.VISIBLE : View.GONE);
        selectButton.setText(selecting ? R.string.cancel : R.string.select);
        selectionCount.setText(n > 0 ? getResources().getQuantityString(R.plurals.selected_count, n, n)
                : getString(R.string.select_hint));
        shareButton.setEnabled(n > 0);
        shareButton.setAlpha(n > 0 ? 1f : 0.4f);
        shareButton.setText(n > 1 ? getString(R.string.share_count, n) : getString(R.string.share));
        adapter.notifyDataSetChanged();
    }

    private ArrayList<Uri> selectedUris() {
        ArrayList<Uri> out = new ArrayList<>();
        for (String key : selection.keys()) {
            PhotoItem p = byKey.get(key);
            if (p != null) out.add(MediaQuery.uriFor(p.id));
        }
        return out;
    }

    // ------------------------------------------------------ share and pick

    private void share(List<Uri> uris) {
        Intent send = ShareIntents.build(getContentResolver(), uris);
        if (send == null) return;
        try {
            startActivity(Intent.createChooser(send, getResources().getQuantityString(
                    R.plurals.share_title, uris.size(), uris.size())));
        } catch (Exception e) {
            Toast.makeText(this, R.string.no_share_app, Toast.LENGTH_SHORT).show();
        }
    }

    private void openSelection(ArrayList<Uri> uris) {
        if (uris.isEmpty()) return;
        Intent i = new Intent(this, SelectionActivity.class);
        i.putParcelableArrayListExtra(SelectionActivity.EXTRA_URIS, uris);
        i.setClipData(ShareIntents.clipOf(getContentResolver(), uris));
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(i);
    }

    private void openSystemPicker() {
        Intent intent;
        if (Build.VERSION.SDK_INT >= 33) {
            intent = new Intent(MediaStore.ACTION_PICK_IMAGES);
            intent.setType("image/*");
            int max = Math.min(SelectionModel.DEFAULT_MAX, MediaStore.getPickImagesMaxLimit());
            if (max > 1) intent.putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, max);
        } else {
            intent = new Intent(Intent.ACTION_GET_CONTENT);
            intent.setType("image/*");
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        }
        try {
            startActivityForResult(intent, REQUEST_PICK);
        } catch (Exception e) {
            Toast.makeText(this, R.string.no_picker_app, Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_PICK || resultCode != RESULT_OK) return;
        ArrayList<Uri> picked = new ArrayList<>(ShareIntents.picked(data));
        if (picked.isEmpty()) return;
        if (picked.size() == 1) {
            Intent editor = new Intent(this, EditorActivity.class);
            editor.putExtra(EditorActivity.EXTRA_IMAGE_URI, picked.get(0));
            editor.setData(picked.get(0));
            editor.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(editor);
        } else {
            openSelection(picked);
        }
    }

    // -------------------------------------------------------------- grid

    private final class PhotoAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return album != null ? album.photos.size() : 0;
        }

        @Override
        public PhotoItem getItem(int position) {
            return album.photos.get(position);
        }

        @Override
        public long getItemId(int position) {
            return getItem(position).id;
        }

        @Override
        public boolean hasStableIds() {
            return true;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            PhotoCell cell = convertView instanceof PhotoCell
                    ? (PhotoCell) convertView : new PhotoCell(MainActivity.this);
            PhotoItem p = getItem(position);
            Uri uri = MediaQuery.uriFor(p.id);
            thumbs.load(uri, p.id, p.modified, cell.image);
            cell.setSelectable(selecting);
            cell.setNumber(selection.numberOf(p.key()));
            cell.setEdited(edited.contains(PhotoHistory.keyFor(uri)));
            cell.checkArea().setOnClickListener(v -> toggle(p));
            return cell;
        }
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }
}
