ALTER TABLE cars
    ADD COLUMN model_year SMALLINT,
    ADD COLUMN vehicle_type VARCHAR(24),
    ADD COLUMN fuel VARCHAR(24),
    ADD COLUMN pickup_location VARCHAR(220),
    ADD COLUMN description VARCHAR(2000),
    ADD COLUMN image_urls JSON,
    ADD COLUMN created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    ADD COLUMN decided_at DATETIME(6),
    ADD COLUMN decided_by BIGINT,
    ADD COLUMN decision_reason VARCHAR(500),
    ADD CONSTRAINT fk_car_decider FOREIGN KEY (decided_by) REFERENCES users(id),
    ADD INDEX ix_car_recent (approval_status, active, created_at, id);
