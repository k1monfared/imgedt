package com.imgedt.editor.ocr;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;

import com.googlecode.tesseract.android.ResultIterator;
import com.googlecode.tesseract.android.TessBaseAPI;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads text from a photo on the phone itself, with the Tesseract engine and its
 * small English model, so nothing leaves the device. Each call takes a fresh engine,
 * since one must not be shared between threads. Call it off the main thread.
 */
public final class OcrEngine {

    public static final String LANGUAGE = "eng";
    private static final String ASSET = "tessdata/" + LANGUAGE + ".traineddata";
    /** The upright copy of a selection is read at least this tall, in pixels. */
    static final float MIN_SHORT_SIDE = 160f;
    static final float MAX_SCALE = 4f;
    static final float MAX_SIDE = 4096f;

    /** A part of the text the reader found, and where it is on the photo. */
    public static final class Block {
        public final String text;
        /** Four corners in photo pixels: top left, top right, bottom right, bottom left. */
        public final float[] quad;

        Block(String text, float[] quad) {
            this.text = text;
            this.quad = quad;
        }
    }

    public static final class Result {
        public final String text;
        public final List<Block> blocks;

        Result(String text, List<Block> blocks) {
            this.text = text;
            this.blocks = blocks;
        }
    }

    private OcrEngine() {
    }

    /** False when the engine can't run on this phone, for example for want of its native code. */
    public static boolean available() {
        try {
            Class.forName("com.googlecode.tesseract.android.TessBaseAPI");
            new TessBaseAPI().recycle();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Reads the whole photo when {@code box} is null, otherwise the part inside it,
     * turned upright first so slanted lines read straight.
     */
    public static Result read(Context context, Bitmap photo, TextBox box) throws IOException {
        File dataDir = prepareData(context);
        Bitmap image;
        float k = 1f;
        if (box == null) {
            image = photo.getConfig() == Bitmap.Config.ARGB_8888 ? photo : photo.copy(Bitmap.Config.ARGB_8888, false);
        } else {
            k = TextBox.readScale(box.width, box.height, MIN_SHORT_SIDE, MAX_SCALE, MAX_SIDE);
            image = uprightCopy(photo, box, k);
        }
        try {
            Result r = run(dataDir, image, box, k, TessBaseAPI.PageSegMode.PSM_AUTO);
            // A single short line can be too little for the page layout step to find.
            if (r.text.isEmpty() && box != null) {
                r = run(dataDir, image, box, k, TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK);
            }
            return r;
        } finally {
            if (image != photo) image.recycle();
        }
    }

    private static Result run(File dataDir, Bitmap image, TextBox box, float k, int mode) throws IOException {
        TessBaseAPI tess = new TessBaseAPI();
        try {
            if (!tess.init(dataDir.getAbsolutePath(), LANGUAGE, TessBaseAPI.OEM_LSTM_ONLY)) {
                throw new IOException("The text reader could not start");
            }
            tess.setPageSegMode(mode);
            tess.setVariable("preserve_interword_spaces", "1");
            tess.setImage(image);
            String all = tess.getUTF8Text();
            List<String> texts = new ArrayList<>();
            List<Block> blocks = new ArrayList<>();
            ResultIterator it = tess.getResultIterator();
            if (it != null) {
                final int level = TessBaseAPI.PageIteratorLevel.RIL_BLOCK;
                it.begin();
                do {
                    String t = OcrText.tidy(it.getUTF8Text(level));
                    Rect r = it.getBoundingRect(level);
                    if (t.isEmpty() || r == null) continue;
                    texts.add(t);
                    blocks.add(new Block(t, quad(r, box, k)));
                } while (it.next(level));
                it.delete();
            }
            String text = texts.isEmpty() ? OcrText.tidy(all) : OcrText.join(texts);
            return new Result(text, blocks);
        } finally {
            tess.recycle();
        }
    }

    /** A rectangle of the image that was read, as four corners on the photo. */
    static float[] quad(Rect r, TextBox box, float k) {
        float[] xs = {r.left, r.right, r.right, r.left};
        float[] ys = {r.top, r.top, r.bottom, r.bottom};
        float[] out = new float[8];
        for (int i = 0; i < 4; i++) {
            if (box == null) {
                out[2 * i] = xs[i];
                out[2 * i + 1] = ys[i];
            } else {
                float[] p = box.fromCopy(xs[i], ys[i], k);
                out[2 * i] = p[0];
                out[2 * i + 1] = p[1];
            }
        }
        return out;
    }

    /** The inside of the box as an upright picture, {@code k} times its size on the photo. */
    public static Bitmap uprightCopy(Bitmap photo, TextBox box, float k) {
        int w = Math.max(1, Math.round(box.width * k));
        int h = Math.max(1, Math.round(box.height * k));
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        // Where the box goes past the photo, the reader sees plain white.
        c.drawColor(Color.WHITE);
        c.translate(w / 2f, h / 2f);
        c.scale(k, k);
        c.rotate(-box.angle);
        c.translate(-box.cx, -box.cy);
        c.drawBitmap(photo, 0, 0, new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG));
        return out;
    }

    /** Puts the model where the engine looks for it, once, and returns that folder. */
    static synchronized File prepareData(Context context) throws IOException {
        File root = new File(context.getFilesDir(), "ocr");
        File dir = new File(root, "tessdata");
        File model = new File(dir, LANGUAGE + ".traineddata");
        long size = assetSize(context);
        if (model.isFile() && (size < 0 || model.length() == size)) return root;
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("No room for the text reader");
        File part = new File(dir, model.getName() + ".part");
        try (InputStream in = context.getAssets().open(ASSET); OutputStream out = new FileOutputStream(part)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
        if (!part.renameTo(model)) throw new IOException("No room for the text reader");
        return root;
    }

    private static long assetSize(Context context) {
        try {
            return context.getAssets().openFd(ASSET).getLength();
        } catch (IOException e) {
            return -1; // compressed in the APK: the copy is trusted once it is complete
        }
    }
}
