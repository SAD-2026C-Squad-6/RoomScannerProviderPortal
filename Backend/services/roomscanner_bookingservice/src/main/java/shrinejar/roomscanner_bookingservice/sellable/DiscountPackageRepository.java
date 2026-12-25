package shrinejar.roomscanner_bookingservice.sellable;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

interface DiscountPackageRepository extends JpaRepository<DiscountPackage, String> {

	Optional<DiscountPackage> findByIdAndProviderId(String id, String providerId);

	List<DiscountPackage> findByProviderIdOrderByCreatedAt(String providerId);

	/** Running packages of the provider with this name, any case. */
	List<DiscountPackage> findByProviderIdAndCancelledAtIsNullAndNameIgnoreCase(String providerId, String name);
}
