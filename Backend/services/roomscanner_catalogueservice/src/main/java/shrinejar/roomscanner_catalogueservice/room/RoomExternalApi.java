package shrinejar.roomscanner_catalogueservice.room;

import java.util.UUID;

/** Room information other modules may use (e.g. the image module checks ownership). */
public interface RoomExternalApi {

    /** True when the active room exists and its branch belongs to the provider. */
    boolean isOwnedBy(UUID roomId, UUID providerId);
}
