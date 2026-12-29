package shrinejar.roomscanner_bookingservice.inventory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import shrinejar.roomscanner_bookingservice.inventory.dto.AssignPackageRequest;
import shrinejar.roomscanner_bookingservice.inventory.dto.CreatePackageRequest;
import shrinejar.roomscanner_bookingservice.inventory.dto.DiscountPackageResponse;
import shrinejar.roomscanner_bookingservice.inventory.dto.RoomPolicyResponse;
import shrinejar.roomscanner_bookingservice.inventory.dto.UpdatePackageRequest;
import shrinejar.roomscanner_bookingservice.inventory.model.DiscountPackageModel;
import shrinejar.roomscanner_bookingservice.room.RoomExternalApi;
import shrinejar.roomscanner_bookingservice.room.model.RoomModel;
import shrinejar.roomscanner_bookingservice.shared.FieldErrorsException;
import shrinejar.roomscanner_bookingservice.shared.RefusalException;
import shrinejar.roomscanner_bookingservice.shared.dto.FieldError;
import shrinejar.roomscanner_bookingservice.shared.dto.Page;
import shrinejar.roomscanner_bookingservice.shared.helper.ShardRouter;

@Service
class DiscountService implements DiscountInternalApi {

    private static final int NAME_MAX = 60;
    private static final int PERCENT_MIN = 1;
    private static final int PERCENT_MAX = 50;

    private final DiscountRepository discountRepository;
    private final RoomExternalApi roomExternalApi;
    private final Map<Short, PlatformTransactionManager> shardTransactionManagers;

    DiscountService(
        DiscountRepository discountRepository,
        RoomExternalApi roomExternalApi,
        @Qualifier("bookingDBTransactionManagers") Map<Short, PlatformTransactionManager> shardTransactionManagers
    ) {
        this.discountRepository = discountRepository;
        this.roomExternalApi = roomExternalApi;
        this.shardTransactionManagers = shardTransactionManagers;
    }

    @Override
    public Page<DiscountPackageResponse> list(UUID providerId) {
        short shardId = ShardRouter.getDestinationShard(providerId);
        Map<UUID, Long> roomCounts = countRooms(shardId, providerId);
        return Page.of(discountRepository.findAll(shardId, providerId).stream()
            .map(saved -> DiscountPackageResponse.of(saved, roomCounts.getOrDefault(saved.packageId(), 0L))).toList());
    }

    @Override
    public DiscountPackageResponse create(UUID providerId, CreatePackageRequest request) {
        List<FieldError> errors = new ArrayList<>();
        checkName(request.name(), errors);
        if (!"PERCENT".equals(request.type())) {
            errors.add(new FieldError("type", "INVALID_VALUE", "Only PERCENT is supported."));
        }
        checkPercent(request.value(), errors);
        refuseIfAny(errors);

        short shardId = ShardRouter.getDestinationShard(providerId);
        return DiscountPackageResponse.of(withFreeName(() ->
            discountRepository.insert(shardId, UUID.randomUUID(), providerId, request.name().strip(), request.value())), 0);
    }

    @Override
    public DiscountPackageResponse update(UUID providerId, UUID packageId, UpdatePackageRequest request) {
        List<FieldError> errors = new ArrayList<>();
        if (request.version() == null) {
            errors.add(new FieldError("version", "REQUIRED", "Required"));
        }
        if (request.name() != null) {
            checkName(request.name(), errors);
        }
        if (request.value() != null) {
            checkPercent(request.value(), errors);
        }
        refuseIfAny(errors);

        short shardId = ShardRouter.getDestinationShard(providerId);
        return inTransaction(shardId, () -> {
            DiscountPackageModel saved = lock(shardId, providerId, packageId);
            long roomCount = countRooms(shardId, providerId).getOrDefault(packageId, 0L);
            if (saved.version() != request.version()) {
                throw RefusalException.outdated(DiscountPackageResponse.of(saved, roomCount));
            }
            refuseIfCancelled(saved);
            String name = request.name() == null ? saved.name() : request.name().strip();
            int percentOff = request.value() == null ? saved.percentOff() : request.value();
            return DiscountPackageResponse.of(
                withFreeName(() -> discountRepository.update(shardId, packageId, name, percentOff)), roomCount);
        });
    }

