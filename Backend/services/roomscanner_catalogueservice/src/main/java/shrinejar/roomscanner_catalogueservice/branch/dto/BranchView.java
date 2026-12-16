package shrinejar.roomscanner_catalogueservice.branch.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

import shrinejar.roomscanner_catalogueservice.shared.dto.ProviderType;

/**
 * A branch as its provider sees it. "providerCategory" is null until the provider's profile has arrived from the
 * Account Service. "activeRoomCount" is an addition the API contract does not have yet.
 */
public record BranchView(
    UUID branchId,
    String name,
    String address,
    String cityId,
    String cityName,
    String countryCode,
    String timeZone,
    ProviderType providerCategory,
    int version,
    OffsetDateTime createdAt,
    OffsetDateTime updatedAt,
    int activeRoomCount) {

    public BranchView withActiveRoomCount(int count) {
        return new BranchView(branchId, name, address, cityId, cityName, countryCode, timeZone, providerCategory, version,
            createdAt, updatedAt, count);
    }
}
