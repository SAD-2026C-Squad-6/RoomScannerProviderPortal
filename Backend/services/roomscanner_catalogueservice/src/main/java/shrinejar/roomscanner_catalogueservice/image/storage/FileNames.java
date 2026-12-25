package shrinejar.roomscanner_catalogueservice.image.storage;

import java.util.Optional;

import shrinejar.roomscanner_catalogueservice.image.helper.ImageTypes;

/** How both adapters name the two files of a storage key: "{key}-thumb" and "{key}-full". */
final class FileNames {

    private static final String THUMB = "-thumb";
    private static final String FULL = "-full";

    private FileNames() {}

    static String thumb(String storageKey) {
        return storageKey + THUMB;
    }

    static String full(String storageKey) {
        return storageKey + FULL;
    }

    /** The key a file belongs to; empty for a file this service did not name. */
    static Optional<String> keyOf(String name) {
        for (String size : new String[] { THUMB, FULL }) {
            if (name.endsWith(size)) {
                return Optional.of(name.substring(0, name.length() - size.length()));
            }
        }
        return Optional.empty();
    }

    static String extension(String contentType) {
        return ImageTypes.PNG.equals(contentType) ? ".png" : ".jpg";
    }
}
