package shrinejar.roomscanner_catalogueservice.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import shrinejar.roomscanner_catalogueservice.provider.dto.ProfileChangedMessage;
import shrinejar.roomscanner_catalogueservice.shared.kafka.InvalidMessageException;
import shrinejar.roomscanner_catalogueservice.shared.logging.Correlation;
import tools.jackson.databind.json.JsonMapper;

/** Reading the Kafka message: only the public fields, and a broken message is never retried. */
@ExtendWith(MockitoExtension.class)
class ProviderProfileListenerTest {

    private static final String PROVIDER = "9daf4ec4-f022-5c60-857c-7075316d9512";

    @Mock
    private ProviderProfileApi providerProfileApi;

    private ProviderProfileListener listener;

    @BeforeEach
    void setUp() {
        listener = new ProviderProfileListener(providerProfileApi, JsonMapper.builder().build());
    }

    private static ConsumerRecord<String, String> record(String value) {
        return new ConsumerRecord<>("provider.profile-changed", 0, 0L, PROVIDER, value);
    }

    @Test
    void readsThePublicFieldsAndDropsTheRest() {
        listener.onProfileChanged(record("""
            {"providerId": "%s", "companyName": "Sheraton", "providerType": "HOTEL", "logoUrl": null, "version": 3,
             "email": "owner@sheraton.example", "phone": "+84901234567", "country": "VN", "address": "88 Dong Khoi"}
            """.formatted(PROVIDER)));

        verify(providerProfileApi).apply(new ProfileChangedMessage(PROVIDER, "Sheraton", "HOTEL", null, 3L));
    }

    @Test
    void sendsBrokenJsonStraightToTheDeadLetterTopic() {
        assertThatThrownBy(() -> listener.onProfileChanged(record("{not json")))
            .isInstanceOf(InvalidMessageException.class);
        assertThatThrownBy(() -> listener.onProfileChanged(record("")))
            .isInstanceOf(InvalidMessageException.class);
        verifyNoInteractions(providerProfileApi);
    }

    @Test
    void logsWithAccountsCorrelationIdOrElseTheProviderId() {
        AtomicReference<String> seen = new AtomicReference<>();
        when(providerProfileApi.apply(any())).thenAnswer(call -> {
            seen.set(Correlation.current());
            return true;
        });
        String body = "{\"providerId\": \"%s\", \"companyName\": \"Rex\", \"providerType\": \"HOTEL\", \"version\": 1}".formatted(PROVIDER);

        listener.onProfileChanged(record(body));
        assertThat(seen).hasValue(PROVIDER);

        ConsumerRecord<String, String> withHeader = record(body);
        withHeader.headers().add("correlationId", "acc-77".getBytes(StandardCharsets.UTF_8));
        listener.onProfileChanged(withHeader);
        assertThat(seen).hasValue("acc-77");
        assertThat(Correlation.current()).isNull();
    }
}
