package shrinejar.roomscanner_catalogueservice.image;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import shrinejar.roomscanner_catalogueservice.image.dto.ImageView;

@Repository
class ImageRepository {

    private static final int KEYS_PER_QUERY = 500;

    private static final String SELECT = """
        SELECT image_id, room_id, storage_key, content_type, position
        FROM room_image
        """;

    private final JdbcClient catalogueDBClient;

    ImageRepository(@Qualifier("catalogueDBClient") JdbcClient catalogueDBClient) {
        this.catalogueDBClient = catalogueDBClient;
    }

    int countByRoom(UUID roomId) {
        return catalogueDBClient
            .sql("SELECT count(*) FROM room_image WHERE room_id = :roomId")
            .param("roomId", roomId)
            .query(Integer.class)
            .single();
    }

    void insert(UUID imageId, UUID roomId, String storageKey, String contentType, int position) {
        catalogueDBClient
            .sql("""
                INSERT INTO room_image (image_id, room_id, storage_key, content_type, position)
                VALUES (:imageId, :roomId, :storageKey, :contentType, :position)
                """)
            .param("imageId", imageId)
            .param("roomId", roomId)
            .param("storageKey", storageKey)
            .param("contentType", contentType)
            .param("position", position)
            .update();
    }

    Optional<ImageView> findById(UUID imageId) {
        return catalogueDBClient
            .sql(SELECT + " WHERE image_id = :imageId")
            .param("imageId", imageId)
            .query(ImageView.class)
            .optional();
    }

    List<ImageView> findByRoom(UUID roomId) {
        return catalogueDBClient
            .sql(SELECT + " WHERE room_id = :roomId ORDER BY position")
            .param("roomId", roomId)
            .query(ImageView.class)
            .list();
    }

    List<ImageView> findByRooms(Collection<UUID> roomIds) {
        if (roomIds.isEmpty()) {
            return List.of();
        }
        return catalogueDBClient
            .sql(SELECT + " WHERE room_id IN (:roomIds) ORDER BY room_id, position")
            .param("roomIds", roomIds)
            .query(ImageView.class)
            .list();
    }

    /** Which of these storage keys an image row uses. */
    Set<String> findUsedKeys(Collection<String> storageKeys) {
        List<String> keys = List.copyOf(storageKeys);
        Set<String> used = new HashSet<>();
        for (int from = 0; from < keys.size(); from += KEYS_PER_QUERY) {
            used.addAll(catalogueDBClient
                .sql("SELECT storage_key FROM room_image WHERE storage_key IN (:keys)")
                .param("keys", keys.subList(from, Math.min(from + KEYS_PER_QUERY, keys.size())))
                .query(String.class)
                .list());
        }
        return used;
    }

    void updatePosition(UUID imageId, int position) {
        catalogueDBClient
            .sql("UPDATE room_image SET position = :position WHERE image_id = :imageId")
            .param("imageId", imageId)
            .param("position", position)
            .update();
    }

    void delete(UUID imageId) {
        catalogueDBClient
            .sql("DELETE FROM room_image WHERE image_id = :imageId")
            .param("imageId", imageId)
            .update();
    }
}
