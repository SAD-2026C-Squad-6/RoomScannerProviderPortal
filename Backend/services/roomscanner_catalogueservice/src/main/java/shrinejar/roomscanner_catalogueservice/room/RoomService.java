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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import shrinejar.roomscanner_catalogueservice.branch.BranchExternalApi;
import shrinejar.roomscanner_catalogueservice.image.ImageExternalApi;
import shrinejar.roomscanner_catalogueservice.readmodel.ReadModelExternalApi;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.SellableSnapshot;
import shrinejar.roomscanner_catalogueservice.room.dto.ArchivedRoomView;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomDetail;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomForm;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomForm.Money;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomForm.SellableForm;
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
import shrinejar.roomscanner_catalogueservice.shared.paging.Cursor;
import shrinejar.roomscanner_catalogueservice.shared.paging.CursorPage;
import shrinejar.roomscanner_catalogueservice.shared.paging.PageRequest;

/**
 * Room content and the provider side of the room lifecycle (development guide C3, C4, C6, C7, C8;
 * PP-ROOM-S02, S03, S04, S06, M01). Price, quantity and discount packages belong to Booking and payment.
 */
@Service
class RoomService implements RoomInternalApi {

    private static final Logger log = LoggerFactory.getLogger(RoomService.class);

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
    private final ReadModelExternalApi readModelExternalApi;
    private final RoomEventRecorder roomEventRecorder;

    RoomService(
        RoomRepository roomRepository,
        BranchExternalApi branchExternalApi,
        ImageExternalApi imageExternalApi,
        ReadModelExternalApi readModelExternalApi,
        RoomEventRecorder roomEventRecorder) {
        this.roomRepository = roomRepository;
        this.branchExternalApi = branchExternalApi;
        this.imageExternalApi = imageExternalApi;
        this.readModelExternalApi = readModelExternalApi;
        this.roomEventRecorder = roomEventRecorder;
    }

    // ---------- C3 Create a room ----------

    @Override
    @Transactional
    public RoomResult createRoom(UUID providerId, UUID branchId, RoomForm form) {
        // Hold the branch row for the whole transaction, so its city cannot change under the new room (R14)
        Optional<BranchLocation> location = branchExternalApi.lockOwnedBranch(branchId, providerId);
        if (location.isEmpty()) {
            return RoomResult.notFound();
        }

        Map<String, FieldError> errors = new LinkedHashMap<>();
        String name = trim(form.name());
        String roomType = upper(form.roomType());
        validateContent(name, roomType, form.capacity(), errors);
        if (form.amenities() == null) {
            Report.error(errors, "amenities", "REQUIRED", "Send the room's amenities (an empty list for none)");
        }
        List<String> amenities = cleanAmenities(form.amenities(), errors);
        SellableForm sellable = cleanSellable(form.sellable(), errors);
        if (!errors.isEmpty()) {
            return RoomResult.invalid(errors);
        }

        UUID roomId = UUID.randomUUID();
        roomRepository.insert(roomId, branchId, providerId, name, roomType, form.capacity());
        roomRepository.replaceAmenities(roomId, amenities);

        // Booking and payment creates the Sellable Room from this and answers room.sellable (B2)
        roomEventRecorder.recordCreated(roomId, providerId, location.get(), sellable);
        log.info("Room {} created as DRAFT in branch {}; Booking and payment asked to sell it", roomId, branchId);

        return RoomResult.success(viewOf(roomId));
    }

    // ---------- C8 View my catalogue ----------

    @Override
    public CursorPage<RoomView> listRooms(UUID providerId, UUID branchId, RoomStatus status, PageRequest page) {
        List<RoomModel> rooms = roomRepository.findPage(providerId, branchId, status, page);
        List<UUID> roomIds = rooms.stream().map(RoomModel::roomId).toList();
        Map<UUID, List<String>> amenities = roomRepository.findAmenities(roomIds);
        Map<UUID, List<ImageSummary>> images = imageExternalApi.summariesFor(roomIds);
        List<RoomView> views = rooms.stream()
            .map(room -> toView(room, amenities.getOrDefault(room.roomId(), List.of()),
                images.getOrDefault(room.roomId(), List.of())))
            .toList();
        return CursorPage.of(views, page, room -> new Cursor(room.createdAt(), room.roomId()));
    }

    @Override
    public RoomResult getRoom(UUID providerId, UUID roomId) {
        return roomRepository.findById(roomId)
            .filter(room -> room.providerId().equals(providerId))
            .map(room -> RoomResult.success(fullView(room)))
            .orElseGet(RoomResult::notFound);
    }

    @Override
    public Optional<RoomDetail> getRoomDetail(UUID providerId, UUID roomId) {
        return roomRepository.findById(roomId)
            .filter(room -> room.providerId().equals(providerId))
            .map(room -> RoomDetail.of(fullView(room), sellableOf(room)));
    }

    // Only an ACTIVE room is on sale: a DRAFT has no price yet and a room being archived is closing (C8)
    private SellableSnapshot sellableOf(RoomModel room) {
        if (room.status() != RoomStatus.ACTIVE) {
            return null;
        }
        return readModelExternalApi.read(List.of(room.roomId()), null).get(room.roomId()).sellable();
    }

