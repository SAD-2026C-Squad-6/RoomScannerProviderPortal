package shrinejar.roomscanner_accountservice.account;

import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import shrinejar.roomscanner_accountservice.account.dto.ProfileChangedMessage;
import shrinejar.roomscanner_accountservice.account.lib.CloudinaryClient;
import shrinejar.roomscanner_accountservice.account.model.AccountDirectoryEntryModel;
import shrinejar.roomscanner_accountservice.account.model.AccountModel;
import tools.jackson.databind.json.JsonMapper;

/** Tells the Catalogue about changed profiles. A failed send is tried again, and a repeated message changes nothing there. */
@Component
@ConditionalOnProperty("app.profile-publisher.enabled")
class ProfilePublisher {

    private static final Logger log = LoggerFactory.getLogger(ProfilePublisher.class);

    // Created by kafka-setup. The key is the account ID, which keeps the messages of one provider in order
    private static final String PROFILE_CHANGED_TOPIC = "provider.profile-changed";
    private static final int BATCH_SIZE = 100;
    private static final int SEND_WAIT_SECONDS = 15;   // longer than Kafka's own 10 s limit, so a send has always ended
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final AccountRepository accountRepository;
    private final AccountDirectoryRepository accountDirectoryRepository;
    private final CloudinaryClient cloudinaryClient;
    private final KafkaTemplate<String, String> kafkaTemplate;

    ProfilePublisher(AccountRepository accountRepository, AccountDirectoryRepository accountDirectoryRepository,
                     CloudinaryClient cloudinaryClient, KafkaTemplate<String, String> kafkaTemplate) {
        this.accountRepository = accountRepository;
        this.accountDirectoryRepository = accountDirectoryRepository;
        this.cloudinaryClient = cloudinaryClient;
        this.kafkaTemplate = kafkaTemplate;
    }

    @Scheduled(fixedDelayString = "${app.profile-publisher.delay-ms}")
    void publishChangedProfiles() {
        for (short shardId : accountRepository.getShardIds()) {
            try {
                if (!publishShard(shardId)) {
                    return;   // Kafka is down, so the other shards would fail too
                }
            } catch (DataAccessException e) {
                // One shard being down does not stop the others
                log.warn("Could not publish the profiles of shard {}, will try again: {}", shardId, e.toString());
            }
        }
    }

    // Returns false when Kafka did not accept a message
    private boolean publishShard(short shardId) {
        for (AccountModel account : accountRepository.findUnpublished(shardId, BATCH_SIZE)) {
            // An unfinished move can leave a copy in another shard. Only the one the directory points to is real
            Optional<AccountDirectoryEntryModel> entry = accountDirectoryRepository.findById(account.id());
            if (entry.isEmpty() || entry.get().shardId() != shardId) {
                continue;
            }

            if (!sendProfile(account)) {
                return false;
            }
            accountRepository.markPublished(shardId, account.id(), account.version());
        }
        return true;
    }

    private boolean sendProfile(AccountModel account) {
        String message = JSON.writeValueAsString(new ProfileChangedMessage(
            account.id(),
            account.companyName(),
            account.providerType(),
            cloudinaryClient.buildLogoUrl(account.logoStorageKey()),
            account.version()));
        try {
            // Wait for Kafka to confirm, so that only a delivered version is marked as published
            kafkaTemplate.send(PROFILE_CHANGED_TOPIC, account.id().toString(), message).get(SEND_WAIT_SECONDS, TimeUnit.SECONDS);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();   // the service is stopping
            return false;
        } catch (RuntimeException | ExecutionException | TimeoutException e) {
            log.warn("Could not publish the profile of account {}, will try again: {}", account.id(), e.toString());
            return false;
        }
    }
}
