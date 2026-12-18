ALTER TABLE payment_cases
 ADD customer_reason VARCHAR(500),
 ADD refund_step VARCHAR(16),
 ADD INDEX ix_refund_queue(reason,state,id);
CREATE TABLE refund_events(
 id BIGINT AUTO_INCREMENT PRIMARY KEY, case_id BIGINT NOT NULL,
 actor BIGINT NOT NULL, stage VARCHAR(16) NOT NULL, note VARCHAR(500) NOT NULL,
 created DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 UNIQUE(case_id,stage), FOREIGN KEY(case_id) REFERENCES payment_cases(id),
 FOREIGN KEY(actor) REFERENCES users(id)
);
