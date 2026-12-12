package com.imgedt.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Parcelable;
import android.provider.MediaStore;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.imgedt.editor.EditorActivity;

/**
 * Start screen. Opens a photo with the system photo picker, which needs no
 * storage permission, or takes one handed over by another app.
 */
public class MainActivity extends Activity {

    private static final int REQUEST_PICK_IMAGE = 1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(0xFF121212);

        TextView title = new TextView(this);
        title.setText(R.string.app_name);
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, 0, 0, dp(32));
        root.addView(title);

        TextView pickBtn = new TextView(this);
        pickBtn.setText("Open photo");
        pickBtn.setTextColor(Color.WHITE);
        pickBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        pickBtn.setBackgroundColor(0xFF1976D2);
        pickBtn.setPadding(dp(32), dp(14), dp(32), dp(14));
        pickBtn.setGravity(Gravity.CENTER);
        pickBtn.setOnClickListener(v -> openPicker());
        root.addView(pickBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(root);

        if (savedInstanceState == null) handleIncoming(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncoming(intent);
    }

    private void handleIncoming(Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        Uri uri = null;
        String action = intent.getAction();
        if (Intent.ACTION_SEND.equals(action)) {
            Parcelable p = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (p instanceof Uri) uri = (Uri) p;
        } else if (Intent.ACTION_EDIT.equals(action) || Intent.ACTION_VIEW.equals(action)) {
            uri = intent.getData();
        }
        if (uri != null) openEditor(uri, intent.getFlags());
    }

    private void openPicker() {
        Intent intent;
        if (Build.VERSION.SDK_INT >= 33) {
            intent = new Intent(MediaStore.ACTION_PICK_IMAGES);
            intent.setType("image/*");
        } else {
            intent = new Intent(Intent.ACTION_GET_CONTENT);
            intent.setType("image/*");
            intent.addCategory(Intent.CATEGORY_OPENABLE);
        }
        try {
            startActivityForResult(intent, REQUEST_PICK_IMAGE);
        } catch (Exception e) {
            Toast.makeText(this, "No app found to pick photos", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_PICK_IMAGE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            openEditor(data.getData(), Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }
    }

    private void openEditor(Uri uri, int incomingFlags) {
        Intent editor = new Intent(this, EditorActivity.class);
        editor.putExtra(EditorActivity.EXTRA_IMAGE_URI, uri);
        editor.setData(uri);
        // Pass on read access we were given for this photo
        editor.addFlags(incomingFlags & Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(editor);
    }

    private int dp(float value) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                getResources().getDisplayMetrics());
    }
}
