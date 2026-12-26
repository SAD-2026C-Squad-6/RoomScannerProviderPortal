package shrinejar.roomscanner_catalogueservice.image;

/** An image's row was deleted; its files can go once that is committed. */
record ImageDeletedEvent(String storageKey) {}
