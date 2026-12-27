package shrinejar.roomscanner_catalogueservice.readmodel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import shrinejar.roomscanner_catalogueservice.readmodel.dto.Money;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.RoomOffer;
import shrinejar.roomscanner_catalogueservice.readmodel.dto.Stay;
import shrinejar.roomscanner_catalogueservice.shared.logging.AttentionCode;
import shrinejar.roomscanner_catalogueservice.shared.logging.AttentionLog;
import tools.jackson.databind.json.JsonMapper;

/**
 * The read model on a real Redis, read the way the team's will be: with a user that may only read price:v1:* and
 * avail:v1:*. Booking and payment's writes are played by the admin connection. Skipped when Docker is not running.
 */
@Testcontainers(disabledWithoutDocker = true)
class RedisReadModelTest {

    private static final LocalDate JAN_30 = LocalDate.parse("2027-01-30");

    @Container
    private static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    private static LettuceConnectionFactory adminFactory;
    private static LettuceConnectionFactory readOnlyFactory;
    private static StringRedisTemplate booking;   // writes like Booking and payment
    private static StringRedisTemplate catalogue; // reads like this service

    private final AttentionLog attentionLog = mock(AttentionLog.class);
    private ReadModelExternalApi readModel;

    @BeforeAll
    static void connect() throws Exception {
        REDIS.execInContainer("redis-cli", "ACL", "SETUSER", "catalogue", "on", ">read-only-pw", "resetkeys",
            "%R~price:v1:*", "%R~avail:v1:*", "+@read", "+@connection");
        adminFactory = factory(null, null);
        readOnlyFactory = factory("catalogue", "read-only-pw");
        booking = new StringRedisTemplate(adminFactory);
        catalogue = new StringRedisTemplate(readOnlyFactory);
    }

    private static LettuceConnectionFactory factory(String user, String password) {
        RedisStandaloneConfiguration config = new RedisStandaloneConfiguration(REDIS.getHost(), REDIS.getMappedPort(6379));
        if (user != null) {
            config.setUsername(user);
            config.setPassword(password);
        }
        LettuceConnectionFactory factory = new LettuceConnectionFactory(config,
            LettuceClientConfiguration.builder().commandTimeout(Duration.ofSeconds(2)).build());
        factory.afterPropertiesSet();
        factory.start();
        return factory;
    }

    @AfterAll
    static void disconnect() {
        adminFactory.destroy();
        readOnlyFactory.destroy();
    }

    @BeforeEach
    void setUp() {
        readModel = new RedisReadModel(catalogue, JsonMapper.builder().build(), attentionLog);
    }

    private static void price(UUID roomId, long amount, String discount) {
        booking.opsForValue().set("price:v1:" + roomId, """
            {"pricePerNight": {"amount": %d, "currency": "USD"}, "baseQuantity": 4, "discount": %s,
             "asOf": "2026-12-17T09:00:00Z", "version": 12}""".formatted(amount, discount));
    }

    private static void free(UUID roomId, String month, Map<String, String> nights) {
        booking.opsForHash().putAll("avail:v1:" + roomId + ":" + month, nights);
    }

    @Test
    void readsThePriceAndDiscountForARoomsDetails() {
        UUID roomId = UUID.randomUUID();
        price(roomId, 5000, """
            {"packageId": "4f1d2c3b-0000-4000-8000-000000000010", "name": "Spring Premium 10%", "type": "PERCENT",
             "value": 10, "currency": null, "effectiveUntil": "2027-06-30T00:00:00Z"}""");

        RoomOffer offer = readModel.read(List.of(roomId), null).get(roomId);

        assertThat(offer.known()).isTrue();
        assertThat(offer.availableQuantity()).isNull();   // no stay asked for
        assertThat(offer.sellable().pricePerNight()).isEqualTo(new Money(5000, "USD"));
        assertThat(offer.sellable().baseQuantity()).isEqualTo(4);
        assertThat(offer.sellable().discount().name()).isEqualTo("Spring Premium 10%");
        assertThat(offer.sellable().asOf()).isEqualTo(OffsetDateTime.parse("2026-12-17T09:00:00Z"));
        verify(attentionLog, never()).raise(any(), any());
    }

