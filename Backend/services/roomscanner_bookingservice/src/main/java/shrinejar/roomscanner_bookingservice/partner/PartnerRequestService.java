package shrinejar.roomscanner_bookingservice.partner;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.databind.JsonNode;

/**
 * Answers a request of the Customer Portal. CP sends it again when a reply is late: a change is done once and gets the
 * saved reply, a read runs again. The reply is saved in the transaction of the work, so there is never one without the
 * other.
 */
@Service
class PartnerRequestService {

    private static final Logger log = LoggerFactory.getLogger(PartnerRequestService.class);

    private final ProcessedRequestRepository processedRequestRepository;
    private final PartnerMessages messages;
    private final Map<Short, PlatformTransactionManager> shardTransactionManagers;

    PartnerRequestService(
        ProcessedRequestRepository processedRequestRepository,
        PartnerMessages messages,
        @Qualifier("bookingDBTransactionManagers") Map<Short, PlatformTransactionManager> shardTransactionManagers
    ) {
        this.processedRequestRepository = processedRequestRepository;
        this.messages = messages;
        this.shardTransactionManagers = shardTransactionManagers;
    }

    /** Returns the complete reply. The message is JSON with a correlationId; everything else is checked here. */
    String answer(short shardId, PartnerRequestHandler handler, String value) {
        JsonNode message = messages.parse(value);
        String correlationId = PartnerMessages.text(message, "correlationId");
        String messageId = PartnerMessages.text(message, "messageId");
        if (messageId == null) {
            return refuse(correlationId, handler, invalid("messageId", "Is required"));
        }
        if (!PartnerMessages.SCHEMA_VERSION.equals(PartnerMessages.text(message, "schemaVersion"))) {
            return refuse(correlationId, handler, invalid("schemaVersion", "Must be " + PartnerMessages.SCHEMA_VERSION));
        }

        // Not the whole message: a resend may carry a new sentAt
        String bodyHash = hash(handler.operation() + message.path("data"));
        Optional<ProcessedRequest> processed = handler.isRead()
            ? Optional.empty()
            : processedRequestRepository.find(shardId, messageId);
        if (processed.isPresent()) {
            return processed.get().bodyHash().equals(bodyHash)
                ? processed.get().reply()
                : refuse(correlationId, handler, invalid("messageId", "Was already used for another request"));
        }

        PartnerRequest request = new PartnerRequest(messageId, correlationId, PartnerMessages.text(message, "sentAt"), message.path("data"));
        try {
            return new TransactionTemplate(shardTransactionManagers.get(shardId)).execute(status -> {
                Object result = handler.handle(shardId, request);
                String reply = result instanceof PartnerError error ? refuse(correlationId, handler, error)
                    : messages.reply(correlationId, handler.operation(), result);
                save(handler, shardId, messageId, bodyHash, reply);
                return reply;
            });
        } catch (PartnerException ex) {
            String refusal = refuse(correlationId, handler, ex.error());
            save(handler, shardId, messageId, bodyHash, refusal);
            return refusal;
        } catch (CannotCreateTransactionException | TransactionSystemException | DataAccessResourceFailureException ex) {
            throw ex;   // the shard is down: the request waits in Kafka until it is back, so no paid order is lost
        } catch (RuntimeException ex) {
            log.error("Could not answer {}", handler.operation(), ex);
            // Not saved, so CP can ask again
            return messages.errorReply(correlationId, handler.operation(), new PartnerError(PartnerError.INTERNAL,
                "The Provider Portal could not answer. Try again later.", List.of()));
        }
    }

    private void save(PartnerRequestHandler handler, short shardId, String messageId, String bodyHash, String reply) {
        if (!handler.isRead()) {
            processedRequestRepository.insert(shardId, messageId, bodyHash, reply);
        }
    }

    private String refuse(String correlationId, PartnerRequestHandler handler, PartnerError error) {
        log.info("Refused {}: {}", handler.operation(), error.code());
        return messages.errorReply(correlationId, handler.operation(), error);
    }

    private static PartnerError invalid(String field, String issue) {
        return new PartnerError(PartnerError.INVALID_REQUEST, "The request is not valid",
            List.of(new PartnerError.Detail(field, issue)));
    }

    private static String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);   // every Java has SHA-256
        }
    }
}
