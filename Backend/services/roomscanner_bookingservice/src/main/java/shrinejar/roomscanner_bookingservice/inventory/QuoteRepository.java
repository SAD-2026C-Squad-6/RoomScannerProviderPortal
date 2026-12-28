package shrinejar.roomscanner_bookingservice.inventory;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import shrinejar.roomscanner_bookingservice.inventory.model.QuoteModel;

@Repository
class QuoteRepository {

    private final Map<Short, JdbcClient> shardClients;

    QuoteRepository(@Qualifier("bookingDBClients") Map<Short, JdbcClient> shardClients) {
        this.shardClients = shardClients;
    }

    void insert(short shardId, QuoteModel quote) {
        shardClients.get(shardId)
            .sql("""
                INSERT INTO quote (quote_id, provider_id, room_id, check_in, check_out, room_quantity, adults, children,
                                   premium, nightly_rate, package_id, package_name, discount_amount, total_amount,
                                   currency, expires_at)
                VALUES (:quoteId, :providerId, :roomId, :checkIn, :checkOut, :roomQuantity, :adults, :children,
                        :premium, :nightlyRate, :packageId, :packageName, :discountAmount, :totalAmount,
                        :currency, :expiresAt)
                """)
            .paramSource(quote)
            .update();
    }

    Optional<QuoteModel> find(short shardId, UUID providerId, UUID quoteId) {
        return shardClients.get(shardId)
            .sql("SELECT * FROM quote WHERE quote_id = :quoteId AND provider_id = :providerId")
            .param("quoteId", quoteId)
            .param("providerId", providerId)
            .query(QuoteModel.class)
            .optional();
    }
}
