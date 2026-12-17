package shrinejar.roomscanner_catalogueservice.search;

/** A word or phrase people type, and the filter code it stands for, e.g. "free wifi" for FREE_WIFI. */
record SearchTerm(
    String term,
    CodeType codeType,
    String code) {

    enum CodeType {
        PROVIDER_TYPE,
        ROOM_TYPE,
        AMENITY
    }
}