    @Test
    void takesTheLowestFreeCountOverTheStayEvenAcrossMonths() {
        UUID roomId = UUID.randomUUID();
        price(roomId, 5000, "null");
        free(roomId, "2027-01", Map.of("2027-01-30", "5", "2027-01-31", "2"));
        free(roomId, "2027-02", Map.of("2027-02-01", "4", "2027-02-02", "0"));   // checkout day: not a night of the stay

        RoomOffer offer = readModel.read(List.of(roomId), new Stay(JAN_30, LocalDate.parse("2027-02-02"))).get(roomId);

        assertThat(offer.availableQuantity()).isEqualTo(2);
    }

    @Test
    void addsUpAProvidersRoomsItHasNumbersFor() {
        UUID twin = UUID.randomUUID();
        UUID dbl = UUID.randomUUID();
        UUID unknown = UUID.randomUUID();
        for (UUID roomId : List.of(twin, dbl)) {
            price(roomId, 5000, "null");
        }
        free(twin, "2027-01", Map.of("2027-01-30", "3"));
        free(dbl, "2027-01", Map.of("2027-01-30", "2"));

        Map<UUID, RoomOffer> offers = readModel.read(List.of(twin, dbl, unknown), new Stay(JAN_30, JAN_30.plusDays(1)));

        assertThat(ReadModelExternalApi.totalAvailable(offers.values())).isEqualTo(5);
        assertThat(offers.get(unknown)).isEqualTo(RoomOffer.CHECK_AVAILABILITY);
    }

    @Test
    void showsRoomsWithMissingKeysAsCheckAvailabilityAndRaisesOneAlertListingThemAll() {
        UUID priced = UUID.randomUUID();
        UUID noPrice = UUID.randomUUID();
        UUID missingNight = UUID.randomUUID();
        price(priced, 5000, "null");
        free(priced, "2027-01", Map.of("2027-01-30", "3", "2027-01-31", "3"));
        free(noPrice, "2027-01", Map.of("2027-01-30", "3", "2027-01-31", "3"));
        price(missingNight, 7000, "null");
        free(missingNight, "2027-01", Map.of("2027-01-30", "3"));   // the 31st is missing

        Map<UUID, RoomOffer> offers = readModel.read(List.of(priced, noPrice, missingNight), new Stay(JAN_30, JAN_30.plusDays(2)));

        assertThat(offers.get(priced).availableQuantity()).isEqualTo(3);
        assertThat(offers.get(noPrice)).isEqualTo(RoomOffer.CHECK_AVAILABILITY);
        assertThat(offers.get(missingNight)).isEqualTo(RoomOffer.CHECK_AVAILABILITY);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, ?>> details = ArgumentCaptor.forClass(Map.class);
        verify(attentionLog, times(1)).raise(eq(AttentionCode.READ_MODEL_KEY_MISSING), details.capture());
        Map<String, Object> raised = Map.copyOf(details.getValue());
        assertThat(raised).containsEntry("roomIds", List.of(noPrice, missingNight))
            .containsEntry("missingKeys", List.of("avail:v1:" + missingNight + ":2027-01", "price:v1:" + noPrice));
    }

    @Test
    void showsEveryRoomAsCheckAvailabilityWhenRedisDoesNotAnswerAndRaisesNothing() {
        UUID roomId = UUID.randomUUID();
        LettuceConnectionFactory nowhere = new LettuceConnectionFactory(new RedisStandaloneConfiguration("localhost", 1),
            LettuceClientConfiguration.builder().commandTimeout(Duration.ofMillis(300)).build());
        nowhere.afterPropertiesSet();
        nowhere.start();
        try {
            ReadModelExternalApi down = new RedisReadModel(new StringRedisTemplate(nowhere), JsonMapper.builder().build(), attentionLog);

            assertThat(down.read(List.of(roomId), new Stay(JAN_30, JAN_30.plusDays(1))))
                .containsExactly(Map.entry(roomId, RoomOffer.CHECK_AVAILABILITY));
            verify(attentionLog, never()).raise(any(), any());   // a WARN line, as the rooms still show
        } finally {
            nowhere.destroy();
        }
    }

    @Test
    void readsWithAUserThatCannotWrite() {
        UUID roomId = UUID.randomUUID();

        assertThatThrownBy(() -> catalogue.opsForValue().set("price:v1:" + roomId, "{}"))
            .isInstanceOf(DataAccessException.class);   // NOPERM: prices are never written from here
        assertThat(readModel.read(List.of(), null)).isEmpty();
    }
}
