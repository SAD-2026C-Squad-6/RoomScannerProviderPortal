package shrinejar.roomscanner_catalogueservice.image;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.shared.dto.ImageSummary;

/** Images for other modules (room details now, search results later). */
public interface ImageExternalApi {

    /** Each room's images in display order; rooms without images are absent from the map. */
    Map<UUID, List<ImageSummary>> summariesFor(Collection<UUID> roomIds);
}
