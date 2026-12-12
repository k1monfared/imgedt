package com.imgedt.editor;

import com.imgedt.editor.paint.DrawOp;

import org.junit.After;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class EditSessionTest {

    @After
    public void tearDown() {
        EditSession.end();
    }

    @Test
    public void drawingsStayEditableUntilACrop() {
        EditSession s = EditSession.start(null);
        List<DrawOp> ops = new ArrayList<>();
        ops.add(new DrawOp.Text());
        int v = s.version;

        s.setDrawing(null, ops);
        assertEquals(1, s.drawOps.size());
        assertNull(s.drawingBase);
        assertTrue(s.version > v);

        // A crop flattens the drawings: positions changed, so they can't be edited one by one.
        s.setOverlay(null);
        assertTrue(s.drawOps.isEmpty());
        assertTrue(s.version > v + 1);
    }

    @Test
    public void cropMarksThePhotoAsEdited() {
        EditSession s = EditSession.start(null);
        assertTrue(!s.baseEdited);
        s.setBase(null);
        assertTrue(s.baseEdited);
    }
}
