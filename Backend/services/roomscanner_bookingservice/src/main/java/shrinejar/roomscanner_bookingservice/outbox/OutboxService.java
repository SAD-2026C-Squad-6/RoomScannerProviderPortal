package shrinejar.roomscanner_bookingservice.outbox;

import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.databind.json.JsonMapper;

@Service
class OutboxService implements OutboxExternalApi {

    private final OutboxRepository outboxRepository;
    private final JsonMapper jsonMapper;
    private final Map<Short, PlatformTransactionManager> shardTransactionManagers;

    OutboxService(
        OutboxRepository outboxRepository,
        JsonMapper jsonMapper,
        @Qualifier("bookingDBTransactionManagers") Map<Short, PlatformTransactionManager> shardTransactionManagers
    ) {
        this.outboxRepository = outboxRepository;
        this.jsonMapper = jsonMapper;
        this.shardTransactionManagers = shardTransactionManagers;
    }

    @Override
    public void record(short shardId, String topic, String key, Object payload) {
        String message = jsonMapper.writeValueAsString(payload);

        // MANDATORY joins the caller's transaction and fails without one: an event saved on its own could tell
        // about a change that was rolled back
        TransactionTemplate callersTransaction = new TransactionTemplate(shardTransactionManagers.get(shardId));
        callersTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_MANDATORY);
        callersTransaction.executeWithoutResult(status ->
            outboxRepository.insert(shardId, UUID.randomUUID(), topic, key, message));
    }
}