    @Override
    public CursorPage<ArchivedRoomView> listArchivedRooms(UUID providerId, PageRequest page) {
        return CursorPage.of(roomRepository.findArchivedPage(providerId, page), page,
            room -> new Cursor(room.archivedAt(), room.roomId()));
    }

    @Override
    public Optional<ArchivedRoomView> getArchivedRoom(UUID providerId, UUID roomId) {
        return roomRepository.findArchived(roomId, providerId);
    }

    // ---------- C4 Edit a room, C6 Edit amenities ----------

    @Override
    @Transactional
    public RoomResult patchRoom(UUID providerId, UUID roomId, RoomPatchForm form) {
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
        boolean contentSent = form.name() != null || form.roomType() != null || form.capacity() != null;
        if (!contentSent && form.amenities() == null) {
            Report.error(errors, "request", "EMPTY", "Send at least one field to change");
        }
        String name = form.name() == null ? room.name() : trim(form.name());
        String roomType = form.roomType() == null ? room.roomType() : upper(form.roomType());
        Integer capacity = form.capacity() == null ? Integer.valueOf(room.capacity()) : form.capacity();
        validateContent(name, roomType, capacity, errors);
        List<String> amenities = cleanAmenities(form.amenities(), errors);
        if (!errors.isEmpty()) {
            return RoomResult.invalid(errors);
        }

        // Sending the same amenities again changes nothing, so on their own they keep the version too (C6)
        boolean newAmenities = amenities != null && !sameAmenities(roomId, amenities);
        if (newAmenities) {
            roomRepository.replaceAmenities(roomId, amenities);
        }
        // No event: Booking and payment holds no room content
        if (contentSent) {
            roomRepository.updateContent(roomId, name, roomType, capacity);   // raises the version
        } else if (newAmenities) {
            roomRepository.raiseVersion(roomId);
        }
        if (contentSent || newAmenities) {
            log.info("Room {} edited", roomId);
        }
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
        if (room.status() == RoomStatus.ARCHIVE_PENDING) {
            return RoomResult.success(fullView(room));   // a repeated request: Booking was already asked
        }
        if (room.status() != RoomStatus.ACTIVE) {
            Map<String, FieldError> errors = new LinkedHashMap<>();
            Report.error(errors, "status", "NOT_ACTIVE", "Only an active room can be archived; this one is " + room.status());
            return RoomResult.conflict(fullView(room), errors);
        }

        // Out of search at once; Booking and payment closes the room and answers room.closed (B3)
        UUID requestId = UUID.randomUUID();
        roomRepository.requestArchive(roomId, requestId);
        roomEventRecorder.recordArchiveRequested(roomId, providerId, requestId);
        log.info("Room {} is ARCHIVE_PENDING; Booking and payment asked to close it (request {})", roomId, requestId);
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

    // Basic checks on the values passed on to Booking and payment, which validates them fully (C3 step 2).
    // Null when the request has none of them.
    private static SellableForm cleanSellable(SellableForm sellable, Map<String, FieldError> errors) {
        if (sellable == null) {
            Report.error(errors, "sellable", "REQUIRED", "Price and quantity are required");
            return null;
        }
        Money rate = sellable.nightlyRate() == null ? new Money(null, null) : sellable.nightlyRate();
        if (rate.amount() == null) {
            Report.error(errors, "sellable.nightlyRate.amount", "REQUIRED", "Price per night is required");
        } else if (rate.amount() < 0 || rate.amount() > PRICE_MAX) {
            Report.error(errors, "sellable.nightlyRate.amount", "OUT_OF_RANGE", "Price per night must be between 0 and " + PRICE_MAX + " cents");
        }
        String currency = upper(rate.currency());
        if (currency == null) {
            Report.error(errors, "sellable.nightlyRate.currency", "REQUIRED", "Currency is required");
        } else if (!SETTLEMENT_CURRENCY.equals(currency)) {
            Report.error(errors, "sellable.nightlyRate.currency", "INVALID", "Rooms are priced in " + SETTLEMENT_CURRENCY);
        }
        if (sellable.baseQuantity() == null) {
            Report.error(errors, "sellable.baseQuantity", "REQUIRED", "Quantity is required");
        } else if (sellable.baseQuantity() < 1 || sellable.baseQuantity() > QUANTITY_MAX) {
            Report.error(errors, "sellable.baseQuantity", "OUT_OF_RANGE", "Quantity must be between 1 and " + QUANTITY_MAX);
        }
        return new SellableForm(new Money(rate.amount(), currency), sellable.baseQuantity(), sellable.packageId());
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

    private boolean sameAmenities(UUID roomId, List<String> amenities) {
        List<String> current = roomRepository.findAmenities(List.of(roomId)).getOrDefault(roomId, List.of());
        return Set.copyOf(current).equals(Set.copyOf(amenities));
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

    private static RoomView toView(RoomModel room, List<String> amenities, List<ImageSummary> images) {
        return new RoomView(room.roomId(), room.branchId(), room.name(), room.roomType(), room.capacity(), amenities, images,
            room.status(), room.draftReason(), room.providerType(), room.version(), room.createdAt(), room.updatedAt());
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
