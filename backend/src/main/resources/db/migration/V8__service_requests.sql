CREATE TABLE service_requests (
 ref CHAR(36) PRIMARY KEY,
 customer_id BIGINT NOT NULL,
 vendor_id BIGINT NOT NULL,
 vehicle VARCHAR(140) NOT NULL, preferred DATE NOT NULL, description VARCHAR(1500) NOT NULL,
 state VARCHAR(16) NOT NULL DEFAULT 'REQUESTED', revision INT NOT NULL DEFAULT 1,
 service VARCHAR(150), minutes INT, labour BIGINT, parts BIGINT, expires DATETIME(6),
 booking_id BIGINT UNIQUE, reason VARCHAR(500), created DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 FOREIGN KEY(customer_id) REFERENCES users(id), FOREIGN KEY(vendor_id) REFERENCES vendors(id),
 FOREIGN KEY(booking_id) REFERENCES bookings(id),
 INDEX ix_request_customer(customer_id,created), INDEX ix_request_vendor(vendor_id,created),
 INDEX ix_request_state(state,expires), INDEX ix_request_recent(created)
);
CREATE TABLE quote_options (
 ref CHAR(36) NOT NULL, revision INT NOT NULL, slot_id BIGINT NOT NULL,
 PRIMARY KEY(ref,revision,slot_id),
 FOREIGN KEY(ref) REFERENCES service_requests(ref), FOREIGN KEY(slot_id) REFERENCES service_slots(id)
);
CREATE TABLE request_events (
 id BIGINT AUTO_INCREMENT PRIMARY KEY, ref CHAR(36) NOT NULL, actor BIGINT NOT NULL,
 state VARCHAR(16) NOT NULL, revision INT NOT NULL, details VARCHAR(1000) NOT NULL,
 created DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 FOREIGN KEY(ref) REFERENCES service_requests(ref), FOREIGN KEY(actor) REFERENCES users(id),
 INDEX ix_request_history(ref,id)
);