    @Override
    public DiscountPackageResponse cancel(UUID providerId, UUID packageId) {
        short shardId = ShardRouter.getDestinationShard(providerId);
        return inTransaction(shardId, () -> {
            DiscountPackageModel saved = lock(shardId, providerId, packageId);
            if (saved.cancelledAt() == null) {
                saved = discountRepository.cancel(shardId, packageId);
                roomExternalApi.takeOffPackage(shardId, providerId, packageId);
            }
            return DiscountPackageResponse.of(saved, 0);
        });
    }

    @Override
    public Page<RoomPolicyResponse> listRooms(UUID providerId) {
        return Page.of(roomExternalApi.findOnSale(ShardRouter.getDestinationShard(providerId), providerId).stream()
            .map(room -> RoomPolicyResponse.of(room, room.packageId())).toList());
    }

    @Override
    public RoomPolicyResponse assign(UUID providerId, UUID roomId, AssignPackageRequest request) {
        short shardId = ShardRouter.getDestinationShard(providerId);
        return inTransaction(shardId, () -> {
            // The package is locked, so it cannot be cancelled between this check and the change of the room
            if (request.packageId() != null) {
                refuseIfCancelled(lock(shardId, providerId, request.packageId()));
            }
            RoomModel room = roomExternalApi.lock(shardId, providerId, roomId).orElseThrow(() -> RefusalException.notFound("Room"));
            roomExternalApi.setPackage(shardId, roomId, request.packageId());
            return RoomPolicyResponse.of(room, request.packageId());
        });
    }

    private <T> T inTransaction(short shardId, Supplier<T> work) {
        return new TransactionTemplate(shardTransactionManagers.get(shardId)).execute(status -> work.get());
    }

    private DiscountPackageModel lock(short shardId, UUID providerId, UUID packageId) {
        return discountRepository.findForUpdate(shardId, providerId, packageId)
            .orElseThrow(() -> RefusalException.notFound("Package"));
    }

    private Map<UUID, Long> countRooms(short shardId, UUID providerId) {
        return roomExternalApi.findOnSale(shardId, providerId).stream().filter(room -> room.packageId() != null)
            .collect(Collectors.groupingBy(RoomModel::packageId, Collectors.counting()));
    }

    // The database refuses a name another running package has, also when two are saved at the same time
    private static DiscountPackageModel withFreeName(Supplier<DiscountPackageModel> save) {
        try {
            return save.get();
        } catch (DuplicateKeyException ex) {
            throw RefusalException.conflict("NAME_TAKEN", "A package with this name already exists.");
        }
    }

    private static void refuseIfCancelled(DiscountPackageModel saved) {
        if (saved.cancelledAt() != null) {
            throw RefusalException.conflict("PACKAGE_CANCELLED", "This package is cancelled.");
        }
    }

    private static void checkName(String name, List<FieldError> errors) {
        if (name == null || name.isBlank()) {
            errors.add(new FieldError("name", "REQUIRED", "Give the package a name."));
        } else if (name.strip().length() > NAME_MAX) {
            errors.add(new FieldError("name", "INVALID_LENGTH", "Use " + NAME_MAX + " characters or fewer."));
        }
    }

    private static void checkPercent(Integer percent, List<FieldError> errors) {
        if (percent == null || percent < PERCENT_MIN || percent > PERCENT_MAX) {
            errors.add(new FieldError("value", percent == null ? "REQUIRED" : "OUT_OF_RANGE",
                "A whole number from " + PERCENT_MIN + " to " + PERCENT_MAX + "."));
        }
    }

    private static void refuseIfAny(List<FieldError> errors) {
        if (!errors.isEmpty()) {
            throw FieldErrorsException.invalid(errors);
        }
    }
}
