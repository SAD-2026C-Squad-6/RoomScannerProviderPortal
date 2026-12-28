package shrinejar.roomscanner_catalogueservice.outbox;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;

@Service
class OutboxService implements OutboxExternalApi {

    private final OutboxRepository outboxRepository;
    private final JsonMapper jsonMapper;

    OutboxService(OutboxRepository outboxRepository, JsonMapper jsonMapper) {
        this.outboxRepository = outboxRepository;
        this.jsonMapper = jsonMapper;
    }

    // MANDATORY: an event without the caller's transaction could be saved for a change that rolled back
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(String topic, String key, Object payload) {
        outboxRepository.insert(UUID.randomUUID(), topic, key, jsonMapper.writeValueAsString(payload), true);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordMessage(String topic, String key, String message) {
        outboxRepository.insert(UUID.randomUUID(), topic, key, message, false);
    }
}
