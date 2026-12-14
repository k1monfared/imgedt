package com.imgedt.app;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

import com.imgedt.editor.EditorActivity;
import com.imgedt.editor.PhotoNavigator;
import com.imgedt.editor.Picks;
import com.imgedt.editor.ShareIntents;

import java.util.List;

/**
 * Receives photos shared from other apps and hands them to the editor. It stays
 * underneath while editing, so the read access the other app gave lasts.
 */
public class SelectionActivity extends Activity {

    private static final int REQUEST_EDIT = 1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) return; // the editor is already on top
        List<Uri> uris = ShareIntents.incoming(getIntent());
        if (uris.isEmpty()) {
            Toast.makeText(this, R.string.open_failed, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        Picks.MODEL.clear();
        if (uris.size() > 1) {
            for (Uri u : uris) Picks.MODEL.toggle(u.toString());
        }
        PhotoNavigator.setPhotos(uris);
        Intent editor = new Intent(this, EditorActivity.class);
        editor.putExtra(EditorActivity.EXTRA_IMAGE_URI, uris.get(0));
        // Another app's photos are never written over.
        editor.putExtra(EditorActivity.EXTRA_COPY_ONLY, true);
        editor.setData(uris.get(0));
        editor.setClipData(ShareIntents.clipOf(getContentResolver(), uris));
        editor.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivityForResult(editor, REQUEST_EDIT);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        Picks.MODEL.clear();
        finish();
    }
}
