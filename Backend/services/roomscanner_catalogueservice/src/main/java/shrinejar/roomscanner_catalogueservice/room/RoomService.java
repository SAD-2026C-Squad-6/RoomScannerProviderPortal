package shrinejar.roomscanner_catalogueservice.room;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import shrinejar.roomscanner_catalogueservice.branch.BranchExternalApi;
import shrinejar.roomscanner_catalogueservice.image.ImageExternalApi;
import shrinejar.roomscanner_catalogueservice.room.dto.PriceStatus;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomAmenitiesForm;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomForm;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomPatchForm;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomResult;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomStatus;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomView;
import shrinejar.roomscanner_catalogueservice.room.model.RoomModel;
import shrinejar.roomscanner_catalogueservice.shared.dto.Amenity;
import shrinejar.roomscanner_catalogueservice.shared.dto.BranchLocation;
import shrinejar.roomscanner_catalogueservice.shared.dto.FieldError;
import shrinejar.roomscanner_catalogueservice.shared.dto.ImageSummary;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomType;
import shrinejar.roomscanner_catalogueservice.shared.helper.Report;

/**
 * Room content and the provider side of the room lifecycle (development guide C3, C4, C6, C7, C8;
 * PP-ROOM-S02, S03, S04, S06, M01). Price, quantity and discount packages belong to Booking and payment.
 */
@Service
class RoomService implements RoomInternalApi {

    static final int NAME_MAX = 255;
    static final int CAPACITY_MAX = 20;
    static final int QUANTITY_MAX = 1000;
    static final long PRICE_MAX = 100_000_000L;           // cents, i.e. USD 1,000,000 a night
    static final String SETTLEMENT_CURRENCY = "USD";       // Agreed (team): every room in USD, amounts in cents

    private static final Set<String> ROOM_TYPES = names(RoomType.values());
    private static final Set<String> AMENITIES = names(Amenity.values());

    private final RoomRepository roomRepository;
    private final BranchExternalApi branchExternalApi;
    private final ImageExternalApi imageExternalApi;
    private final RoomEventRecorder roomEventRecorder;

    RoomService(
        RoomRepository roomRepository,
        BranchExternalApi branchExternalApi,
        ImageExternalApi imageExternalApi,
        RoomEventRecorder roomEventRecorder) {
        this.roomRepository = roomRepository;
        this.branchExternalApi = branchExternalApi;
        this.imageExternalApi = imageExternalApi;
        this.roomEventRecorder = roomEventRecorder;
    }

    // ---------- C3 Create a room ----------

    @Override
    @Transactional
    public RoomResult createRoom(UUID providerId, RoomForm form) {
        if (form == null) {
            form = new RoomForm(null, null, null, null, null, null, null, null, null);
        }
        Map<String, FieldError> errors = new LinkedHashMap<>();
        if (form.branchId() == null) {
            Report.error(errors, "branchId", "REQUIRED", "Branch is required");
            return RoomResult.invalid(errors);
        }

        // Hold the branch row for the whole transaction, so its city cannot change under the new room (R14)
        Optional<BranchLocation> location = branchExternalApi.lockOwnedBranch(form.branchId(), providerId);
        if (location.isEmpty()) {
            return RoomResult.notFound();
        }

        String name = trim(form.name());
        String roomType = upper(form.roomType());
        validateContent(name, roomType, form.capacity(), errors);
        List<String> amenities = cleanAmenities(form.amenities(), errors);
        String currency = upper(form.currency());
        validatePassedOn(form, currency, errors);
        if (!errors.isEmpty()) {
            return RoomResult.invalid(errors);
        }

        RoomModel room = new RoomModel(UUID.randomUUID(), form.branchId(), providerId, name, roomType,
            form.capacity(), RoomStatus.DRAFT, null, null, 0, 1);
        roomRepository.insert(room);
        roomRepository.replaceAmenities(room.roomId(), amenities == null ? List.of() : amenities);

        // Booking and payment creates the Sellable Room from this and answers room.sellable (B2)
        RoomForm passedOn = new RoomForm(form.branchId(), name, roomType, form.capacity(), amenities,
            form.nightlyPrice(), currency, form.startingQuantity(), form.packageId());
        roomEventRecorder.recordCreated(room, location.get(), passedOn);

        return RoomResult.success(viewOf(room.roomId()));
    }

    // ---------- C8 View my catalogue ----------

    @Override
    public Optional<List<RoomView>> listRooms(UUID providerId, UUID branchId) {
        if (!branchExternalApi.isOwnedBy(branchId, providerId)) {
            return Optional.empty();
        }
        List<RoomModel> rooms = roomRepository.findByBranch(branchId);
        List<UUID> roomIds = rooms.stream().map(RoomModel::roomId).toList();
        Map<UUID, List<String>> amenities = roomRepository.findAmenities(roomIds);
        Map<UUID, List<ImageSummary>> images = imageExternalApi.summariesFor(roomIds);
        return Optional.of(rooms.stream()
            .map(room -> toView(room, amenities.getOrDefault(room.roomId(), List.of()),
                images.getOrDefault(room.roomId(), List.of())))
            .toList());
    }

