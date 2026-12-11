ALTER TABLE bookings
    ADD COLUMN vehicle_label VARCHAR(161),
    ADD COLUMN pickup_label VARCHAR(322);

UPDATE bookings b JOIN cars c ON c.id = b.car_id
SET b.vehicle_label = CONCAT(c.make, ' ', c.model),
    b.pickup_label = CONCAT_WS(', ', c.pickup_location, c.city)
WHERE b.kind = 'RENTAL';
