package com.imgedt.app;

import com.imgedt.editor.Backup;
import com.imgedt.editor.MetadataDialog;
import com.imgedt.editor.MetadataState;
import com.imgedt.editor.Label;
import k1pp.K1Settings;
import android.content.pm.PackageManager;
import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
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
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.imgedt.app.gallery.AlbumColors;
import com.imgedt.app.gallery.DragSelect;
import com.imgedt.app.gallery.Folder;
import com.imgedt.app.gallery.GridZoom;
import com.imgedt.app.gallery.FolderCell;
import com.imgedt.app.gallery.DateScroller;
import com.imgedt.app.gallery.MediaQuery;
import com.imgedt.app.gallery.PhotoCell;
import com.imgedt.app.gallery.PhotoItem;
import com.imgedt.editor.Deleter;
import com.imgedt.editor.ManageMedia;
import com.imgedt.editor.EditClipboard;
import com.imgedt.editor.Mover;
import com.imgedt.editor.Paster;
import com.imgedt.editor.WriteAccess;
import com.imgedt.editor.Picks;
import com.imgedt.editor.SaveConsent;
import com.imgedt.editor.SaveQueue;
import com.imgedt.editor.SelectionModel;
import com.imgedt.app.gallery.ThumbnailLoader;
import com.imgedt.editor.EditorActivity;
import com.imgedt.editor.PhotoHistory;
import com.imgedt.editor.PhotoNavigator;
import com.imgedt.editor.ImageUtils;
import com.imgedt.editor.ShareIntents;
import com.imgedt.editor.tour.Tour;
import com.imgedt.editor.Ui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Start screen: the device's photos, newest first, either all in one list or by folder,
 * with numbered multi-select. Tap a photo to edit it; pick several to
 * share, move, delete or paste edits onto them.
 *
 * The grid needs photo access. Without it, the system photo picker still works
 * and needs no permission.
 */
public class MainActivity extends Activity {

    private static final int REQUEST_PERMISSION = 1;
    private static final int REQUEST_PICK = 2;
    private static final int REQUEST_TOGETHER = 110;
    private static final int REQUEST_LOCATION = 3;
    private static final int REQUEST_MANAGE_MEDIA = 4;
    private static final int REQUEST_EXPORT = 5;
    private static final int REQUEST_IMPORT = 6;
    private static final String PREF_EXPORT_ORIGINALS = "export_originals";
    private static final String STATE_SETTINGS = "settings";
    private static final String PREF_LOCATION_ASKED = "media_location_asked";
    private static final String PREFS = "gallery";
    private static final String PREF_ASKED = "asked_permission";
    private static final String STATE_SELECTION = "selection";
    private static final String STATE_FOLDER = "folder";
    private static final String PREF_FOLDERS = "folders_view"; // before there were three views
    private static final String PREF_VIEW = "gallery_view";
    private static final int VIEW_ALL = 0, VIEW_FOLDERS = 1, VIEW_ALBUMS = 2;
    private static final String PREF_COLUMNS = "grid_columns";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final SelectionModel selection = Picks.MODEL;
    private SaveConsent consent;
    private Deleter deleter;
    private final SaveQueue.Listener saves = new SaveQueue.Listener() {
        @Override public void onSaved(Uri uri) { refreshAfterSave(); }
        @Override public void onMoved(Uri from, Uri to) {
            selection.replace(from.toString(), to.toString());
            refreshAfterSave();
        }
        @Override public void onFailed(Uri uri, String message) {
            Toast.makeText(MainActivity.this, message, Toast.LENGTH_SHORT).show();
        }
    };
    private final Map<String, PhotoItem> byKey = new HashMap<>();
    private List<PhotoItem> photos = Collections.emptyList();
    private Folder tree = Folder.tree(photos);
    /** What the grid holds: photos, and in the folder view also folders. */
    private List<Object> shown = Collections.emptyList();
    private int view;
    /** The open folder in the folder view, "" for the top. */
    private String folderKey = "";
    /** Where the grid was in each folder above the open one. */
    private final java.util.ArrayDeque<Integer> scrolled = new java.util.ArrayDeque<>();
    private WriteAccess writeAccess;