    @Override
    public RoomResult getRoom(UUID providerId, UUID roomId) {
        Optional<RoomModel> room = roomRepository.findById(roomId).filter(found -> found.providerId().equals(providerId));
        if (room.isPresent()) {
            return RoomResult.success(fullView(room.get()));
        }
        // An archived room is reachable only by its id, read-only (C7, C8)
        return roomRepository.findArchived(roomId, providerId)
            .map(archived -> RoomResult.success(withImagesAndAmenities(archived)))
            .orElseGet(RoomResult::notFound);
    }

    // ---------- C4 Edit a room ----------

    @Override
    @Transactional
    public RoomResult patchRoom(UUID providerId, UUID roomId, RoomPatchForm form) {
        if (form == null) {
            form = new RoomPatchForm(null, null, null, null);
        }
        Optional<RoomModel> locked = lockOwned(providerId, roomId);
        if (locked.isEmpty()) {
            return RoomResult.notFound();
        }
        RoomModel room = locked.get();

        Map<String, FieldError> errors = new LinkedHashMap<>();
        Optional<RoomResult> blocked = checkEditable(room, form.version(), errors);
        if (blocked.isPresent()) {
            return blocked.get();
        }

        // A missing field keeps its current value
        String name = form.name() == null ? room.name() : trim(form.name());
        String roomType = form.roomType() == null ? room.roomType() : upper(form.roomType());
        Integer capacity = form.capacity() == null ? Integer.valueOf(room.capacity()) : form.capacity();
        validateContent(name, roomType, capacity, errors);
        if (!errors.isEmpty()) {
            return RoomResult.invalid(errors);
        }

        // No event: Booking and payment holds no room content
        roomRepository.updateContent(roomId, name, roomType, capacity);
        return RoomResult.success(viewOf(roomId));
    }

    // ---------- C6 Edit amenities ----------

    @Override
    @Transactional
    public RoomResult replaceAmenities(UUID providerId, UUID roomId, RoomAmenitiesForm form) {
        if (form == null) {
            form = new RoomAmenitiesForm(null, null);
        }
        Optional<RoomModel> locked = lockOwned(providerId, roomId);
        if (locked.isEmpty()) {
            return RoomResult.notFound();
        }

        Map<String, FieldError> errors = new LinkedHashMap<>();
        Optional<RoomResult> blocked = checkEditable(locked.get(), form.version(), errors);
        if (blocked.isPresent()) {
            return blocked.get();
        }

        if (form.amenities() == null) {
            Report.error(errors, "amenities", "REQUIRED", "Send the room's full amenity set (an empty list clears it)");
        }
        List<String> amenities = cleanAmenities(form.amenities(), errors);
        if (!errors.isEmpty()) {
            return RoomResult.invalid(errors);
        }

        // Sending the same set again changes nothing, so the version stays too (C6)
        List<String> current = roomRepository.findAmenities(List.of(roomId)).getOrDefault(roomId, List.of());
        if (Set.copyOf(current).equals(Set.copyOf(amenities))) {
            return RoomResult.success(fullView(locked.get()));
        }

        roomRepository.replaceAmenities(roomId, amenities);
        roomRepository.bumpVersion(roomId);
        return RoomResult.success(viewOf(roomId));
    }

    // ---------- C7 Archive a room ----------

    @Override
    @Transactional
    public RoomResult requestArchive(UUID providerId, UUID roomId) {
        Optional<RoomModel> locked = lockOwned(providerId, roomId);
        if (locked.isEmpty()) {
            return RoomResult.notFound();
        }
        RoomModel room = locked.get();
        if (room.status() != RoomStatus.ACTIVE) {
            Map<String, FieldError> errors = new LinkedHashMap<>();
            Report.error(errors, "status", "NOT_ACTIVE", "Only an active room can be archived; this one is " + room.status());
            return RoomResult.conflict(fullView(room), errors);
        }

        // Out of search at once; Booking and payment closes the room and answers room.closed (B3)
        UUID requestId = UUID.randomUUID();
        roomRepository.requestArchive(roomId, requestId);
        roomEventRecorder.recordArchiveRequested(roomId, providerId, requestId);
        return RoomResult.success(viewOf(roomId));
    }

    // ---------- Helpers ----------

    private Optional<RoomModel> lockOwned(UUID providerId, UUID roomId) {
        return roomRepository.lockById(roomId).filter(room -> room.providerId().equals(providerId));
    }

    // C4, C6: only an ACTIVE room is edited, and only from the version the client last read (R7)
    private Optional<RoomResult> checkEditable(RoomModel room, Integer version, Map<String, FieldError> errors) {
        if (room.status() != RoomStatus.ACTIVE) {
            Report.error(errors, "status", "NOT_ACTIVE", "Only an active room can be edited; this one is " + room.status());
            return Optional.of(RoomResult.conflict(fullView(room), errors));
        }
        if (version == null) {
            Report.error(errors, "version", "REQUIRED", "Send the version you last read");
            return Optional.of(RoomResult.invalid(errors));
        }
        if (version != room.version()) {
            Report.error(errors, "version", "STALE", "The room was changed since you read it");
            return Optional.of(RoomResult.conflict(fullView(room), errors));
        }
        return Optional.empty();
    }

