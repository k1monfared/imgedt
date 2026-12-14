package com.imgedt.editor;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.text.format.Formatter;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.imgedt.editor.metadata.MetadataList;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * The metadata window, with Delete and Scramble at the top. Below them, for one photo,
 * everything it carries; for several, how many are original, scrambled and erased.
 */
public final class MetadataDialog {

    private final Activity activity;
    private final List<Uri> photos;
    private final LinearLayout body;
    private final Button delete, scramble;
    private AlertDialog dialog;

    /**
     * @param starting run just before the photos are changed
     * @param done     run afterwards; the window then shows the new state
     */
    public static void show(Activity activity, WriteAccess access, List<Uri> uris,
                            Runnable starting, Runnable done) {
        if (uris.isEmpty()) return;
        new MetadataDialog(activity, access, uris, starting, done);
    }

    private MetadataDialog(Activity activity, WriteAccess access, List<Uri> uris,
                           Runnable starting, Runnable done) {
        this.activity = activity;
        this.photos = new ArrayList<>(uris);

        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        int side = Ui.dp(activity, 20);
        column.setPadding(side, Ui.dp(activity, 8), side, 0);

        LinearLayout buttons = new LinearLayout(activity);
        delete = new Button(activity, null, android.R.attr.buttonStyle);
        delete.setText("Delete");
        scramble = new Button(activity, null, android.R.attr.buttonStyle);
        scramble.setText("Scramble");
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        buttons.addView(delete, half);
        buttons.addView(scramble, half);
        column.addView(buttons);

        body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(body);
        column.addView(scroll);

        Runnable before = () -> {
            enable(false);
            starting.run();
        };
        Runnable after = () -> {
            done.run();
            if (dialog != null && dialog.isShowing()) load();
        };
        delete.setOnClickListener(v -> MetadataTool.ask(activity, access, current(), false, before, after));
        scramble.setOnClickListener(v -> MetadataTool.ask(activity, access, current(), true, before, after));

        dialog = new AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(photos.size() == 1 ? "Metadata" : "Metadata of " + photos.size() + " photos")
                .setView(column)
                .setNegativeButton("Close", null)
                .show();
        load();
    }

    /** Where the photos are now: an edit may have moved one into a copy. */
    private List<Uri> current() {
        List<Uri> out = new ArrayList<>();
        for (Uri u : photos) out.add(SaveQueue.resolve(u));
        return out;
    }

    private void enable(boolean on) {
        delete.setEnabled(on);
        scramble.setEnabled(on);
    }

    private void load() {
        enable(false);
        final Context app = activity.getApplicationContext();
        SaveQueue.afterWrites(() -> {
            final List<Uri> now = current();
            final List<MetadataList.Group> groups = new ArrayList<>();
            if (now.size() == 1) {
                Uri uri = now.get(0);
                MetadataList.Group file = new MetadataList.Group("Status");
                long size = describe(app, uri, file);
                file.entries.add(0, new String[]{"Metadata", word(MetadataState.of(app, uri, size))});
                groups.add(file);
                try (InputStream in = app.getContentResolver().openInputStream(ImageUtils.unredacted(app, uri))) {
                    if (in == null) throw new IOException("Could not read " + uri);
                    groups.addAll(MetadataList.read(in));
                } catch (IOException | RuntimeException | OutOfMemoryError e) {
                    file.entries.add(new String[]{"Details", "Couldn't be read"});
                }
            } else {
                int[] count = new int[MetadataState.State.values().length];
                for (Uri u : now) count[MetadataState.of(app, u, size(app, u)).ordinal()]++;
                MetadataList.Group status = new MetadataList.Group("Status");
                for (MetadataState.State s : MetadataState.State.values()) {
                    if (count[s.ordinal()] > 0) {
                        status.entries.add(new String[]{word(s), String.valueOf(count[s.ordinal()])});
                    }
                }
                groups.add(status);
            }
            new Handler(Looper.getMainLooper()).post(() -> {
                fill(groups);
                enable(true);
            });
        });
    }

    private void fill(List<MetadataList.Group> groups) {
        body.removeAllViews();
        for (MetadataList.Group group : groups) {
            TextView name = new TextView(activity);
            name.setText(group.name);
            name.setTextColor(Ui.ACCENT);
            name.setTextSize(13);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            name.setPadding(0, Ui.dp(activity, 14), 0, Ui.dp(activity, 4));
            body.addView(name);
            for (String[] entry : group.entries) {
                TextView line = new TextView(activity);
                line.setText(entry[0] + ": " + entry[1]);
                line.setTextColor(Color.WHITE);
                line.setTextSize(13);
                line.setTextIsSelectable(true);
                body.addView(line);
            }
        }
    }

    static String word(MetadataState.State state) {
        switch (state) {
            case ERASED: return "Erased";
            case SCRAMBLED: return "Scrambled";
            default: return "Original";
        }
    }

    private static long size(Context app, Uri uri) {
        return describe(app, uri, null);
    }

    /** Adds the file's name and size to {@code into}, and returns the size, or 0. */
    private static long describe(Context app, Uri uri, MetadataList.Group into) {
        try (Cursor c = app.getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, null, null, null)) {
            if (c == null || !c.moveToFirst()) return 0;
            long size = c.getLong(1);
            if (into != null) {
                into.entries.add(new String[]{"File name", String.valueOf(c.getString(0))});
                into.entries.add(new String[]{"File size", Formatter.formatFileSize(app, size)});
            }
            return size;
        } catch (RuntimeException e) {
            return 0;
        }
    }
}
