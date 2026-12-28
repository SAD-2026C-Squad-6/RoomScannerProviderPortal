-- Booking schema as Hibernate created it before Flyway; every shard has the same tables.
CREATE TABLE public.booking (
    id character varying(255) NOT NULL,
    answered_at timestamp(6) with time zone,
    check_in date NOT NULL,
    check_out date NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    currency character varying(255) NOT NULL,
    guest_name character varying(255) NOT NULL,
    provider_id character varying(255) NOT NULL,
    quantity integer NOT NULL,
    reference character varying(255) NOT NULL,
    room_id character varying(255) NOT NULL,
    room_name character varying(255) NOT NULL,
    status character varying(255) NOT NULL,
    total_amount bigint NOT NULL,
    decline_reason character varying(500),
    discount_amount bigint,
    discount_name character varying(255),
    nightly_amount bigint
);

CREATE TABLE public.discount_package (
    id character varying(255) NOT NULL,
    audience character varying(255) NOT NULL,
    cancelled_at timestamp(6) with time zone,
    created_at timestamp(6) with time zone NOT NULL,
    description character varying(255),
    ends_on date,
    min_nights integer NOT NULL,
    name character varying(255) NOT NULL,
    percent_off integer NOT NULL,
    provider_id character varying(255) NOT NULL,
    starts_on date NOT NULL,
    CONSTRAINT discount_package_audience_check CHECK (((audience)::text = ANY ((ARRAY['EVERYONE'::character varying, 'PREMIUM'::character varying])::text[])))
);

CREATE TABLE public.outbox_event (
    id character varying(255) NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    message_key character varying(255) NOT NULL,
    payload text NOT NULL,
    sent_at timestamp(6) with time zone,
    topic character varying(255) NOT NULL
);

CREATE TABLE public.room_closure (
    id character varying(255) NOT NULL,
    from_date date NOT NULL,
    provider_id character varying(255) NOT NULL,
    reason character varying(255) NOT NULL,
    room_id character varying(255) NOT NULL,
    to_date date NOT NULL
);

CREATE TABLE public.sellable_room (
    room_id character varying(255) NOT NULL,
    base_quantity integer NOT NULL,
    closed boolean NOT NULL,
    currency character varying(255) NOT NULL,
    nightly_amount bigint NOT NULL,
    package_id character varying(255),
    provider_id character varying(255) NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    branch_id character varying(255),
    name character varying(255)
);

ALTER TABLE ONLY public.booking
    ADD CONSTRAINT booking_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.discount_package
    ADD CONSTRAINT discount_package_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.outbox_event
    ADD CONSTRAINT outbox_event_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.room_closure
    ADD CONSTRAINT room_closure_pkey PRIMARY KEY (id);

ALTER TABLE ONLY public.sellable_room
    ADD CONSTRAINT sellable_room_pkey PRIMARY KEY (room_id);

ALTER TABLE ONLY public.booking
    ADD CONSTRAINT uk6qyxfsr6xbajdkhybqh1wse8d UNIQUE (reference);

CREATE INDEX idxjmrxwai7vlmbwevoxg27pj7f3 ON public.booking USING btree (provider_id, status);

