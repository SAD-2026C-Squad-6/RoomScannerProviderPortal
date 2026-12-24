/**
 * Kafka request and reply with the Customer Portal (#88): ask CP and wait for the answer with
 * {@link shrinejar.roomscanner_catalogueservice.partner.PartnerClient}, or answer CP with a
 * {@link shrinejar.roomscanner_catalogueservice.partner.PartnerRequestHandler}. The message format, the topics and the
 * waits are the ones in the external API contract.
 *
 * <p>Another service can take this package as it is. It also needs {@code InvalidMessageException} with the listener
 * error handler ({@code shared.kafka}), {@code Correlation} ({@code shared.logging}) and the {@code app.partner.*}
 * settings.
 */
package shrinejar.roomscanner_catalogueservice.partner;
