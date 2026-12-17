package shrinejar.roomscanner_catalogueservice.provider;

import shrinejar.roomscanner_catalogueservice.provider.dto.ProfileChangedMessage;

/** Keeps the Provider Summary in step with the Account Service (B1). */
interface ProviderProfileApi {

    /**
     * Stores the profile when its version is newer than the stored one. Returns false when it was not newer and
     * nothing changed. Throws {@link shrinejar.roomscanner_catalogueservice.shared.kafka.InvalidMessageException}
     * when the message can never be stored, so it goes straight to the dead-letter topic.
     */
    boolean apply(ProfileChangedMessage message);
}