    private ThumbnailLoader thumbs;
    private GridView grid;
    private ScaleGestureDetector pinch;
    private boolean pinching;
    private int columns; // 0 until the person pinches: as many as fit
    private float pinchSpan;
    private int thumbSize;
    private DateScroller dateScroller;
    private final java.text.SimpleDateFormat monthYear =
            new java.text.SimpleDateFormat("MMMM yyyy", java.util.Locale.getDefault());
    private PhotoAdapter adapter;
    private View viewSwitch, folderBar;
    private TextView foldersButton, albumsButton, allButton, folderName;
    private View accessPanel;
    private TextView accessMessage;
    private TextView allowButton;
    private View partialBanner;
    private View emptyView;
    private LinearLayout selectionBar;
    private TextView selectionCount;
    /** What the last paste did, with Undo or Redo. */
    private View pasteBar;
    private TextView pasteText, pasteStep;
    /** What the last move or delete did, with Undo. */
    private View undoBar;
    private TextView undoText, undoButton;
    private final Runnable hideUndo = () -> { if (undoBar != null) undoBar.setVisibility(View.GONE); };
    /** The colors of the albums, for the dots in All photos. */
    private AlbumColors albumColors = new AlbumColors(Collections.<PhotoItem>emptyList());
    /** A folder to bring into view once the gallery has reloaded, after a move. */
    private String scrollToDir;
    private View tabBar;
    private TextView photosTab, settingsTab;
    private View settingsPage;
    private TextView manageMediaState;
    private boolean onSettings;
    private boolean askingPermission;
    /** Picking photos to share or edit together. Off, a tap opens the photo in the editor. */
    /** Photos edited in the app, by {@link PhotoHistory#keyFor}. */
    private Set<String> edited = Collections.emptySet();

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
            folderKey = savedInstanceState.getString(STATE_FOLDER, "");
            onSettings = savedInstanceState.getBoolean(STATE_SETTINGS);
        }

        consent = new SaveConsent(this);
        writeAccess = new WriteAccess(this);
        view = getSharedPreferences(PREFS, MODE_PRIVATE).getInt(PREF_VIEW,
                getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(PREF_FOLDERS, false) ? VIEW_FOLDERS : VIEW_ALL);
        deleter = new Deleter(this, gone -> {
            for (Uri u : gone) {
                if (selection.isSelected(u.toString())) selection.toggle(u.toString());
            }
            mediaChanged = true;
            reload();
            onSelectionChanged();
            if (!gone.isEmpty() && Deleter.canRestore()) {
                final List<Uri> back = new ArrayList<>(gone);
                showUndo(getResources().getQuantityString(R.plurals.deleted, back.size(), back.size()),
                        () -> deleter.restore(back, restored -> {
                            Toast.makeText(getApplicationContext(), getResources().getQuantityString(
                                    R.plurals.restored, restored.size(), restored.size()), Toast.LENGTH_SHORT).show();
                            refreshAfterSave();
                        }));
            }
        });
        columns = getSharedPreferences(PREFS, MODE_PRIVATE).getInt(PREF_COLUMNS, 0);
        sizeThumbnails();
        View root = buildLayout();
        setContentView(root);
        Ui.installTooltips(root);
        showTab(onSettings);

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
        SaveQueue.addListener(saves);
        SaveQueue.addListener(consent);
        // Anything edited but not yet written into its photo is written now, once
        // the photos' location can be read, so that saving doesn't drop it.
        // One question at a time: location first, then "Media management", then saving.
        if (!askForMediaLocation() && !offerManageMedia()) SaveQueue.flush(this);
        refreshSettings();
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
        if (adapter != null) onSelectionChanged();
        showLastViewed();
        offerTour();
    }

    /** After swiping through photos in the editor, the last one shown is in view here. */
    private void showLastViewed() {
        Uri last = PhotoNavigator.takeLastShown();
        if (last == null || adapter == null) return;
        String key = last.toString();
        for (int i = 0; i < shown.size(); i++) {
            Object item = shown.get(i);
            if (item instanceof PhotoItem && MediaQuery.uriFor(((PhotoItem) item).id).toString().equals(key)) {
                scrollIntoView(i);
                return;
            }
        }
    }

    /** The gallery's part of the tour, once there are photos to show it on. */
    private void offerTour() {
        if (onSettings || !selection.isEmpty() || !folderKey.isEmpty()
                || MediaQuery.access(this) == MediaQuery.Access.NONE) {
            return;
        }
        Tour.show(this, Tour.GALLERY, java.util.Arrays.asList(
                new Tour.Step(getString(R.string.tour_views_title),
                        getString(R.string.tour_views_body), foldersButton, albumsButton, allButton),
                new Tour.Step(getString(R.string.tour_pick_title),
                        getString(R.string.tour_pick_body), grid),
                new Tour.Step(getString(R.string.tour_size_title),
                        getString(R.string.tour_size_body), grid),
                new Tour.Step(getString(R.string.tour_settings_title),
                        getString(R.string.tour_settings_body), settingsTab)));
    }

    private void replayTour() {
        Tour.reset(this);
        folderKey = "";
        scrolled.clear();
        showTab(false);
        updateAccessViews(MediaQuery.access(this));
        showItems();
        offerTour();
    }

    @Override
    protected void onPause() {
        super.onPause();
        SaveQueue.removeListener(saves);
        SaveQueue.removeListener(consent);
    }

    /** Asks once. It belongs to the same group as photo access, so Android doesn't show a second question. */
    private boolean askForMediaLocation() {
        if (Build.VERSION.SDK_INT < 29 || MediaQuery.access(this) == MediaQuery.Access.NONE
                || checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION)
                == PackageManager.PERMISSION_GRANTED
                || getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(PREF_LOCATION_ASKED, false)) {
            return false;
        }
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(PREF_LOCATION_ASKED, true).apply();
        askingPermission = true;
        requestPermissions(new String[]{Manifest.permission.ACCESS_MEDIA_LOCATION}, REQUEST_LOCATION);
        return true;
    }

    /** Suggested on the first run, once photo access is settled. */
    private boolean offerManageMedia() {
        if (askingPermission || MediaQuery.access(this) == MediaQuery.Access.NONE) return false;
        return ManageMedia.offer(this, ManageMedia.FIRST_RUN, REQUEST_MANAGE_MEDIA,
                () -> SaveQueue.flush(this));
    }

    private void refreshAfterSave() {
        mediaChanged = true;
        if (MediaQuery.access(this) != MediaQuery.Access.NONE) reload();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putStringArrayList(STATE_SELECTION, new ArrayList<>(selection.keys()));
        out.putString(STATE_FOLDER, folderKey);
        out.putBoolean(STATE_SETTINGS, onSettings);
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
        if (Tour.dismiss(this)) return;
        if (!selection.isEmpty()) {
            stopSelecting();
            return;
        }
        if (onSettings) {
            showTab(false);
            return;
        }
        if (!folderKey.isEmpty()) {
            goUp();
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

        column.addView(buildTopBar(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        // Shown when only some photos are allowed (Android 14+)
        LinearLayout banner = new LinearLayout(this);
        banner.setGravity(Gravity.CENTER_VERTICAL);
        banner.setBackgroundColor(0xFF1E2A30);
        banner.setPadding(dp(14), dp(6), dp(4), dp(6));
        TextView bannerText = new Label(this);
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
        grid.setNumColumns(columns > 0 ? columns : GridView.AUTO_FIT);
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
        grid.setOnItemClickListener((parent, view, position, id) -> {
            Object item = adapter.getItem(position);
            if (item instanceof Folder) openFolder((Folder) item);
            else onPhotoTapped((PhotoItem) item);
        });
        grid.setOnItemLongClickListener((parent, view, position, id) -> {
            Object item = adapter.getItem(position);
            if (item instanceof PhotoItem) startDrag(position, (PhotoItem) item);
            else toggleFolder((Folder) item);
            return true;
        });
        grid.setOnTouchListener(this::gridTouch);
        grid.setMotionEventSplittingEnabled(false);
        pinch = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScaleBegin(ScaleGestureDetector d) {
                pinchSpan = d.getCurrentSpan();
                return true;
            }

            @Override
            public boolean onScale(ScaleGestureDetector d) {
                int now = grid.getNumColumns();
                int next = pinchSpan > 0 ? GridZoom.columns(now, d.getCurrentSpan() / pinchSpan) : now;
                if (next != now) {
                    pinchSpan = d.getCurrentSpan();
                    showColumns(next);
                }
                return true;
            }
        });
        pinch.setQuickScaleEnabled(false); // tap then drag is not a pinch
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
                if (position < 0 || position >= shown.size()) return null;
                Object item = shown.get(position);
                long date = item instanceof Folder ? ((Folder) item).newest() : ((PhotoItem) item).date;
                return monthYear.format(new java.util.Date(date));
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

        TextView empty = new Label(this);
        empty.setText(R.string.no_photos);
        empty.setTextColor(0xFF999999);
        empty.setGravity(Gravity.CENTER);
        emptyView = empty;
        body.addView(empty, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        body.addView(buildAccessPanel(), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        column.addView(buildPasteBar(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        column.addView(buildUndoBar(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // The picking bar takes the tabs' place, so the grid keeps its size.
        FrameLayout bottom = new FrameLayout(this);
        bottom.addView(buildTabBar(), matchParent());
        bottom.addView(buildSelectionBar(), matchParent());
        column.addView(bottom, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        // Covers the album bar and the grid, above the tabs.
        settingsPage = buildSettings();
        FrameLayout.LayoutParams settingsLp = matchParent();
        settingsLp.bottomMargin = dp(56);
        FrameLayout pages = new FrameLayout(this);
        pages.addView(column, matchParent());
        pages.addView(settingsPage, settingsLp);
        root.addView(pages, matchParent());

        Ui.padForSystemBars(pages);
        return root;
    }

    private View buildAccessPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER);
        panel.setBackgroundColor(Color.BLACK);
        panel.setPadding(dp(32), 0, dp(32), 0);

        TextView title = new Label(this);
        title.setText(R.string.app_name);
        title.setTextColor(Color.WHITE);
        title.setTextSize(26);
        title.setGravity(Gravity.CENTER);
        panel.addView(title);

        accessMessage = new Label(this);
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
        bar.setPadding(dp(4), 0, dp(4), 0);

        bar.addView(barButton(com.imgedt.editor.R.drawable.ic_close, R.string.cancel,
                v -> stopSelecting()));

        selectionCount = new Label(this);
        selectionCount.setTextColor(0xFF999999);
        selectionCount.setTextSize(12);
        selectionCount.setSingleLine(true);
        selectionCount.setPadding(dp(4), 0, dp(4), 0);
        bar.addView(selectionCount, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        bar.addView(barButton(com.imgedt.editor.R.drawable.ic_tab_tune, R.string.edit_together,
                v -> editTogether()));
        bar.addView(barButton(R.drawable.ic_move, R.string.move, v -> chooseFolder()));
        bar.addView(barButton(R.drawable.ic_delete, R.string.delete, v -> deleter.delete(selectedUris())));
        bar.addView(barButton(com.imgedt.editor.R.drawable.ic_share, R.string.share,
                v -> share(selectedUris())));
        bar.addView(barButton(com.imgedt.editor.R.drawable.ic_more, R.string.more, this::showPickedMenu));

        selectionBar = bar;
        bar.setVisibility(View.GONE);
        return bar;
    }

    private ImageView barButton(int icon, int name, View.OnClickListener then) {
        ImageView button = Ui.iconButton(this, icon);
        button.setContentDescription(getString(name));
        button.setOnClickListener(then);
        button.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        return button;
    }

    private static FrameLayout.LayoutParams matchParent() {
        return new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    // ------------------------------------------------------ tabs and settings

    private View buildTabBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setBackgroundColor(Ui.PANEL);
        photosTab = Ui.textButton(this, getString(R.string.photos));
        photosTab.setOnClickListener(v -> showTab(false));
        settingsTab = Ui.textButton(this, getString(R.string.settings));
        settingsTab.setOnClickListener(v -> showTab(true));
        for (TextView tab : new TextView[]{photosTab, settingsTab}) {
            bar.addView(tab, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        }
        tabBar = bar;
        return bar;
    }

    private View buildSettings() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Color.BLACK);
        page.setClickable(true);

        TextView title = new Label(this);
        title.setText(R.string.settings);
        title.setTextColor(Color.WHITE);
        title.setTextSize(20);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setPadding(dp(16), 0, dp(16), 0);
        title.setBackgroundColor(Ui.PANEL);
        page.addView(title, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(16), dp(14), dp(16), dp(14));
        TextView name = new Label(this);
        name.setText(R.string.manage_media);
        name.setTextColor(Color.WHITE);
        name.setTextSize(16);
        row.addView(name);
        manageMediaState = new Label(this);
        manageMediaState.setTextColor(0xFF9A9A9E);
        manageMediaState.setTextSize(13);
        manageMediaState.setPadding(0, dp(4), 0, 0);
        row.addView(manageMediaState);
        row.setOnClickListener(v -> openManageMedia());
        row.setEnabled(ManageMedia.available());

        // The About and Support sections are the shared ones from the k1pp kit, in this app's colors.
        K1Settings.Colors k1Colors = new K1Settings.Colors(Color.WHITE, 0xFF9A9A9E, Ui.ACCENT, 0x0FFFFFFF);
        LinearLayout items = new LinearLayout(this);
        items.setOrientation(LinearLayout.VERTICAL);
        items.addView(K1Settings.about(this, getString(R.string.app_name), versionName(), "imgedt", k1Colors));
        items.addView(row);
        items.addView(settingsRow(R.string.export_backup, R.string.export_backup_about, v -> chooseExport()));
        items.addView(settingsRow(R.string.import_backup, R.string.import_backup_about, v -> chooseImport()));
        items.addView(settingsRow(R.string.replay_tour, R.string.replay_tour_about, v -> replayTour()));
        items.addView(K1Settings.support(this, getString(R.string.app_name), k1Colors));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(items);
        page.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        return page;
    }

    private View settingsRow(int title, int about, View.OnClickListener then) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(16), dp(14), dp(16), dp(14));
        TextView name = new Label(this);
        name.setText(title);
        name.setTextColor(Color.WHITE);
        name.setTextSize(16);
        row.addView(name);
        TextView text = new Label(this);
        text.setText(about);
        text.setTextColor(0xFF9A9A9E);
        text.setTextSize(13);
        text.setPadding(0, dp(4), 0, 0);
        row.addView(text);
        row.setOnClickListener(then);
        return row;
    }

    // --------------------------------------------------------------- backup

    /** Originals are left out unless ticked: they can make the file very large. */
    private void chooseExport() {
        final boolean[] originals = {false};
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(R.string.export_backup)
                .setMultiChoiceItems(new String[]{getString(R.string.include_originals)}, originals,
                        (d, i, on) -> originals[i] = on)
                .setPositiveButton(R.string.export, (d, w) -> {
                    getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                            .putBoolean(PREF_EXPORT_ORIGINALS, originals[0]).apply();
                    String day = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                            .format(new java.util.Date());
                    startForFile(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip")
                            .putExtra(Intent.EXTRA_TITLE, "imgedt-backup-" + day + ".zip"), REQUEST_EXPORT);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void chooseImport() {
        startForFile(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("application/zip"), REQUEST_IMPORT);
    }

    private void startForFile(Intent intent, int request) {
        try {
            startActivityForResult(intent.addCategory(Intent.CATEGORY_OPENABLE), request);
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.no_file_app, Toast.LENGTH_SHORT).show();
        }
    }

    private void exportTo(Uri file) {
        final android.content.Context app = getApplicationContext();
        final boolean originals = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getBoolean(PREF_EXPORT_ORIGINALS, false);
        Toast.makeText(this, R.string.exporting, Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            String text;
            try (java.io.OutputStream out = app.getContentResolver().openOutputStream(file)) {
                if (out == null) throw new java.io.IOException("No stream");
                int n = Backup.export(app, out, originals);
                text = app.getResources().getQuantityString(R.plurals.exported, n, n);
            } catch (java.io.IOException | RuntimeException e) {
                text = app.getString(R.string.export_failed);
            }
            tellLater(app, text);
        }, "ImgEdtBackup").start();
    }

    private void importFrom(Uri file) {
        final android.content.Context app = getApplicationContext();
        Toast.makeText(this, R.string.importing, Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            String text;
            try (java.io.InputStream in = app.getContentResolver().openInputStream(file)) {
                if (in == null) throw new java.io.IOException("No stream");
                Backup.Result r = Backup.restore(app, in);
                text = app.getString(R.string.imported, r.restored, r.captionsOnly, r.kept, r.missing);
            } catch (java.io.IOException | RuntimeException e) {
                text = app.getString(R.string.import_failed);
            }
            tellLater(app, text);
        }, "ImgEdtBackup").start();
    }

    private void tellLater(android.content.Context app, String text) {
        runOnUiThread(() -> {
            Toast.makeText(app, text, Toast.LENGTH_LONG).show();
            if (!isFinishing()) refreshAfterSave();
        });
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "?";
        }
    }

    private void showTab(boolean settings) {
        onSettings = settings;
        settingsPage.setVisibility(settings ? View.VISIBLE : View.GONE);
        photosTab.setTextColor(settings ? Color.WHITE : Ui.ACCENT);
        settingsTab.setTextColor(settings ? Ui.ACCENT : Color.WHITE);
        if (settings) refreshSettings();
    }

    private void refreshSettings() {
        manageMediaState.setText(!ManageMedia.available() ? R.string.manage_media_unavailable
                : ManageMedia.isOn(this) ? R.string.manage_media_on : R.string.manage_media_off);
    }

    private void openManageMedia() {
        try {
            startActivity(ManageMedia.settingsIntent(this));
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.settings_failed, Toast.LENGTH_SHORT).show();
        }
    }

    // --------------------------------------------------------- photo access

    private void updateAccessViews(MediaQuery.Access access) {
        boolean none = access == MediaQuery.Access.NONE;
        accessPanel.setVisibility(none ? View.VISIBLE : View.GONE);
        partialBanner.setVisibility(access == MediaQuery.Access.PARTIAL ? View.VISIBLE : View.GONE);
        // Inside a folder or album the way back is shown in the tabs' place.
        viewSwitch.setVisibility(none ? View.INVISIBLE : folderKey.isEmpty() ? View.VISIBLE : View.GONE);
        if (none) {
            photos = Collections.emptyList();
            tree = Folder.tree(photos);
            byKey.clear();
            selection.clear();
            showItems();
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
        askingPermission = true;
        requestPermissions(MediaQuery.permissions(), REQUEST_PERMISSION);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        consent.onRequestPermissionsResult(requestCode, results);
        writeAccess.onRequestPermissionsResult(requestCode, results);
        askingPermission = false;
        if (requestCode != REQUEST_PERMISSION) return;
        MediaQuery.Access access = MediaQuery.access(this);
        lastAccess = access;
        mediaChanged = true;
        updateAccessViews(access);
        if (access != MediaQuery.Access.NONE) reload();
        offerTour();
    }

    // ------------------------------------------------------------ loading

    private void reload() {
        if (loading) return;
        loading = true;
        mediaChanged = false;
        new Thread(() -> {
            List<PhotoItem> found = MediaQuery.load(getContentResolver());
            Set<String> editedKeys = PhotoHistory.keys(getApplicationContext());
            purgeHistories();
            Folder grouped = Folder.tree(found);
            main.post(() -> {
                loading = false;
                if (isFinishing()) return;
                photos = found;
                tree = grouped;
                edited = editedKeys;
                albumColors = new AlbumColors(found);
                byKey.clear();
                for (PhotoItem p : found) byKey.put(MediaQuery.uriFor(p.id).toString(), p);
                // Photos from the system picker aren't in this list: leave them picked.
                List<String> gone = new ArrayList<>();
                for (String key : selection.keys()) {
                    if (key.startsWith(MediaQuery.COLLECTION.toString()) && !byKey.containsKey(key)) gone.add(key);
                }
                for (String key : gone) selection.toggle(key);
                showItems();
                onSelectionChanged();
                bringPendingIntoView();
                if (mediaChanged) reload();
            });
        }, "ImgEdtGallery").start();
    }

    /** Drops the history of photos deleted for good, not those waiting in the trash. */
    private void purgeHistories() {
        if (Build.VERSION.SDK_INT < 30 || MediaQuery.access(this) != MediaQuery.Access.FULL) return;
        for (Uri uri : PhotoHistory.all(getApplicationContext())) {
            if (!"media".equals(uri.getAuthority())) continue;
            Bundle query = new Bundle();
            query.putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE);
            query.putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE);
            try (android.database.Cursor c = getContentResolver().query(uri,
                    new String[]{MediaStore.MediaColumns._ID}, query, null)) {
                if (c != null && c.getCount() == 0) PhotoHistory.forget(getApplicationContext(), uri);
            } catch (RuntimeException ignored) {
                // Can't tell: keep it.
            }
        }
    }

    // ------------------------------------------------------- views and folders

    /** "Browse", "Albums" and "All photos" at the top, or the way back out of an open folder. */
    private View buildTopBar() {
        FrameLayout top = new FrameLayout(this);
        top.setBackgroundColor(Ui.PANEL);

        LinearLayout views = new LinearLayout(this);
        views.setGravity(Gravity.CENTER_VERTICAL);
        views.setPadding(dp(4), 0, dp(4), 0);
        foldersButton = Ui.textButton(this, getString(R.string.folders));
        foldersButton.setTextSize(17);
        foldersButton.setOnClickListener(v -> showView(VIEW_FOLDERS));
        views.addView(foldersButton);
        albumsButton = Ui.textButton(this, getString(R.string.albums));
        albumsButton.setTextSize(17);
        albumsButton.setOnClickListener(v -> showView(VIEW_ALBUMS));
        views.addView(albumsButton);
        allButton = Ui.textButton(this, getString(R.string.all_photos));
        allButton.setTextSize(17);
        allButton.setOnClickListener(v -> showView(VIEW_ALL));
        views.addView(allButton);
        viewSwitch = views;
        top.addView(views, matchParent());

        LinearLayout open = new LinearLayout(this);
        open.setGravity(Gravity.CENTER_VERTICAL);
        open.setPadding(dp(4), 0, dp(4), 0);
        ImageView back = Ui.iconButton(this, com.imgedt.editor.R.drawable.ic_back);
        back.setContentDescription(getString(R.string.back));
        back.setOnClickListener(v -> goUp());
        open.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        folderName = new Label(this);
        folderName.setTextColor(Color.WHITE);
        folderName.setTextSize(17);
        folderName.setSingleLine(true);
        folderName.setEllipsize(android.text.TextUtils.TruncateAt.END);
        folderName.setPadding(dp(8), 0, dp(8), 0);
        open.addView(folderName);
        folderBar = open;
        folderBar.setVisibility(View.GONE);
        top.addView(open, matchParent());
        return top;
    }

    private void showView(int chosen) {
        view = chosen;
        folderKey = "";
        scrolled.clear();
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt(PREF_VIEW, chosen).apply();
        showItems();
        grid.setSelection(0);
    }

    private void openFolder(Folder folder) {
        scrolled.push(grid.getFirstVisiblePosition());
        folderKey = folder.key;
        showItems();
        grid.setSelection(0);
    }

    private void goUp() {
        String left = folderKey;
        int slash = view == VIEW_ALBUMS ? -1 : folderKey.lastIndexOf('/'); // albums don't nest
        folderKey = slash < 0 ? "" : folderKey.substring(0, slash);
        showItems();
        Integer at = scrolled.poll();
        grid.setSelection(at != null ? at : 0);
        // The album just left stays in view, even when the grid changed while it was open.
        for (int i = 0; i < shown.size(); i++) {
            if (shown.get(i) instanceof Folder && ((Folder) shown.get(i)).key.equals(left)) {
                scrollIntoView(i);
                break;
            }
        }
    }

    /** Fills the grid for the view and folder now chosen. */
    private void showItems() {
        Folder open = null;
        if (view == VIEW_FOLDERS) {
            // A folder emptied by a move or a delete is gone: show the one above it.
            while ((open = tree.find(folderKey)) == null) {
                folderKey = folderKey.substring(0, Math.max(0, folderKey.lastIndexOf('/')));
            }
            shown = open.items();
        } else if (view == VIEW_ALBUMS) {
            List<Folder> albums = tree.albums(getString(R.string.camera));
            for (Folder album : albums) {
                if (album.key.equals(folderKey)) open = album;
            }
            if (open == null) folderKey = "";
            shown = open != null ? open.items() : new ArrayList<Object>(albums);
        } else {
            shown = new ArrayList<>(photos);
        }
        boolean inside = !folderKey.isEmpty();
        folderBar.setVisibility(inside ? View.VISIBLE : View.GONE);
        viewSwitch.setVisibility(inside ? View.GONE : View.VISIBLE);
        if (inside) folderName.setText(open.name);
        foldersButton.setTextColor(view == VIEW_FOLDERS ? Ui.ACCENT : Color.WHITE);
        albumsButton.setTextColor(view == VIEW_ALBUMS ? Ui.ACCENT : Color.WHITE);
        allButton.setTextColor(view == VIEW_ALL ? Ui.ACCENT : Color.WHITE);
        adapter.notifyDataSetChanged();
        updateEmpty();
    }

    private void updateEmpty() {
        boolean none = accessPanel.getVisibility() == View.VISIBLE;
        emptyView.setVisibility(!none && shown.isEmpty() && !loading ? View.VISIBLE : View.GONE);
    }

    // ---------------------------------------------------------- selection

    private void stopSelecting() {
        selection.clear();
        onSelectionChanged();
    }

    private static List<String> keysIn(Folder folder) {
        List<String> keys = new ArrayList<>();
        for (PhotoItem p : folder.all()) keys.add(MediaQuery.uriFor(p.id).toString());
        return keys;
    }

    /** Picks every photo of an album or folder, or lets them all go when all are picked. */
    private void toggleFolder(Folder folder) {
        List<String> keys = keysIn(folder);
        if (selection.containsAll(keys)) {
            selection.removeAll(keys);
        } else if (!selection.addAll(keys)) {
            Toast.makeText(this, getString(R.string.selection_limit, selection.max()),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        onSelectionChanged();
    }

    private void onPhotoTapped(PhotoItem p) {
        openEditor(MediaQuery.uriFor(p.id), swipeOrder());
    }

    /**
     * The photos the editor swipes through: those on screen, picked or not. When some
     * picks are from elsewhere, all photos, so each of them can be swiped from.
     */
    private List<Uri> swipeOrder() {
        List<Uri> order = urisIn(shown);
        if (!order.containsAll(selectedUris())) order = urisIn(photos);
        return order;
    }

    private static List<Uri> urisIn(List<?> items) {
        List<Uri> out = new ArrayList<>();
        for (Object item : items) {
            if (item instanceof PhotoItem) out.add(MediaQuery.uriFor(((PhotoItem) item).id));
        }
        return out;
    }

    private void openEditor(Uri uri, List<Uri> order) {
        PhotoNavigator.setPhotos(order);
        Intent editor = new Intent(this, EditorActivity.class);
        editor.putExtra(EditorActivity.EXTRA_IMAGE_URI, uri);
        editor.setData(uri);
        editor.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(editor);
    }

    private void toggle(PhotoItem p) {
        if (!selection.toggle(MediaQuery.uriFor(p.id).toString())) {
            Toast.makeText(this, getString(R.string.selection_limit, selection.max()),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        onSelectionChanged();
    }

    private void onSelectionChanged() {
        int n = selection.size();
        selectionBar.setVisibility(n > 0 ? View.VISIBLE : View.GONE);
        tabBar.setVisibility(n > 0 ? View.GONE : View.VISIBLE);
        selectionCount.setText(n > 0 ? getResources().getQuantityString(R.plurals.selected_count, n, n) : "");
        refreshCircles();
    }

    /**
     * Renumbers the circles on screen in place. Redrawing the whole grid would cancel
     * the touch of a finger that is sliding across them.
     */
    private void refreshCircles() {
        for (int i = 0; i < grid.getChildCount(); i++) {
            View child = grid.getChildAt(i);
            // Each cell knows its photo. After the list changes, the cells on screen
            // keep their old places until the next layout, so position says nothing.
            if (child instanceof PhotoCell && child.getTag() instanceof String) {
                ((PhotoCell) child).setSelectable(showCircles());
                ((PhotoCell) child).setNumber(selection.numberOf((String) child.getTag()));
            } else if (child instanceof FolderCell && child.getTag() instanceof Folder) {
                FolderCell cell = (FolderCell) child;
                cell.setPicked(showCircles(), selection.containsAll(keysIn((Folder) child.getTag())));
            }
        }
    }

    /** Circles show once a photo is picked, and stay while a finger is still sliding. */
    private boolean showCircles() {
        return !selection.isEmpty() || slid;
    }

    private ArrayList<Uri> selectedUris() {
        ArrayList<Uri> out = new ArrayList<>();
        for (String key : selection.keys()) out.add(Uri.parse(key));
        return out;
    }

    /** A finger dragged from a circle picks, or unpicks, every photo it passes. */
    private boolean slidePick(PhotoItem start, View circle, MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                slideY = e.getRawY();
                slideX = e.getRawX();
                slid = false;
                grid.requestDisallowInterceptTouchEvent(false);
                return false;
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getRawX() - slideX, dy = e.getRawY() - slideY;
                if (!slid) {
                    // Sideways starts a slide; straight up or down still scrolls.
                    if (Math.abs(dx) < dp(12) || Math.abs(dx) < Math.abs(dy)) return false;
                    slid = true;
                    grid.requestDisallowInterceptTouchEvent(true);
                    drag = new DragSelect(selection,
                            !selection.isSelected(MediaQuery.uriFor(start.id).toString()));
                    dragFrom = positionAt(slideX, slideY);
                }
                dragTo(e.getRawX(), e.getRawY());
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!slid) return false; // a plain tap goes on to the click listener
                slid = false;
                circle.setPressed(false);
                endDrag();
                return true;
            default:
                return false;
        }
    }

    /** A long press picks the photo, or unpicks it, and the same finger can carry on. */
    private void startDrag(int position, PhotoItem p) {
        boolean picking = !selection.isSelected(MediaQuery.uriFor(p.id).toString());
        drag = new DragSelect(selection, picking);
        dragFrom = position;
        coverTo(position);
    }

    /** Two fingers resize the grid; one may be dragging out a selection. */
    private boolean gridTouch(View v, MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) pinching = false;
        pinch.onTouchEvent(e);
        if (!pinching && e.getPointerCount() > 1) {
            pinching = true;
            if (drag != null) endDrag();
            // The grid may be scrolling or waiting for a long press: call that off.
            MotionEvent cancel = MotionEvent.obtain(e);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            grid.onTouchEvent(cancel);
            cancel.recycle();
        }
        return pinching || dragPick(v, e);
    }

    private void showColumns(int next) {
        int first = grid.getFirstVisiblePosition();
        columns = next;
        grid.setNumColumns(next);
        grid.setSelection(first);
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt(PREF_COLUMNS, next).apply();
        sizeThumbnails();
        adapter.notifyDataSetChanged();
    }

    /** Thumbnails large enough for the tiles, so two across aren't blurry. */
    private void sizeThumbnails() {
        int tile = columns > 0 ? getResources().getDisplayMetrics().widthPixels / columns : 0;
        int size = Math.max(dp(128), tile);
        if (size == thumbSize) return;
        if (thumbs != null) thumbs.shutdown();
        thumbSize = size;
        thumbs = new ThumbnailLoader(getContentResolver(), size);
    }

    /** The grid's touches while a long press is being dragged. */
    private boolean dragPick(View v, MotionEvent e) {
        if (drag == null) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                endDrag(); // left over from a finger whose lift never arrived
                return false;
            case MotionEvent.ACTION_MOVE:
                dragTo(e.getRawX(), e.getRawY());
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                endDrag();
                return false;
            default:
                return false;
        }
    }

    private void dragTo(float rawX, float rawY) {
        dragX = rawX;
        dragY = rawY;
        coverTo(positionAt(rawX, rawY));
        // Held near the top or bottom, the grid scrolls on so the run can grow.
        int[] origin = new int[2];
        grid.getLocationOnScreen(origin);
        float y = rawY - origin[1];
        int direction = y < dp(64) ? -1 : y > grid.getHeight() - dp(64) ? 1 : 0;
        boolean running = scrolling != 0;
        scrolling = direction;
        if (direction != 0 && !running) grid.post(dragScroll);
    }

    private final Runnable dragScroll = new Runnable() {
        @Override
        public void run() {
            if (drag == null || scrolling == 0) return;
            grid.scrollListBy(scrolling * dp(8));
            coverTo(positionAt(dragX, dragY));
            grid.postDelayed(this, 16);
        }
    };

    private void coverTo(int position) {
        if (drag == null || dragFrom < 0 || position < 0) return;
        List<String> range = new ArrayList<>();
        int step = position >= dragFrom ? 1 : -1;
        for (int i = dragFrom; i != position + step; i += step) {
            Object item = adapter.getItem(i);
            if (item instanceof PhotoItem) range.add(MediaQuery.uriFor(((PhotoItem) item).id).toString());
        }
        drag.cover(range);
        onSelectionChanged();
    }

    private void endDrag() {
        drag = null;
        scrolling = 0;
        grid.removeCallbacks(dragScroll);
        onSelectionChanged();
    }

    private int positionAt(float rawX, float rawY) {
        int[] origin = new int[2];
        grid.getLocationOnScreen(origin);
        return grid.pointToPosition(Math.round(rawX - origin[0]), Math.round(rawY - origin[1]));
    }

    private void showPickedMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        Menu m = menu.getMenu();
        m.add(0, 1, 1, R.string.paste_edits).setEnabled(EditClipboard.get(this) != null);
        m.add(0, 2, 2, R.string.copy);
        m.add(0, 3, 3, R.string.metadata);
        final String album = pickedAlbumDir();
        if (album != null) m.add(0, 4, 4, R.string.rename_album);
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) pasteEdits();
            else if (item.getItemId() == 2) copySelected();
            else if (item.getItemId() == 4) renameAlbum(album);
            else showMetadata();
            return true;
        });
        menu.show();
    }

    private void showMetadata() {
        MetadataDialog.show(this, writeAccess, pickedInGallery(),
                this::stopSelecting, this::refreshAfterSave);
    }

    /** The picked photos that are in the gallery: only those can move or take pasted edits. */
    private List<Uri> pickedInGallery() {
        List<Uri> out = new ArrayList<>();
        for (String key : selection.keys()) {
            if (byKey.containsKey(key)) out.add(Uri.parse(key));
        }
        return out;
    }

    private AlbumPicker albumPicker() {
        return new AlbumPicker(this, thumbs, photos, albumColors);
    }

    private List<PhotoItem> pickedItems() {
        List<PhotoItem> out = new ArrayList<>();
        for (Uri u : pickedInGallery()) {
            PhotoItem p = byKey.get(u.toString());
            if (p != null) out.add(p);
        }
        return out;
    }

    private void chooseFolder() {
        albumPicker().chooseFor(pickedItems(), this::moveTo);
    }

    private void moveTo(String dir, String name) {
        List<Uri> picked = pickedInGallery();
        writeAccess.request(picked, () -> {
            // Anything not yet written goes into the photos before they move.
            for (Uri u : picked) SaveQueue.save(this, u);
            stopSelecting();
            Mover.moveTracked(this, picked, dir, (from, failed) -> {
                int moved = from.size();
                if (failed > 0) {
                    Toast.makeText(getApplicationContext(), getResources().getQuantityString(
                            R.plurals.move_failed, failed, failed), Toast.LENGTH_SHORT).show();
                }
                if (moved > 0) {
                    showUndo(getResources().getQuantityString(R.plurals.moved, moved, moved, name),
                            () -> putBack(from));
                }
                scrollToDir = dir;
                refreshAfterSave();
            });
        });
    }

    /** The Undo of a move: every photo goes back to where it was. */
    private void putBack(Map<Uri, Mover.Place> from) {
        writeAccess.request(new ArrayList<>(from.keySet()), () -> Mover.putBack(this, from, (back, failed) -> {
            Toast.makeText(getApplicationContext(), failed > 0
                    ? getResources().getQuantityString(R.plurals.move_failed, failed, failed)
                    : getResources().getQuantityString(R.plurals.moved_back, back.size(), back.size()),
                    Toast.LENGTH_SHORT).show();
            refreshAfterSave();
        }));
    }

    /**
     * The folder whose photos are exactly the picked ones, so the pick is that album,
     * or null. The camera can't be renamed.
     */
    private String pickedAlbumDir() {
        List<PhotoItem> picked = pickedItems();
        if (picked.isEmpty() || picked.size() != selection.size()) return null;
        String dir = picked.get(0).dir;
        for (PhotoItem p : picked) {
            if (!p.dir.equals(dir)) return null;
        }
        if (AlbumColors.isCamera(dir) || !(dir.startsWith("Pictures/") || dir.startsWith("DCIM/"))) return null;
        int inIt = 0;
        for (PhotoItem p : photos) {
            if (p.dir.equals(dir)) inIt++;
        }
        return inIt == picked.size() ? dir : null;
    }

    /** Renames the picked album, which moves its photos into a folder of the new name. */
    private void renameAlbum(String dir) {
        String trimmed = dir.substring(0, dir.length() - 1);
        int slash = trimmed.lastIndexOf('/');
        final String parent = trimmed.substring(0, slash + 1);
        final String old = trimmed.substring(slash + 1);
        final AlbumPicker picker = albumPicker();
        picker.askName(getString(R.string.rename_album), old, pickedItems(), getString(R.string.rename), name -> {
            if (name.equals(old)) return;
            String target = parent + name + "/";
            AlbumPicker.Album there = name.equalsIgnoreCase(old) ? null : picker.existing(name, target);
            if (there == null) {
                moveTo(target, name);
                return;
            }
            List<String> taken = new ArrayList<>();
            for (AlbumPicker.Album a : picker.albums()) taken.add(a.name);
            String free = com.imgedt.app.gallery.AlbumNames.nextFree(name, taken);
            picker.whenTaken(there, free, () -> moveTo(there.dir, there.name),
                    () -> moveTo(parent + free + "/", free));
        });
    }

    /** After a move, shows the album the photos went to, if the view has its tile. */
    private void bringPendingIntoView() {
        String dir = scrollToDir;
        if (dir == null || view == VIEW_ALL) {
            scrollToDir = null;
            return;
        }
        scrollToDir = null;
        for (int i = 0; i < shown.size(); i++) {
            Object item = shown.get(i);
            if (!(item instanceof Folder)) continue;
            for (PhotoItem p : ((Folder) item).all()) {
                if (p.dir.equals(dir)) {
                    scrollIntoView(i);
                    return;
                }
            }
        }
    }

    /** Scrolls so the grid's item {@code index} can be seen, if it can't now. */
    private void scrollIntoView(final int index) {
        grid.post(() -> {
            if (index < 0 || index >= adapter.getCount()) return;
            int first = grid.getFirstVisiblePosition(), last = grid.getLastVisiblePosition();
            if (index < first || index > last || grid.getChildCount() == 0) grid.setSelection(index);
        });
    }

    private void pasteEdits() {
        EditClipboard.Clip clip = EditClipboard.get(this);
        List<Uri> picked = pickedInGallery();
        if (clip == null || picked.isEmpty()) return;
        Paster.confirm(this, picked.size(), clip, () -> applyEdits(picked, clip));
    }

    /** Opens the editor on the picked photos; what is changed there goes to all of them. */
    private void editTogether() {
        ArrayList<Uri> picked = new ArrayList<>(pickedInGallery());
        if (picked.isEmpty()) return;
        PhotoNavigator.setPhotos(picked);
        Intent editor = new Intent(this, EditorActivity.class);
        editor.putExtra(EditorActivity.EXTRA_IMAGE_URI, picked.get(0));
        editor.putExtra(EditorActivity.EXTRA_TOGETHER, picked);
        startActivityForResult(editor, REQUEST_TOGETHER);
    }

    private void applyTogether(Intent result) {
        List<Uri> uris = result.getParcelableArrayListExtra(EditorActivity.EXTRA_TOGETHER);
        applyEdits(uris, EditClipboard.Clip.from(result));
    }

    private void applyEdits(List<Uri> uris, EditClipboard.Clip clip) {
        writeAccess.request(uris, () -> {
            stopSelecting();
            pasteBar.setVisibility(View.GONE);
            Paster.paste(this, uris, clip, (changes, failed) -> {
                showPasted(changes, false, failed);
                refreshAfterSave();
            });
        });
    }

    /** Says what a paste did, or that it was taken back, with the button to reverse that. */
    private void showPasted(List<Paster.Change> changes, boolean undone, int failed) {
        if (isFinishing()) return;
        int n = changes.size();
        String text = getResources().getQuantityString(undone ? R.plurals.paste_undone : R.plurals.pasted, n, n);
        if (failed > 0) {
            text += ". " + getResources().getQuantityString(R.plurals.paste_failed, failed, failed);
        }
        pasteText.setText(text);
        pasteStep.setText(undone ? R.string.redo : R.string.undo);
        pasteStep.setVisibility(n > 0 ? View.VISIBLE : View.GONE);
        pasteStep.setOnClickListener(v -> stepPaste(changes, undone));
        pasteBar.setVisibility(View.VISIBLE);
    }

    private void stepPaste(List<Paster.Change> changes, boolean redo) {
        List<Uri> uris = new ArrayList<>();
        for (Paster.Change c : changes) uris.add(c.uri);
        writeAccess.request(uris, () -> {
            pasteStep.setVisibility(View.GONE);
            Paster.step(this, changes, redo, (moved, failed) -> {
                showPasted(moved, !redo, failed);
                refreshAfterSave();
            });
        });
    }

    private View buildPasteBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(0xFF1E2A30);
        bar.setPadding(dp(14), dp(2), dp(4), dp(2));

        pasteText = new Label(this);
        pasteText.setTextColor(0xFFDDDDDD);
        pasteText.setTextSize(14);
        bar.addView(pasteText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        pasteStep = Ui.textButton(this, getString(R.string.undo));
        pasteStep.setTextColor(Ui.ACCENT);
        bar.addView(pasteStep);

        TextView close = Ui.textButton(this, getString(R.string.done));
        close.setOnClickListener(v -> bar.setVisibility(View.GONE));
        bar.addView(close);

        bar.setVisibility(View.GONE);
        pasteBar = bar;
        return bar;
    }

    private View buildUndoBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(0xFF1E2A30);
        bar.setPadding(dp(14), dp(2), dp(4), dp(2));
        undoText = new Label(this);
        undoText.setTextColor(0xFFDDDDDD);
        undoText.setTextSize(14);
        bar.addView(undoText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        undoButton = Ui.textButton(this, getString(R.string.undo));
        undoButton.setTextColor(Ui.ACCENT);
        bar.addView(undoButton);
        TextView close = Ui.textButton(this, getString(R.string.done));
        close.setOnClickListener(v -> bar.setVisibility(View.GONE));
        bar.addView(close);
        bar.setVisibility(View.GONE);
        undoBar = bar;
        return bar;
    }

    /** Says what was just done, with an Undo, for a while. */
    private void showUndo(String text, Runnable undo) {
        undoText.setText(text);
        undoButton.setOnClickListener(v -> {
            undoBar.setVisibility(View.GONE);
            main.removeCallbacks(hideUndo);
            undo.run();
        });
        undoBar.setVisibility(View.VISIBLE);
        main.removeCallbacks(hideUndo);
        main.postDelayed(hideUndo, 12000);
    }

    private void copySelected() {
        final ArrayList<Uri> uris = selectedUris();
        final int[] left = {uris.size()};
        final int[] made = {0};
        for (Uri u : uris) {
            SaveQueue.copy(this, u, copy -> {
                if (copy != null) made[0]++;
                if (--left[0] > 0) return;
                Toast.makeText(getApplicationContext(), made[0] == uris.size()
                        ? getResources().getQuantityString(R.plurals.copies_saved, made[0], made[0])
                        : getString(R.string.save_failed), Toast.LENGTH_SHORT).show();
                refreshAfterSave();
            });
        }
        stopSelecting();
    }

    // ------------------------------------------------------ share and pick

    private void share(List<Uri> uris) {
        for (Uri u : uris) SaveQueue.save(this, u);
        SaveQueue.whenDone(() -> {
            if (isFinishing()) return;
            List<Uri> current = new ArrayList<>();
            for (Uri u : uris) current.add(SaveQueue.resolve(u));
            Intent send = ShareIntents.build(getContentResolver(), current);
            if (send == null) return;
            if (current.size() == 1) {
                String caption = PhotoHistory.caption(this, current.get(0));
                if (!caption.isEmpty()) send.putExtra(Intent.EXTRA_TEXT, caption);
            }
            try {
                startActivity(Intent.createChooser(send, getResources().getQuantityString(
                        R.plurals.share_title, current.size(), current.size())));
            } catch (Exception e) {
                Toast.makeText(this, R.string.no_share_app, Toast.LENGTH_SHORT).show();
            }
        });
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
        consent.onActivityResult(requestCode, resultCode);
        writeAccess.onActivityResult(requestCode, resultCode);
        deleter.onActivityResult(requestCode, resultCode);
        if ((requestCode == REQUEST_EXPORT || requestCode == REQUEST_IMPORT)
                && resultCode == RESULT_OK && data != null && data.getData() != null) {
            if (requestCode == REQUEST_EXPORT) exportTo(data.getData());
            else importFrom(data.getData());
        }
        if (requestCode == REQUEST_TOGETHER && resultCode == RESULT_OK && data != null) applyTogether(data);
        if (requestCode != REQUEST_PICK || resultCode != RESULT_OK) return;
        ArrayList<Uri> picked = new ArrayList<>(ShareIntents.picked(data));
        if (picked.isEmpty()) return;
        if (picked.size() > 1) {
            selection.clear();
            for (Uri u : picked) selection.toggle(u.toString());
        }
        openEditor(picked.get(0), picked);
    }

    // -------------------------------------------------------------- grid

    private final class PhotoAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return shown.size();
        }

        @Override
        public Object getItem(int position) {
            return shown.get(position);
        }

        @Override
        public long getItemId(int position) {
            Object item = shown.get(position);
            // Photo ids are positive, so folders take negative ones.
            return item instanceof Folder ? -1L - (((Folder) item).key.hashCode() & 0xFFFFFFFFL)
                    : ((PhotoItem) item).id;
        }

        @Override
        public boolean hasStableIds() {
            return true;
        }

        @Override
        public int getViewTypeCount() {
            return 2;
        }

        @Override
        public int getItemViewType(int position) {
            return shown.get(position) instanceof Folder ? 1 : 0;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            Object item = shown.get(position);
            if (item instanceof Folder) {
                Folder folder = (Folder) item;
                FolderCell cell = convertView instanceof FolderCell
                        ? (FolderCell) convertView : new FolderCell(MainActivity.this);
                PhotoItem cover = folder.cover();
                thumbs.load(MediaQuery.uriFor(cover.id), cover.id, cover.modified, cell.image);
                cell.show(folder.name, folder.count());
                cell.setColor(view == VIEW_ALBUMS ? albumColors.colorOf(cover.dir) : 0);
                cell.setTag(folder);
                cell.setPicked(showCircles(), showCircles() && selection.containsAll(keysIn(folder)));
                cell.checkArea().setOnClickListener(v -> toggleFolder(folder));
                return cell;
            }
            PhotoCell cell = convertView instanceof PhotoCell
                    ? (PhotoCell) convertView : new PhotoCell(MainActivity.this);
            PhotoItem p = (PhotoItem) item;
            Uri uri = MediaQuery.uriFor(p.id);
            cell.setTag(uri.toString());
            thumbs.load(uri, p.id, p.modified, cell.image);
            cell.setSelectable(showCircles());
            cell.setNumber(selection.numberOf(uri.toString()));
            cell.setEdited(edited.contains(PhotoHistory.keyFor(uri)));
            cell.setAlbumColor(view == VIEW_ALL ? albumColors.colorOf(p.dir) : 0);
            cell.setMetadataState(MetadataState.of(MainActivity.this, uri, p.size));
            cell.checkArea().setOnClickListener(v -> toggle(p));
            cell.checkArea().setOnTouchListener((v, e) -> slidePick(p, v, e));
            return cell;
        }
    }

    private boolean slid;
    private float slideX, slideY;
    /** The run being picked by a dragged finger, or null. */
    private DragSelect drag;
    private int dragFrom, scrolling;
    private float dragX, dragY;

    private int dp(float v) {
        return Ui.dp(this, v);
    }
}
