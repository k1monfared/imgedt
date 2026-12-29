package com.imgedt.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.imgedt.app.gallery.AlbumColors;
import com.imgedt.app.gallery.AlbumNames;
import com.imgedt.app.gallery.Folder;
import com.imgedt.app.gallery.FolderCell;
import com.imgedt.app.gallery.MediaQuery;
import com.imgedt.app.gallery.PhotoItem;
import com.imgedt.app.gallery.ThumbnailLoader;
import com.imgedt.editor.Label;
import com.imgedt.editor.Mover;
import com.imgedt.editor.Ui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

/**
 * Choosing an album to move photos into, naming a new one, and what to do when a
 * name is already an album's. The albums show as a grid of their newest photos,
 * sorted by name, after a "New album" tile that looks unlike them.
 */
final class AlbumPicker {

    interface Chosen {
        /** @param dir the folder, such as "Pictures/Trips/"; @param name what to call it */
        void chose(String dir, String name);
    }

    interface Named {
        void named(String name);
    }

    /** One album as the picker shows it. */
    static final class Album {
        final String name;
        final String dir;
        final List<PhotoItem> photos = new ArrayList<>();

        Album(String name, String dir) {
            this.name = name;
            this.dir = dir;
        }
    }

    private final Activity activity;
    private final ThumbnailLoader thumbs;
    private final List<PhotoItem> everything;
    private final AlbumColors colors;

    AlbumPicker(Activity activity, ThumbnailLoader thumbs, List<PhotoItem> everything, AlbumColors colors) {
        this.activity = activity;
        this.thumbs = thumbs;
        this.everything = everything;
        this.colors = colors;
    }

    /** Every place photos can move to, sorted by name, each with its photos newest first. */
    List<Album> albums() {
        Map<String, String> places = Folder.destinations(everything);
        List<Album> out = new ArrayList<>();
        for (Map.Entry<String, String> e : places.entrySet()) {
            Album a = new Album(e.getKey(), e.getValue());
            for (PhotoItem p : everything) {
                if (p.dir.equals(a.dir)) a.photos.add(p);
            }
            Collections.sort(a.photos, (x, y) -> Long.compare(y.date, x.date));
            out.add(a);
        }
        Collections.sort(out, (x, y) -> x.name.compareToIgnoreCase(y.name));
        return out;
    }

    /** The album already called {@code name} or living at {@code dir}, or null. */
    Album existing(String name, String dir) {
        for (Album a : albums()) {
            if (a.name.equalsIgnoreCase(name) || (dir != null && a.dir.equalsIgnoreCase(dir))) return a;
        }
        return null;
    }

    private List<String> names() {
        List<String> out = new ArrayList<>();
        for (Album a : albums()) {
            out.add(a.name);
            String[] parts = a.dir.split("/");
            out.add(parts[parts.length - 1]);
        }
        return out;
    }

    // ------------------------------------------------------------ move to

