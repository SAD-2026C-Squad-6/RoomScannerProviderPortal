package shrinejar.roomscanner_catalogueservice.image.storage;

import java.time.Instant;
import java.util.Set;

/**
 * Where room image files live (C5). Each image has two files, a thumbnail and a full size, under one storage key.
 * The database keeps only that key; nothing outside an adapter knows the provider behind it, so moving to another
 * one needs a new adapter and a copy of the files under the same keys.
 */
public interface ImageStorage {

    /** Saves both sizes. Throws {@link ImageStorageException} when the provider cannot take them. */
    void store(String storageKey, ImageFiles files);

    /** Deletes both sizes. A file that is already gone is not an error. */
    void delete(String storageKey);

    /** The addresses browsers load the two sizes from. Built without calling the provider. */
    ImageLinks linksFor(String storageKey, String contentType);

    /** Keys with a file saved before this moment, for the daily clean-up. */
    Set<String> keysStoredBefore(Instant moment);
}
