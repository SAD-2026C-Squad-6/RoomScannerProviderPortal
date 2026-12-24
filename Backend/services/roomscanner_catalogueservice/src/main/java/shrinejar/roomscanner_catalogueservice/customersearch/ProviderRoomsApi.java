package shrinejar.roomscanner_catalogueservice.customersearch;

import java.util.Optional;

import shrinejar.roomscanner_catalogueservice.customersearch.dto.RoomPage;
import shrinejar.roomscanner_catalogueservice.customersearch.dto.RoomSearch;

/** What the message handler of this module may call. */
interface ProviderRoomsApi {

    /**
     * K3: the provider's matching rooms that are free on every night of the stay, which may be none. Empty when there
     * is no such provider, or it has no room on sale at all.
     */
    Optional<RoomPage> rooms(RoomSearch search);
}
