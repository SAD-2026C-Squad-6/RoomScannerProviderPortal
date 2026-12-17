package shrinejar.roomscanner_catalogueservice.room;

/** B5 step 1: asks Booking and payment again about rooms whose archive got no room.closed. */
interface ArchiveResendApi {

    /**
     * One round: raises ARCHIVE_STUCK for rooms that had every re-request, then resends room.archive-requested
     * with the same requestId for every room that is due. Returns how many requests went out.
     */
    int resendDueArchiveRequests();
}
