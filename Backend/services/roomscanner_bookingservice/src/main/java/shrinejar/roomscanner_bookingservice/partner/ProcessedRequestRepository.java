package shrinejar.roomscanner_bookingservice.partner;

import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class ProcessedRequestRepository {

    private final Map<Short, JdbcClient> shardClients;

    ProcessedRequestRepository(@Qualifier("bookingDBClients") Map<Short, JdbcClient> shardClients) {
        this.shardClients = shardClients;
    }

    Optional<ProcessedRequest> find(short shardId, String messageId) {
        return shardClients.get(shardId)
            .sql("SELECT body_hash, reply FROM processed_request WHERE message_id = :messageId")
            .param("messageId", messageId)
            .query(ProcessedRequest.class)
            .optional();
    }

    void insert(short shardId, String messageId, String bodyHash, String reply) {
        shardClients.get(shardId)
            .sql("INSERT INTO processed_request (message_id, body_hash, reply) VALUES (:messageId, :bodyHash, :reply)")
            .param("messageId", messageId)
            .param("bodyHash", bodyHash)
            .param("reply", reply)
            .update();
    }
}
