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
import shrinejar.roomscanner_catalogueservice.outbox.OutboxExternalApi;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomForm;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomResult;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomStatus;
import shrinejar.roomscanner_catalogueservice.room.dto.RoomView;
import shrinejar.roomscanner_catalogueservice.room.model.RoomModel;
import shrinejar.roomscanner_catalogueservice.shared.dto.Amenity;
import shrinejar.roomscanner_catalogueservice.shared.dto.FieldError;
import shrinejar.roomscanner_catalogueservice.shared.dto.ImageSummary;
import shrinejar.roomscanner_catalogueservice.shared.dto.RoomType;
import shrinejar.roomscanner_catalogueservice.shared.event.RoomChangedEvent;
import shrinejar.roomscanner_catalogueservice.shared.event.Topics;
import shrinejar.roomscanner_catalogueservice.shared.helper.Report;

/**
 * CAT-3 create room, CAT-4 update room, CAT-6 edit amenities (PP-ROOM-S02, S03, S06, M01).
 * Every change records a listing.room-changed event in the same transaction, for Booking's Room Copy.
 */
@Service
class RoomService implements RoomInternalApi {

    static final int NAME_MAX = 255;
    static final int CAPACITY_MAX = 20;
    static final int QUANTITY_MAX = 1000;
    static final long RATE_MAX = 1_000_000_000_000L;
    static final Set<String> CURRENCIES = Set.of("VND", "AUD", "USD");

    private static final Set<String> ROOM_TYPES = names(RoomType.values());
    private static final Set<String> AMENITIES = names(Amenity.values());
    private static final Set<String> STATUSES = names(RoomStatus.values());

    private final RoomRepository roomRepository;
    private final BranchExternalApi branchExternalApi;
    private final OutboxExternalApi outboxExternalApi;
    private final ImageExternalApi imageExternalApi;

    RoomService(
        RoomRepository roomRepository,
        BranchExternalApi branchExternalApi,
        OutboxExternalApi outboxExternalApi,
        ImageExternalApi imageExternalApi) {
        this.roomRepository = roomRepository;
        this.branchExternalApi = branchExternalApi;
        this.outboxExternalApi = outboxExternalApi;
        this.imageExternalApi = imageExternalApi;
    }

