package shrinejar.roomscanner_accountservice.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaTemplate;

import shrinejar.roomscanner_accountservice.account.lib.CloudinaryClient;
import shrinejar.roomscanner_accountservice.account.model.AccountDirectoryEntryModel;
import shrinejar.roomscanner_accountservice.account.model.AccountModel;
import shrinejar.roomscanner_accountservice.account.model.PmsSubscriptionModel;
import shrinejar.roomscanner_accountservice.shared.enums.AuthProvider;
import shrinejar.roomscanner_accountservice.shared.enums.ProviderType;
import shrinejar.roomscanner_accountservice.shared.enums.Role;

/** Which profiles are sent and when they are marked as sent. The database and Kafka are faked. */
class ProfilePublisherTest {

    private static final String TOPIC = "provider.profile-changed";
    private static final short VN = 1;
    private static final short AU = 2;
    private static final UUID LAN = UUID.fromString("9daf4ec4-f022-5c60-857c-7075316d9512");
    private static final UUID MAI = UUID.fromString("a02ae9b4-3457-4e49-9587-d5e8a36996c5");

    private final AccountRepository shards = mock(AccountRepository.class);
    private final AccountDirectoryRepository directory = mock(AccountDirectoryRepository.class);
    private final CloudinaryClient cloudinary = mock(CloudinaryClient.class);
    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
    private final ProfilePublisher publisher = new ProfilePublisher(shards, directory, cloudinary, kafka);

    @BeforeEach
    void lanIsInVietnamAndMaiInAustralia() {
        when(shards.getShardIds()).thenReturn(new LinkedHashSet<>(List.of((short) 0, VN, AU)));
        when(shards.findUnpublished(eq(VN), anyInt())).thenReturn(List.of(account(LAN, 3, "provider-logos/a")));
        when(shards.findUnpublished(eq(AU), anyInt())).thenReturn(List.of(account(MAI, 2, null)));
        when(directory.findById(LAN)).thenReturn(Optional.of(entry(LAN, VN)));
        when(directory.findById(MAI)).thenReturn(Optional.of(entry(MAI, AU)));
        when(cloudinary.buildLogoUrl("provider-logos/a")).thenReturn("https://cdn.example/a.webp");
        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(null));
    }

    @Test
    void sendsOnlyThePublicFieldsInTheFormatOfTheCatalogue() {
        publisher.publishChangedProfiles();

        ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
        verify(kafka).send(eq(TOPIC), eq(LAN.toString()), message.capture());
        assertThat(message.getValue()).isEqualTo("{\"providerId\":\"" + LAN + "\",\"companyName\":\"Saigon River\","
            + "\"providerType\":\"HOTEL\",\"logoUrl\":\"https://cdn.example/a.webp\",\"version\":3}");
    }

    @Test
    void aProfileWithoutALogoIsSentWithNull() {
        publisher.publishChangedProfiles();

        ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
        verify(kafka).send(eq(TOPIC), eq(MAI.toString()), message.capture());
        assertThat(message.getValue()).contains("\"logoUrl\":null");
    }

    // The version that was sent is marked, not the current one: an edit made meanwhile must still be sent
    @Test
    void marksTheSentVersionInItsOwnShardAfterSending() {
        publisher.publishChangedProfiles();

        InOrder order = inOrder(kafka, shards);
        order.verify(kafka).send(eq(TOPIC), eq(LAN.toString()), anyString());
        order.verify(shards).markPublished(VN, LAN, 3);
        order.verify(kafka).send(eq(TOPIC), eq(MAI.toString()), anyString());
        order.verify(shards).markPublished(AU, MAI, 2);
    }

    @Test
    void aCopyInAShardTheDirectoryDoesNotPointToIsNotSent() {
        when(directory.findById(LAN)).thenReturn(Optional.of(entry(LAN, AU)));
        when(directory.findById(MAI)).thenReturn(Optional.empty());

        publisher.publishChangedProfiles();

        verifyNoInteractions(kafka);
        verify(shards, never()).markPublished(anyShort(), any(), anyLong());
    }

    @Test
    void aFailedSendIsNotMarkedAndEndsTheRound() {
        when(kafka.send(anyString(), anyString(), anyString()))
            .thenReturn(CompletableFuture.failedFuture(new KafkaException("not delivered")));

        publisher.publishChangedProfiles();

        verify(kafka, times(1)).send(anyString(), anyString(), anyString());
        verify(shards, never()).markPublished(anyShort(), any(), anyLong());
    }

    @Test
    void kafkaBeingUnreachableIsTriedAgainInTheNextRound() {
        when(kafka.send(anyString(), anyString(), anyString()))
            .thenThrow(new KafkaException("no broker"))
            .thenReturn(CompletableFuture.completedFuture(null));

        publisher.publishChangedProfiles();
        verify(shards, never()).markPublished(anyShort(), any(), anyLong());

        publisher.publishChangedProfiles();
        verify(shards).markPublished(VN, LAN, 3);
        verify(shards).markPublished(AU, MAI, 2);
    }

    @Test
    void oneShardBeingDownDoesNotStopTheOthers() {
        when(shards.findUnpublished(eq(VN), anyInt())).thenThrow(new DataAccessResourceFailureException("shard 1 is down"));

        publisher.publishChangedProfiles();

        verify(shards).markPublished(AU, MAI, 2);
    }

    // Stopping the service interrupts the wait. The thread must stay interrupted, or it would not stop
    @Test
    void stoppingTheServiceLeavesTheProfileUnpublished() {
        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(new CompletableFuture<>());
        Thread.currentThread().interrupt();

        publisher.publishChangedProfiles();

        assertThat(Thread.interrupted()).isTrue();
        verify(shards, never()).markPublished(anyShort(), any(), anyLong());
    }

    private static AccountModel account(UUID id, long version, String logoStorageKey) {
        return new AccountModel(id, "lan@gmail.com", "+84", "912345678", "VN", "Saigon River", "1 Le Loi", "hash",
            AuthProvider.LOCAL, Role.values()[0], true, ProviderType.HOTEL, logoStorageKey, PmsSubscriptionModel.NONE, version);
    }

    private static AccountDirectoryEntryModel entry(UUID id, short shardId) {
        return new AccountDirectoryEntryModel(id, "lan@gmail.com", "+84", "912345678", shardId, null);
    }
}
