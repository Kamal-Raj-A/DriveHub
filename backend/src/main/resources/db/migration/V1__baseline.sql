CREATE TABLE users (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    email_normalized VARCHAR(254) NOT NULL UNIQUE,
    display_name VARCHAR(120) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    status VARCHAR(12) NOT NULL CHECK (status IN ('ACTIVE','DISABLED')),
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL
);
CREATE TABLE user_roles (
    user_id BIGINT NOT NULL,
    role VARCHAR(12) NOT NULL CHECK (role IN ('CUSTOMER','VENDOR','ADMIN')),
    PRIMARY KEY (user_id, role),
    FOREIGN KEY (user_id) REFERENCES users(id)
);
CREATE TABLE vendors (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    owner_user_id BIGINT NOT NULL UNIQUE,
    business_name VARCHAR(160) NOT NULL,
    city VARCHAR(100) NOT NULL,
    approval_status VARCHAR(12) NOT NULL CHECK (approval_status IN ('PENDING','APPROVED','REJECTED')),
    decided_at DATETIME(6),
    decided_by BIGINT,
    decision_reason VARCHAR(500),
    FOREIGN KEY (owner_user_id) REFERENCES users(id),
    FOREIGN KEY (decided_by) REFERENCES users(id),
    INDEX ix_vendor_approval (approval_status, id)
);
CREATE TABLE cars (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    vendor_id BIGINT NOT NULL,
    registration_normalized VARCHAR(32) NOT NULL UNIQUE,
    make VARCHAR(80) NOT NULL,
    model VARCHAR(80) NOT NULL,
    city VARCHAR(100) NOT NULL,
    seats SMALLINT NOT NULL CHECK (seats > 0),
    transmission VARCHAR(12) NOT NULL CHECK (transmission IN ('MANUAL','AUTOMATIC')),
    daily_rate_minor BIGINT NOT NULL CHECK (daily_rate_minor >= 100),
    approval_status VARCHAR(12) NOT NULL CHECK (approval_status IN ('PENDING','APPROVED','REJECTED')),
    active BOOLEAN NOT NULL,
    UNIQUE (id, vendor_id),
    FOREIGN KEY (vendor_id) REFERENCES vendors(id),
    INDEX ix_car_vendor (vendor_id, id),
    INDEX ix_car_search (approval_status, active, city, daily_rate_minor, id)
);
CREATE TABLE service_slots (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    vendor_id BIGINT NOT NULL,
    label VARCHAR(150) NOT NULL,
    starts_at DATETIME(6) NOT NULL,
    ends_at DATETIME(6) NOT NULL,
    price_minor BIGINT NOT NULL CHECK (price_minor >= 100),
    offered BOOLEAN NOT NULL,
    CHECK (ends_at > starts_at),
    UNIQUE (id, vendor_id),
    FOREIGN KEY (vendor_id) REFERENCES vendors(id),
    INDEX ix_slot_calendar (vendor_id, offered, starts_at, id)
);
CREATE TABLE bookings (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    customer_id BIGINT NOT NULL,
    vendor_id BIGINT NOT NULL,
    kind VARCHAR(12) NOT NULL,
    car_id BIGINT,
    slot_id BIGINT,
    start_date DATE,
    end_date DATE,
    starts_at DATETIME(6) NOT NULL,
    ends_at DATETIME(6) NOT NULL,
    status VARCHAR(12) NOT NULL CHECK (status IN ('PENDING','CONFIRMED','CANCELLED','EXPIRED','COMPLETED')),
    created_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    unit_price_minor BIGINT NOT NULL CHECK (unit_price_minor >= 100),
    quantity SMALLINT NOT NULL,
    total_minor BIGINT NOT NULL,
    currency CHAR(3) CHARACTER SET ascii COLLATE ascii_bin NOT NULL CHECK (currency = 'INR'),
    request_key VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    request_hash BINARY(32) NOT NULL,
    CONSTRAINT chk_booking_kind CHECK (
        (kind = 'RENTAL' AND car_id IS NOT NULL AND slot_id IS NULL
            AND start_date IS NOT NULL AND end_date IS NOT NULL
            AND DATEDIFF(end_date, start_date) BETWEEN 1 AND 30
            AND quantity = DATEDIFF(end_date, start_date))
        OR
        (kind = 'SERVICE' AND slot_id IS NOT NULL AND car_id IS NULL
            AND start_date IS NULL AND end_date IS NULL AND quantity = 1)
    ),
    CHECK (ends_at > starts_at),
    CHECK (expires_at = TIMESTAMPADD(MINUTE, 15, created_at)),
    CHECK (total_minor = unit_price_minor * quantity),
    FOREIGN KEY (customer_id) REFERENCES users(id),
    FOREIGN KEY (vendor_id) REFERENCES vendors(id),
    FOREIGN KEY (car_id, vendor_id) REFERENCES cars(id, vendor_id),
    FOREIGN KEY (slot_id, vendor_id) REFERENCES service_slots(id, vendor_id),
    UNIQUE (customer_id, request_key),
    UNIQUE (id, car_id),
    UNIQUE (id, slot_id),
    INDEX ix_booking_customer (customer_id, created_at, id),
    INDEX ix_booking_vendor (vendor_id, status, ends_at, id),
    INDEX ix_booking_expiry (status, expires_at, id),
    INDEX ix_booking_end (status, ends_at, id)
);
CREATE TABLE car_days (
    car_id BIGINT NOT NULL,
    rental_date DATE NOT NULL,
    booking_id BIGINT,
    block_reason VARCHAR(500),
    PRIMARY KEY (car_id, rental_date),
    CHECK ((booking_id IS NOT NULL AND block_reason IS NULL)
        OR (booking_id IS NULL AND block_reason IS NOT NULL AND CHAR_LENGTH(TRIM(block_reason)) > 0)),
    FOREIGN KEY (car_id) REFERENCES cars(id),
    FOREIGN KEY (booking_id, car_id) REFERENCES bookings(id, car_id),
    INDEX ix_car_day_booking (booking_id, car_id)
);
CREATE TABLE slot_claims (
    slot_id BIGINT PRIMARY KEY,
    booking_id BIGINT NOT NULL UNIQUE,
    FOREIGN KEY (slot_id) REFERENCES service_slots(id),
    FOREIGN KEY (booking_id, slot_id) REFERENCES bookings(id, slot_id)
);
CREATE TABLE payment_orders (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    booking_id BIGINT NOT NULL UNIQUE,
    receipt VARCHAR(40) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    provider_order_id VARCHAR(80) CHARACTER SET ascii COLLATE ascii_bin UNIQUE,
    expected_amount_minor BIGINT NOT NULL CHECK (expected_amount_minor >= 100),
    currency CHAR(3) CHARACTER SET ascii COLLATE ascii_bin NOT NULL CHECK (currency = 'INR'),
    state VARCHAR(12) NOT NULL CHECK (state IN ('CREATING','READY','RECONCILE')),
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CHECK (state <> 'READY' OR provider_order_id IS NOT NULL),
    FOREIGN KEY (booking_id) REFERENCES bookings(id),
    INDEX ix_order_recovery (state, updated_at)
);
CREATE TABLE payments (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_id BIGINT NOT NULL,
    provider_payment_id VARCHAR(80) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    observed_amount_minor BIGINT NOT NULL,
    observed_currency CHAR(3) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    provider_status VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    captured BOOLEAN NOT NULL,
    observed_at DATETIME(6) NOT NULL,
    applied_order_id BIGINT UNIQUE,
    CHECK (applied_order_id IS NULL OR
        (applied_order_id = order_id AND provider_status = 'captured' AND captured = TRUE)),
    FOREIGN KEY (order_id) REFERENCES payment_orders(id)
);
CREATE TABLE webhook_inbox (
    event_id VARCHAR(120) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    body_digest BINARY(32) NOT NULL,
    event_type VARCHAR(80) NOT NULL,
    received_at DATETIME(6) NOT NULL,
    provider_order_id VARCHAR(80) CHARACTER SET ascii COLLATE ascii_bin,
    provider_payment_id VARCHAR(80) CHARACTER SET ascii COLLATE ascii_bin,
    observed_amount_minor BIGINT,
    observed_currency CHAR(3) CHARACTER SET ascii COLLATE ascii_bin,
    provider_status VARCHAR(32),
    captured BOOLEAN,
    state VARCHAR(12) NOT NULL CHECK (state IN ('NEW','DEFERRED','PROCESSED','IGNORED','REVIEW')),
    retry_count INT NOT NULL DEFAULT 0 CHECK (retry_count >= 0),
    next_attempt_at DATETIME(6),
    INDEX ix_webhook_replay (state, next_attempt_at, event_id)
);
CREATE TABLE payment_cases (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    case_key VARCHAR(150) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    reason VARCHAR(100) NOT NULL,
    event_id VARCHAR(120) CHARACTER SET ascii COLLATE ascii_bin,
    order_id BIGINT,
    payment_id BIGINT,
    state VARCHAR(12) NOT NULL CHECK (state IN ('OPEN','RESOLVED')),
    created_at DATETIME(6) NOT NULL,
    resolved_at DATETIME(6),
    resolved_by BIGINT,
    resolution VARCHAR(500),
    provider_reference VARCHAR(120),
    FOREIGN KEY (event_id) REFERENCES webhook_inbox(event_id),
    FOREIGN KEY (order_id) REFERENCES payment_orders(id),
    FOREIGN KEY (payment_id) REFERENCES payments(id),
    FOREIGN KEY (resolved_by) REFERENCES users(id),
    INDEX ix_case_queue (state, created_at, id)
);
CREATE TABLE reviews (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    booking_id BIGINT NOT NULL UNIQUE,
    rating TINYINT NOT NULL CHECK (rating BETWEEN 1 AND 5),
    review_text VARCHAR(2000) NOT NULL,
    moderation_state VARCHAR(12) NOT NULL CHECK (moderation_state IN ('PENDING','PUBLISHED','HIDDEN')),
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    decided_by BIGINT,
    FOREIGN KEY (booking_id) REFERENCES bookings(id),
    FOREIGN KEY (decided_by) REFERENCES users(id),
    INDEX ix_review_queue (moderation_state, id)
);
CREATE TABLE notifications (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    recipient_user_id BIGINT NOT NULL,
    booking_id BIGINT NOT NULL,
    booking_status VARCHAR(12) NOT NULL CHECK (booking_status IN ('PENDING','CONFIRMED','CANCELLED','EXPIRED','COMPLETED')),
    created_at DATETIME(6) NOT NULL,
    read_at DATETIME(6),
    UNIQUE (booking_id, booking_status),
    FOREIGN KEY (recipient_user_id) REFERENCES users(id),
    FOREIGN KEY (booking_id) REFERENCES bookings(id),
    INDEX ix_notice_recipient (recipient_user_id, created_at, id)
);
CREATE TABLE audit_log (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    actor_user_id BIGINT NOT NULL,
    action VARCHAR(80) NOT NULL,
    target_type VARCHAR(40) NOT NULL,
    target_id BIGINT NOT NULL,
    occurred_at DATETIME(6) NOT NULL,
    reason VARCHAR(500),
    correlation_id VARCHAR(100) NOT NULL,
    FOREIGN KEY (actor_user_id) REFERENCES users(id)
);
