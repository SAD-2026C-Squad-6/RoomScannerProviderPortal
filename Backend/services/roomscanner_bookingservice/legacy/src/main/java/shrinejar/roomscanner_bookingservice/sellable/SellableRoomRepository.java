package shrinejar.roomscanner_bookingservice.sellable;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import jakarta.persistence.LockModeType;

public interface SellableRoomRepository extends JpaRepository<SellableRoom, String> {

	/** Rooms on sale that already have a name (copied from room.created). */
	List<SellableRoom> findByProviderIdAndClosedFalseAndNameNotNullOrderByName(String providerId);

	/** The provider's rooms on a package, on sale or not. */
	List<SellableRoom> findByProviderIdAndPackageId(String providerId, String packageId);

	/** Locks the room so two approvals for it run one after the other. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select r from SellableRoom r where r.roomId = :roomId")
	Optional<SellableRoom> findForUpdate(String roomId);

	/** The room's price or free rooms changed: the read model must be written again. Call inside the change's transaction. */
	@Modifying
	@Query("update SellableRoom r set r.readModelVersion = r.readModelVersion + 1 where r.roomId = :roomId")
	int touch(String roomId);

	/** Every room is written again: rolls the 12-month window forward and repairs lost keys. */
	@Modifying
	@Query("update SellableRoom r set r.readModelVersion = r.readModelVersion + 1")
	int touchAll();

	@Query("select r from SellableRoom r where r.readModelVersion > r.publishedVersion order by r.roomId")
	List<SellableRoom> findBehindReadModel(Limit limit);

	@Modifying
	@Query("update SellableRoom r set r.publishedVersion = :version where r.roomId = :roomId and r.publishedVersion < :version")
	int published(String roomId, long version);
}