    /** The grid of albums for moving {@code picked}. */
    void chooseFor(List<PhotoItem> picked, Chosen chosen) {
        final List<Album> albums = albums();
        final AlertDialog[] dialog = new AlertDialog[1];
        GridView grid = new GridView(activity);
        grid.setNumColumns(3);
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setHorizontalSpacing(dp(6));
        grid.setVerticalSpacing(dp(6));
        grid.setPadding(dp(12), dp(8), dp(12), dp(8));
        grid.setClipToPadding(false);
        grid.setSelector(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        grid.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return albums.size() + 1; }
            @Override public Object getItem(int i) { return i == 0 ? null : albums.get(i - 1); }
            @Override public long getItemId(int i) { return i; }
            @Override public int getViewTypeCount() { return 2; }
            @Override public int getItemViewType(int i) { return i == 0 ? 0 : 1; }

            @Override
            public View getView(int i, View convert, ViewGroup parent) {
                if (i == 0) return convert != null ? convert : newAlbumTile();
                Album a = albums.get(i - 1);
                FolderCell cell = convert instanceof FolderCell ? (FolderCell) convert : new FolderCell(activity);
                cell.setPicked(false, false);
                cell.show(a.name, a.photos.size());
                cell.setColor(colors.colorOf(a.dir));
                if (!a.photos.isEmpty()) {
                    PhotoItem cover = a.photos.get(0);
                    thumbs.load(MediaQuery.uriFor(cover.id), cover.id, cover.modified, cell.image);
                } else {
                    cell.image.setImageDrawable(null);
                }
                return cell;
            }
        });
        grid.setOnItemClickListener((parent, view, i, id) -> {
            dialog[0].dismiss();
            if (i == 0) {
                nameNew(picked, chosen);
            } else {
                Album a = albums.get(i - 1);
                chosen.chose(a.dir, a.name);
            }
        });
        int rows = (albums.size() + 1 + 2) / 3;
        int tile = (activity.getResources().getDisplayMetrics().widthPixels * 8 / 10) / 3;
        FrameLayout box = new FrameLayout(activity);
        box.addView(grid, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                Math.min(rows * (tile + dp(6)) + dp(16), dp(440))));
        dialog[0] = new AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(R.string.move_to)
                .setView(box)
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** A dashed tile with a plus, so it can't be taken for an album. */
    private View newAlbumTile() {
        FrameLayout tile = new FrameLayout(activity) {
            @Override
            protected void onMeasure(int w, int h) {
                super.onMeasure(w, w);
            }
        };
        GradientDrawable border = new GradientDrawable();
        border.setColor(0x14FFFFFF);
        border.setCornerRadius(dp(8));
        border.setStroke(dp(2), Ui.ACCENT, dp(6), dp(4));
        tile.setBackground(border);
        LinearLayout inside = new LinearLayout(activity);
        inside.setOrientation(LinearLayout.VERTICAL);
        inside.setGravity(Gravity.CENTER);
        TextView plus = new Label(activity);
        plus.setText("+");
        plus.setTextSize(34);
        plus.setTextColor(Ui.ACCENT);
        plus.setGravity(Gravity.CENTER);
        inside.addView(plus);
        TextView label = new Label(activity);
        label.setText(R.string.new_album);
        label.setTextSize(13);
        label.setTextColor(Ui.ACCENT);
        label.setGravity(Gravity.CENTER);
        inside.addView(label);
        tile.addView(inside, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        tile.setContentDescription(activity.getString(R.string.new_album));
        return tile;
    }

    /** Names a new album for {@code picked}, then settles a name that is taken. */
    private void nameNew(List<PhotoItem> picked, Chosen chosen) {
        askName(activity.getString(R.string.new_album), "", picked, activity.getString(R.string.move), name -> {
            Album there = existing(name, "Pictures/" + name + "/");
            if (there == null) {
                chosen.chose("Pictures/" + name + "/", name);
                return;
            }
            String free = AlbumNames.nextFree(name, names());
            whenTaken(there, free, () -> chosen.chose(there.dir, there.name),
                    () -> chosen.chose("Pictures/" + free + "/", free));
        });
    }

    // --------------------------------------------------------------- names

    /**
     * Asks for an album name. Each word starts with a capital, which the keyboard lets
     * be changed word by word. A button puts the photos' date where the cursor is.
     *
     * @param photos the photos the album is for, whose dates the button uses
     */
    void askName(String title, String initial, List<PhotoItem> photos, String action, Named named) {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        EditText input = new EditText(activity);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        input.setHint(R.string.album_name);
        input.setText(initial);
        input.setSelection(input.getText().length());
        box.addView(input, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        List<Long> dates = new ArrayList<>();
        for (PhotoItem p : photos) dates.add(p.date);
        final String date = AlbumNames.dateLabel(dates, System.currentTimeMillis(), TimeZone.getDefault());
        TextView insert = Ui.textButton(activity, activity.getString(R.string.insert_date, date));
        insert.setTextColor(Ui.ACCENT);
        insert.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        insert.setPadding(0, dp(8), 0, dp(8));
        insert.setContentDescription(activity.getString(R.string.insert_date, date));
        insert.setOnClickListener(v -> {
            String now = input.getText().toString();
            int a = input.getSelectionStart(), b = input.getSelectionEnd();
            if (a < 0) a = b = now.length();
            String next = AlbumNames.insertAt(now, a, b, date);
            input.setText(next);
            input.setSelection(Math.min(next.length(), AlbumNames.cursorAfter(now, a, b, date)));
            input.requestFocus();
        });
        box.addView(insert);

        AlertDialog dialog = new AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(title)
                .setView(box)
                .setPositiveButton(action, null)
                .setNegativeButton(R.string.cancel, null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = Mover.albumName(input.getText().toString());
            if (name == null) {
                Toast.makeText(activity, R.string.bad_album_name, Toast.LENGTH_SHORT).show();
                return;
            }
            dialog.dismiss();
            named.named(name);
        }));
        dialog.show();
        input.requestFocus();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
    }

    // --------------------------------------------------------- name taken

    /**
     * Says an album with that name exists and shows what is in it, one photo at a time
     * with a swipe to the next, so the person can add to it or make a new one.
     *
     * @param free the name a new album would get instead, such as "Trip 2"
     */
    void whenTaken(Album there, String free, Runnable addToIt, Runnable makeNew) {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        TextView text = new Label(activity);
        text.setTextColor(0xFFDDDDDD);
        text.setTextSize(15);
        text.setText(activity.getResources().getQuantityString(R.plurals.album_exists,
                there.photos.size(), there.name, there.photos.size()));
        box.addView(text);

        final ThumbnailLoader big = new ThumbnailLoader(activity.getContentResolver(), dp(320));
        final int[] at = {0};
        FrameLayout frame = new FrameLayout(activity);
        frame.setBackgroundColor(0xFF1E1E1E);
        final ImageView photo = new ImageView(activity);
        photo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        frame.addView(photo, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        final TextView count = new Label(activity);
        count.setTextColor(Color.WHITE);
        count.setTextSize(12);
        count.setBackground(Ui.rounded(0x99000000, dp(10)));
        count.setPadding(dp(8), dp(2), dp(8), dp(2));
        FrameLayout.LayoutParams countLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        countLp.bottomMargin = dp(8);
        frame.addView(count, countLp);
        LinearLayout.LayoutParams frameLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(240));
        frameLp.topMargin = dp(12);
        box.addView(frame, frameLp);
        TextView hint = new Label(activity);
        hint.setTextColor(0xFF8A8A8E);
        hint.setTextSize(12);
        hint.setText(R.string.album_swipe_hint);
        hint.setPadding(0, dp(6), 0, 0);
        if (there.photos.size() > 1) box.addView(hint);

        final Runnable showAt = () -> {
            if (there.photos.isEmpty()) {
                photo.setImageDrawable(null);
                count.setVisibility(View.GONE);
                return;
            }
            PhotoItem p = there.photos.get(at[0]);
            Uri uri = MediaQuery.uriFor(p.id);
            big.load(uri, p.id, p.modified, photo);
            count.setText((at[0] + 1) + " / " + there.photos.size());
            frame.setContentDescription(activity.getString(R.string.album_photo_of,
                    at[0] + 1, there.photos.size()));
        };
        showAt.run();
        final int slop = ViewConfiguration.get(activity).getScaledTouchSlop();
        final float[] downX = {0};
        frame.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                downX[0] = e.getX();
                return true;
            }
            if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                float dx = e.getX() - downX[0];
                if (Math.abs(dx) > slop * 3 && !there.photos.isEmpty()) {
                    int next = at[0] + (dx < 0 ? 1 : -1);
                    if (next >= 0 && next < there.photos.size()) {
                        at[0] = next;
                        showAt.run();
                    }
                }
                return true;
            }
            return true;
        });

        AlertDialog dialog = new AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(R.string.album_exists_title)
                .setView(box)
                .setPositiveButton(activity.getString(R.string.album_add_to, there.name), (d, w) -> addToIt.run())
                .setNeutralButton(activity.getString(R.string.album_make_new, free), (d, w) -> makeNew.run())
                .setNegativeButton(R.string.cancel, null)
                .create();
        dialog.setOnDismissListener(d -> big.shutdown());
        dialog.show();
    }

    private int dp(float v) {
        return Ui.dp(activity, v);
    }
}
