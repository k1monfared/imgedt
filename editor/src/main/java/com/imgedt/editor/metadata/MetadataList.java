package com.imgedt.editor.metadata;

import com.adobe.internal.xmp.XMPException;
import com.drew.imaging.ImageMetadataReader;
import com.drew.imaging.ImageProcessingException;
import com.drew.metadata.Directory;
import com.drew.metadata.Metadata;
import com.drew.metadata.Tag;
import com.drew.metadata.xmp.XmpDirectory;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Everything a photo file says about itself, in named groups, for reading. */
public final class MetadataList {

    public static final class Group {
        public final String name;
        /** Each is a name and a value. */
        public final List<String[]> entries = new ArrayList<>();

        public Group(String name) {
            this.name = name;
        }
    }

    private static final int LONGEST = 300;

    private MetadataList() {
    }

    public static List<Group> read(InputStream in) throws IOException {
        Metadata all;
        try {
            all = ImageMetadataReader.readMetadata(in);
        } catch (ImageProcessingException e) {
            throw new IOException(e);
        }
        List<Group> out = new ArrayList<>();
        for (Directory directory : all.getDirectories()) {
            Group group = new Group(directory.getName());
            for (Tag tag : directory.getTags()) {
                add(group, tag.getTagName(), tag.getDescription());
            }
            if (directory instanceof XmpDirectory) {
                for (Map.Entry<String, String> p : ((XmpDirectory) directory).getXmpProperties().entrySet()) {
                    add(group, p.getKey(), p.getValue());
                }
            }
            if (!group.entries.isEmpty()) out.add(group);
        }
        return out;
    }

    private static void add(Group group, String name, String value) {
        if (value == null || value.isEmpty()) return;
        if (value.length() > LONGEST) value = value.substring(0, LONGEST) + "…";
        group.entries.add(new String[]{name, value});
    }
}