    @Override
    @Transactional
    public RoomResult createRoom(UUID providerId, UUID branchId, RoomForm form) {
        if (!branchExternalApi.isOwnedBy(branchId, providerId)) {
            return RoomResult.notFound();
        }

        Map<String, FieldError> errors = new LinkedHashMap<>();
        CleanForm clean = clean(form, errors);
        if (!errors.isEmpty()) {
            return RoomResult.invalid(errors);
        }

        RoomModel room = new RoomModel(
            UUID.randomUUID(), branchId, null, clean.name(), clean.roomType(), clean.nightlyRate(),
            clean.currency(), clean.capacity(), clean.baseQuantity(),
            clean.status() != null ? clean.status() : RoomStatus.ACTIVE.name(), null);

        roomRepository.insert(room);
        roomRepository.replaceAmenities(room.roomId(), clean.amenities() != null ? clean.amenities() : List.of());

        return RoomResult.success(publishAndView(providerId, room.roomId()));
    }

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
        return findOwnedRoom(providerId, roomId)
            .map(room -> RoomResult.success(fullView(room)))
            .orElseGet(RoomResult::notFound);
    }

    @Override
    @Transactional
    public RoomResult updateRoom(UUID providerId, UUID roomId, RoomForm form) {
        Optional<RoomModel> current = findOwnedRoom(providerId, roomId);
        if (current.isEmpty()) {
            return RoomResult.notFound();
        }

        Map<String, FieldError> errors = new LinkedHashMap<>();
        CleanForm clean = clean(form, errors);
        if (!errors.isEmpty()) {
            return RoomResult.invalid(errors);
        }

        RoomModel existing = current.get();
        roomRepository.update(new RoomModel(
            roomId, existing.branchId(), existing.packageId(), clean.name(), clean.roomType(), clean.nightlyRate(),
            clean.currency(), clean.capacity(), clean.baseQuantity(),
            clean.status() != null ? clean.status() : existing.status(), null));

        // A missing amenities list keeps the current amenities; an empty list clears them
        if (clean.amenities() != null) {
            roomRepository.replaceAmenities(roomId, clean.amenities());
        }

        return RoomResult.success(publishAndView(providerId, roomId));
    }

    @Override
    @Transactional
    public RoomResult addAmenity(UUID providerId, UUID roomId, String amenityCode) {
        return changeAmenity(providerId, roomId, amenityCode, true);
    }

    @Override
    @Transactional
    public RoomResult removeAmenity(UUID providerId, UUID roomId, String amenityCode) {
        return changeAmenity(providerId, roomId, amenityCode, false);
    }

    private RoomResult changeAmenity(UUID providerId, UUID roomId, String amenityCode, boolean add) {
        if (findOwnedRoom(providerId, roomId).isEmpty()) {
            return RoomResult.notFound();
        }

        String code = upper(amenityCode);
        if (code == null || !AMENITIES.contains(code)) {
            Map<String, FieldError> errors = new LinkedHashMap<>();
            Report.error(errors, "amenity", "INVALID", "Amenity must be one of " + AMENITIES);
            return RoomResult.invalid(errors);
        }

        if (add) {
            roomRepository.addAmenity(roomId, code);
        } else {
            roomRepository.removeAmenity(roomId, code);
        }
        roomRepository.touch(roomId);

        return RoomResult.success(publishAndView(providerId, roomId));
    }

    // A room is "found" only when its branch belongs to the provider; another provider's room looks missing
    private Optional<RoomModel> findOwnedRoom(UUID providerId, UUID roomId) {
        return roomRepository.findById(roomId)
            .filter(room -> branchExternalApi.isOwnedBy(room.branchId(), providerId));
    }

    // Reads the saved room back and records its listing.room-changed event in the caller's transaction
    private RoomView publishAndView(UUID providerId, UUID roomId) {
        RoomModel saved = roomRepository.findById(roomId)
            .orElseThrow(() -> new IllegalStateException("Room " + roomId + " disappeared inside its own transaction"));
        RoomView view = fullView(saved);

        outboxExternalApi.record(Topics.ROOM_CHANGED, roomId.toString(), new RoomChangedEvent(
            view.roomId(), providerId, view.branchId(), view.name(), view.roomType(), view.nightlyRate(),
            view.currency(), view.capacity(), view.baseQuantity(), view.status(), view.amenities(),
            view.packageId(), view.updatedAt()));

        return view;
    }

    // One room with its amenities and images
    private RoomView fullView(RoomModel room) {
        List<String> amenities = roomRepository.findAmenities(List.of(room.roomId())).getOrDefault(room.roomId(), List.of());
        List<ImageSummary> images = imageExternalApi.summariesFor(List.of(room.roomId())).getOrDefault(room.roomId(), List.of());
        return toView(room, amenities, images);
    }

    private static RoomView toView(RoomModel room, List<String> amenities, List<ImageSummary> images) {
        return new RoomView(room.roomId(), room.branchId(), room.name(), room.roomType(), room.nightlyRate(),
            room.currency(), room.capacity(), room.baseQuantity(), room.status(), amenities, images,
            room.packageId(), room.updatedAt());
    }

    // ---------- Validation ----------

    private record CleanForm(String name, String roomType, long nightlyRate, String currency, int capacity,
                             int baseQuantity, String status, List<String> amenities) {}

    private static CleanForm clean(RoomForm form, Map<String, FieldError> errors) {
        if (form == null) {
            form = new RoomForm(null, null, null, null, null, null, null, null);
        }

        String name = form.name() == null ? null : form.name().trim();
        if (name == null || name.isEmpty()) {
            Report.error(errors, "name", "REQUIRED", "Room name is required");
        } else if (name.length() > NAME_MAX) {
            Report.error(errors, "name", "TOO_LONG", "Room name must be at most " + NAME_MAX + " characters");
        }

        String roomType = upper(form.roomType());
        if (roomType == null) {
            Report.error(errors, "roomType", "REQUIRED", "Room type is required");
        } else if (!ROOM_TYPES.contains(roomType)) {
            Report.error(errors, "roomType", "INVALID", "Room type must be one of " + ROOM_TYPES);
        }

        if (form.nightlyRate() == null) {
            Report.error(errors, "nightlyRate", "REQUIRED", "Price per night is required");
        } else if (form.nightlyRate() < 0 || form.nightlyRate() > RATE_MAX) {
            Report.error(errors, "nightlyRate", "OUT_OF_RANGE", "Price per night must be between 0 and " + RATE_MAX);
        }

        String currency = upper(form.currency());
        if (currency == null) {
            Report.error(errors, "currency", "REQUIRED", "Currency is required");
        } else if (!CURRENCIES.contains(currency)) {
            Report.error(errors, "currency", "INVALID", "Currency must be one of " + CURRENCIES);
        }

        if (form.capacity() == null) {
            Report.error(errors, "capacity", "REQUIRED", "Capacity is required");
        } else if (form.capacity() < 1 || form.capacity() > CAPACITY_MAX) {
            Report.error(errors, "capacity", "OUT_OF_RANGE", "Capacity must be between 1 and " + CAPACITY_MAX);
        }

        if (form.baseQuantity() == null) {
            Report.error(errors, "baseQuantity", "REQUIRED", "Quantity is required");
        } else if (form.baseQuantity() < 0 || form.baseQuantity() > QUANTITY_MAX) {
            Report.error(errors, "baseQuantity", "OUT_OF_RANGE", "Quantity must be between 0 and " + QUANTITY_MAX);
        }

        String status = upper(form.status());
        if (status != null && !STATUSES.contains(status)) {
            Report.error(errors, "status", "INVALID", "Status must be one of " + STATUSES);
        }

        List<String> amenities = null;
        if (form.amenities() != null) {
            Set<String> unique = new LinkedHashSet<>();
            for (String raw : form.amenities()) {
                String code = upper(raw);
                if (code == null || !AMENITIES.contains(code)) {
                    Report.error(errors, "amenities", "INVALID", "Each amenity must be one of " + AMENITIES);
                } else {
                    unique.add(code);
                }
            }
            amenities = new ArrayList<>(unique);
        }

        if (!errors.isEmpty()) {
            return null;
        }
        return new CleanForm(name, roomType, form.nightlyRate(), currency, form.capacity(),
            form.baseQuantity(), status, amenities);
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
