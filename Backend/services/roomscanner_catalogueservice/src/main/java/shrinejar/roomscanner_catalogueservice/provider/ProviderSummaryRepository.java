package shrinejar.roomscanner_catalogueservice.provider;

import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import shrinejar.roomscanner_catalogueservice.provider.dto.ProviderSummary;

@Repository
class ProviderSummaryRepository {

    private final JdbcClient catalogueDBClient;

    ProviderSummaryRepository(@Qualifier("catalogueDBClient") JdbcClient catalogueDBClient) {
        this.catalogueDBClient = catalogueDBClient;
    }

    /**
     * Inserts the provider, or replaces it only when the version is newer. One statement, so two updates arriving
     * together can never let the older one win. Returns false when the stored version was the same or newer.
     */
    boolean saveIfNewer(ProviderSummary summary) {
        return catalogueDBClient
            .sql("""
                INSERT INTO provider_summary (provider_id, company_name, provider_type, logo_url, source_version, source_updated_at)
                VALUES (:providerId, :companyName, :providerType, :logoUrl, :version, now())
                ON CONFLICT (provider_id) DO UPDATE
                SET company_name = EXCLUDED.company_name,
                    provider_type = EXCLUDED.provider_type,
                    logo_url = EXCLUDED.logo_url,
                    source_version = EXCLUDED.source_version,
                    source_updated_at = EXCLUDED.source_updated_at
                WHERE provider_summary.source_version < EXCLUDED.source_version
                """)
            .param("providerId", summary.providerId())
            .param("companyName", summary.companyName())
            .param("providerType", summary.providerType().name())
            .param("logoUrl", summary.logoUrl())
            .param("version", summary.version())
            .update() == 1;
    }

    Optional<ProviderSummary> findById(UUID providerId) {
        return catalogueDBClient
            .sql("""
                SELECT provider_id, company_name, provider_type, logo_url, source_version AS version
                FROM provider_summary WHERE provider_id = :providerId
                """)
            .param("providerId", providerId)
            .query(ProviderSummary.class)
            .optional();
    }
}
