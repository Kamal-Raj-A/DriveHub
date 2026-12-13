CREATE TABLE maintenance_services (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    vendor_id BIGINT NOT NULL,
    name VARCHAR(150) NOT NULL,
    category VARCHAR(40) NOT NULL,
    description VARCHAR(1500) NOT NULL,
    location VARCHAR(200) NOT NULL,
    duration_minutes INT NOT NULL CHECK (duration_minutes BETWEEN 5 AND 480),
    price_minor BIGINT NOT NULL CHECK (price_minor BETWEEN 100 AND 100000000),
    active BOOLEAN NOT NULL,
    UNIQUE (id,vendor_id),
    FOREIGN KEY (vendor_id) REFERENCES vendors(id),
    INDEX ix_service_owner (vendor_id,id),
    INDEX ix_service_catalog (active,category,id)
);
ALTER TABLE service_slots
    ADD COLUMN service_id BIGINT,
    ADD COLUMN location VARCHAR(200),
    ADD FOREIGN KEY (service_id,vendor_id) REFERENCES maintenance_services(id,vendor_id),
    ADD INDEX ix_service_times (service_id,offered,starts_at);
ALTER TABLE bookings ADD COLUMN service_label VARCHAR(150);
