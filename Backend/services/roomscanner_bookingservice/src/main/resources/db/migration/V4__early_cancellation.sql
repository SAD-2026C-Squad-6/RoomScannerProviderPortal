-- A guest's cancellation that arrived before its booking request (they travel on separate Kafka topics). Kept until
-- the request arrives, which is then stored as cancelled instead of holding rooms. id is the Customer Portal's
-- booking ID, or its reference when the cancellation carries no ID.
CREATE TABLE early_cancellation (
    id character varying(255) PRIMARY KEY,
    cancelled_at timestamp(6) with time zone NOT NULL,
    received_at timestamp(6) with time zone NOT NULL
);
