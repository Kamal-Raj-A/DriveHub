ALTER TABLE notifications
    MODIFY booking_id BIGINT NULL,
    MODIFY booking_status VARCHAR(12) NULL,
    ADD event_key VARCHAR(100) UNIQUE,
    ADD message VARCHAR(255),
    ADD destination VARCHAR(150),
    ADD INDEX ix_notice_unread(recipient_user_id,read_at,id);
ALTER TABLE payment_cases ADD refund_confirmed BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE bookings ADD INDEX ix_activity(created_at,id), ADD INDEX ix_owner_activity(vendor_id,created_at,id);
ALTER TABLE reviews ADD INDEX ix_review_public(moderation_state,booking_id);
