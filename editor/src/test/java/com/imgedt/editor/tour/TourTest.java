package com.imgedt.editor.tour;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class TourTest {

    private Activity activity;

    @Before
    public void open() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        Tour.reset(activity);
    }

    private boolean show() {
        View target = new View(activity);
        activity.setContentView(target);
        List<Tour.Step> steps = Arrays.asList(
                new Tour.Step("First", "one", target), new Tour.Step("Second", "two", target));
        return Tour.show(activity, Tour.GALLERY, steps);
    }

    private static List<TextView> texts(View v) {
        List<TextView> out = new ArrayList<>();
        if (v instanceof TextView && v.getVisibility() == View.VISIBLE) out.add((TextView) v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) out.addAll(texts(g.getChildAt(i)));
        }
        return out;
    }

    private boolean reads(String wanted) {
        for (TextView t : texts(activity.findViewById(android.R.id.content))) {
            if (t.getText().toString().equals(wanted)) return true;
        }
        return false;
    }

    private void tap(String label) {
        for (TextView t : texts(activity.findViewById(android.R.id.content))) {
            if (t.getText().toString().equals(label)) {
                t.performClick();
                return;
            }
        }
        throw new AssertionError("Nothing reads " + label);
    }

    @Test
    public void stepsForwardAndBack() {
        assertTrue(show());
        assertTrue(reads("Step 1 of 2"));
        assertTrue(reads("First"));
        assertFalse(reads("Back"));
        tap("Next");
        assertTrue(reads("Step 2 of 2"));
        assertTrue(reads("Second"));
        tap("Back");
        assertTrue(reads("First"));
    }

    @Test
    public void doneClosesItAndItIsNotShownAgain() {
        show();
        tap("Next");
        tap("Done");
        assertFalse(reads("Second"));
        assertTrue(Tour.seen(activity, Tour.GALLERY));
        assertFalse(show());
    }

    @Test
    public void skipAndBackCountAsSeen() {
        show();
        tap("Skip");
        assertTrue(Tour.seen(activity, Tour.GALLERY));
        Tour.reset(activity);
        show();
        assertTrue(Tour.dismiss(activity));
        assertTrue(Tour.seen(activity, Tour.GALLERY));
        assertFalse(Tour.dismiss(activity));
    }

    @Test
    public void onlyOneShowsAtATime() {
        assertTrue(show());
        List<Tour.Step> more = Arrays.asList(new Tour.Step("Third", "three", new View(activity)));
        assertFalse(Tour.show(activity, Tour.EDITOR, more));
        assertEquals(false, reads("Third"));
    }

    @Test
    public void theTwoPartsAreRememberedApartAndResetBringsBothBack() {
        Tour.markSeen(activity, Tour.GALLERY);
        assertFalse(Tour.seen(activity, Tour.EDITOR));
        Tour.markSeen(activity, Tour.EDITOR);
        Tour.reset(activity);
        assertFalse(Tour.seen(activity, Tour.GALLERY));
        assertFalse(Tour.seen(activity, Tour.EDITOR));
    }
}
