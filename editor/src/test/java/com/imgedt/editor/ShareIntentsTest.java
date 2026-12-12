package com.imgedt.editor;

import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Parcelable;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
// Robolectric 4.12 runs up to API 34; the app targets 35.
@Config(sdk = 34)
public class ShareIntentsTest {

    private static final Uri A = Uri.parse("content://media/external/images/media/1");
    private static final Uri B = Uri.parse("content://media/external/images/media/2");
    private static final Uri C = Uri.parse("content://com.imgedt.app.imgedt.share/IMG_3.jpg");

    @Test
    public void emptyListBuildsNothing() {
        assertNull(ShareIntents.build(null, Collections.<Uri>emptyList()));
    }

    @Test
    public void onePhotoUsesSend() {
        Intent i = ShareIntents.build(null, Collections.singletonList(A));
        assertEquals(Intent.ACTION_SEND, i.getAction());
        assertEquals(A, i.getParcelableExtra(Intent.EXTRA_STREAM));
        assertEquals(1, i.getClipData().getItemCount());
        assertTrue((i.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0);
    }

    @Test
    public void severalPhotosUseSendMultipleWithEveryGrant() {
        Intent i = ShareIntents.build(null, Arrays.asList(A, B, C));
        assertEquals(Intent.ACTION_SEND_MULTIPLE, i.getAction());
        ArrayList<Parcelable> stream = i.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
        assertEquals(3, stream.size());
        assertEquals(C, stream.get(2));
        ClipData clip = i.getClipData();
        assertEquals(3, clip.getItemCount());
        assertEquals(B, clip.getItemAt(1).getUri());
        assertEquals("image/*", i.getType());
        assertTrue((i.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0);
    }

    @Test
    public void incomingSendMultipleKeepsOrderAndDropsDuplicates() {
        Intent in = new Intent(Intent.ACTION_SEND_MULTIPLE);
        in.putParcelableArrayListExtra(Intent.EXTRA_STREAM,
                new ArrayList<Parcelable>(Arrays.asList(B, A, B)));
        List<Uri> got = ShareIntents.incoming(in);
        assertEquals(Arrays.asList(B, A), got);
    }

    @Test
    public void incomingSingleSendAndView() {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.putExtra(Intent.EXTRA_STREAM, A);
        assertEquals(Collections.singletonList(A), ShareIntents.incoming(send));

        Intent view = new Intent(Intent.ACTION_VIEW, B);
        assertEquals(Collections.singletonList(B), ShareIntents.incoming(view));
    }

    @Test
    public void incomingFallsBackToClipData() {
        Intent send = new Intent(Intent.ACTION_SEND);
        ClipData clip = ClipData.newRawUri("", A);
        clip.addItem(new ClipData.Item(C));
        send.setClipData(clip);
        assertEquals(Arrays.asList(A, C), ShareIntents.incoming(send));
    }

    @Test
    public void incomingIgnoresOtherActions() {
        assertTrue(ShareIntents.incoming(new Intent(Intent.ACTION_MAIN)).isEmpty());
        assertTrue(ShareIntents.incoming(null).isEmpty());
    }

    @Test
    public void pickedReadsClipDataOrData() {
        Intent many = new Intent();
        ClipData clip = ClipData.newRawUri("", A);
        clip.addItem(new ClipData.Item(B));
        many.setClipData(clip);
        assertEquals(Arrays.asList(A, B), ShareIntents.picked(many));

        Intent one = new Intent();
        one.setData(C);
        assertEquals(Collections.singletonList(C), ShareIntents.picked(one));
    }
}
