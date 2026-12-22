package shrinejar.roomscanner_catalogueservice.image;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import shrinejar.roomscanner_catalogueservice.image.dto.ImageData;
import shrinejar.roomscanner_catalogueservice.image.dto.ImageView;

@Repository
class ImageRepository {

    // Metadata only; the bytes are read just when an image is served
    private static final String SELECT_META = """
        SELECT image_id, room_id, content_type, position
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

    void insert(UUID imageId, UUID roomId, byte[] bytes, String contentType, int position) {
        catalogueDBClient
            .sql("""
                INSERT INTO room_image (image_id, room_id, image_data, content_type, position)
                VALUES (:imageId, :roomId, :bytes, :contentType, :position)
                """)
            .param("imageId", imageId)
            .param("roomId", roomId)
            .param("bytes", bytes)
            .param("contentType", contentType)
            .param("position", position)
            .update();
    }

    Optional<ImageView> findMeta(UUID imageId) {
        return catalogueDBClient
            .sql(SELECT_META + " WHERE image_id = :imageId")
            .param("imageId", imageId)
            .query(ImageView.class)
            .optional();
    }

    List<ImageView> findByRoom(UUID roomId) {
        return catalogueDBClient
            .sql(SELECT_META + " WHERE room_id = :roomId ORDER BY position")
            .param("roomId", roomId)
            .query(ImageView.class)
            .list();
    }

    List<ImageView> findByRooms(Collection<UUID> roomIds) {
        if (roomIds.isEmpty()) {
            return List.of();
        }
        return catalogueDBClient
            .sql(SELECT_META + " WHERE room_id IN (:roomIds) ORDER BY room_id, position")
            .param("roomIds", roomIds)
            .query(ImageView.class)
            .list();
    }

    Optional<ImageData> findData(UUID imageId) {
        return catalogueDBClient
            .sql("SELECT content_type, image_data FROM room_image WHERE image_id = :imageId")
            .param("imageId", imageId)
            .query((rs, rowNum) -> new ImageData(rs.getString("content_type"), rs.getBytes("image_data")))
            .optional();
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