    private static void validateContent(String name, String roomType, Integer capacity, Map<String, FieldError> errors) {
        if (name == null || name.isEmpty()) {
            Report.error(errors, "name", "REQUIRED", "Room name is required");
        } else if (name.length() > NAME_MAX) {
            Report.error(errors, "name", "TOO_LONG", "Room name must be at most " + NAME_MAX + " characters");
        }
        if (roomType == null) {
            Report.error(errors, "roomType", "REQUIRED", "Room type is required");
        } else if (!ROOM_TYPES.contains(roomType)) {
            Report.error(errors, "roomType", "INVALID", "Room type must be one of " + ROOM_TYPES);
        }
        if (capacity == null) {
            Report.error(errors, "capacity", "REQUIRED", "Capacity is required");
        } else if (capacity < 1 || capacity > CAPACITY_MAX) {
            Report.error(errors, "capacity", "OUT_OF_RANGE", "Capacity must be between 1 and " + CAPACITY_MAX);
        }
    }

    // Basic checks on the values passed on to Booking and payment, which validates them fully (C3 step 2)
    private static void validatePassedOn(RoomForm form, String currency, Map<String, FieldError> errors) {
        if (form.nightlyPrice() == null) {
            Report.error(errors, "nightlyPrice", "REQUIRED", "Price per night is required");
        } else if (form.nightlyPrice() < 0 || form.nightlyPrice() > PRICE_MAX) {
            Report.error(errors, "nightlyPrice", "OUT_OF_RANGE", "Price per night must be between 0 and " + PRICE_MAX + " cents");
        }
        if (currency == null) {
            Report.error(errors, "currency", "REQUIRED", "Currency is required");
        } else if (!SETTLEMENT_CURRENCY.equals(currency)) {
            Report.error(errors, "currency", "INVALID", "Rooms are priced in " + SETTLEMENT_CURRENCY);
        }
        if (form.startingQuantity() == null) {
            Report.error(errors, "startingQuantity", "REQUIRED", "Quantity is required");
        } else if (form.startingQuantity() < 0 || form.startingQuantity() > QUANTITY_MAX) {
            Report.error(errors, "startingQuantity", "OUT_OF_RANGE", "Quantity must be between 0 and " + QUANTITY_MAX);
        }
    }

    // Upper-cases and de-duplicates; null stays null (meaning "not sent")
    private static List<String> cleanAmenities(List<String> raw, Map<String, FieldError> errors) {
        if (raw == null) {
            return null;
        }
        Set<String> unique = new LinkedHashSet<>();
        for (String value : raw) {
            String code = upper(value);
            if (code == null || !AMENITIES.contains(code)) {
                Report.error(errors, "amenities", "INVALID", "Each amenity must be one of " + AMENITIES);
            } else {
                unique.add(code);
            }
        }
        return new ArrayList<>(unique);
    }

    private RoomView viewOf(UUID roomId) {
        return fullView(roomRepository.findById(roomId)
            .orElseThrow(() -> new IllegalStateException("Room " + roomId + " disappeared inside its own transaction")));
    }

    private RoomView fullView(RoomModel room) {
        return toView(room,
            roomRepository.findAmenities(List.of(room.roomId())).getOrDefault(room.roomId(), List.of()),
            imageExternalApi.summariesFor(List.of(room.roomId())).getOrDefault(room.roomId(), List.of()));
    }

    private RoomView withImagesAndAmenities(RoomView archived) {
        UUID roomId = archived.roomId();
        return new RoomView(roomId, archived.branchId(), archived.name(), archived.roomType(), archived.capacity(),
            archived.status(), null, archived.version(),
            roomRepository.findAmenities(List.of(roomId)).getOrDefault(roomId, List.of()),
            imageExternalApi.summariesFor(List.of(roomId)).getOrDefault(roomId, List.of()),
            null, archived.archivedAt());
    }

    private static RoomView toView(RoomModel room, List<String> amenities, List<ImageSummary> images) {
        return new RoomView(room.roomId(), room.branchId(), room.name(), room.roomType(), room.capacity(),
            room.status(), room.draftReason(), room.version(), amenities, images, priceStatusOf(room), null);
    }

    // Until this service reads Booking's read model, no room has a price to show (C8)
    private static PriceStatus priceStatusOf(RoomModel room) {
        return room.status() == RoomStatus.DRAFT ? PriceStatus.BEING_SET_UP : PriceStatus.UNAVAILABLE;
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }

    private static String upper(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim().toUpperCase(Locale.ROOT);
    }

    private static Set<String> names(Enum<?>[] values) {
        return Arrays.stream(values).map(Enum::name).collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
