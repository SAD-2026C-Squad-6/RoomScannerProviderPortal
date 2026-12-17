-- The outbox relay publishes events in the order they were written (US-0820, guide B4 and risk R4).
-- created_at is the time the transaction started, so two quick changes to one room could swap places.
-- A room's events are written while its row is locked, so this counter always follows their real order.
ALTER TABLE outbox_event ADD COLUMN sequence_no BIGINT GENERATED ALWAYS AS IDENTITY;

DROP INDEX ix_outbox_unpublished;
CREATE INDEX ix_outbox_unpublished ON outbox_event (sequence_no) WHERE published_at IS NULL;

-- Provider Portal topics start with "provider." on the team's Kafka; events saved before that use the old name.
UPDATE outbox_event SET topic = 'provider.catalogue.room-events'
WHERE topic = 'catalogue.room-events' AND published_at IS NULL;
