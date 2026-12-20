SET @now = UTC_TIMESTAMP();
INSERT INTO users (id,email_normalized,display_name,password_hash,status,created_at,updated_at,verification,verified_at)
SELECT id, CONCAT(alias_name,'@example.invalid'), label,@hash,'ACTIVE',@now,@now,'VERIFIED',@now
FROM (SELECT 1 id,'customer' alias_name,'Mira Demo' label UNION ALL SELECT 2,'vendor','Arun Demo'
      UNION ALL SELECT 3,'admin','Platform Demo' UNION ALL SELECT 4,'applicant','Workshop Demo'
      UNION ALL SELECT 5,'traveller','Dev Demo') accounts;
INSERT INTO user_roles VALUES (1,'CUSTOMER'),(2,'CUSTOMER'),(2,'VENDOR'),(3,'ADMIN'),(4,'CUSTOMER'),(5,'CUSTOMER');
INSERT INTO vendors (id,owner_user_id,business_name,city,approval_status,decided_at,decided_by)
VALUES (1,2,'Marina Mobility','Chennai','APPROVED',@now,3),(2,4,'Garden City Garage','Bengaluru','PENDING',NULL,NULL);
INSERT INTO cars (id,vendor_id,registration_normalized,make,model,city,seats,transmission,daily_rate_minor,approval_status,active,model_year,vehicle_type,fuel,pickup_location,description,image_urls)
SELECT id,1,CONCAT('TN01DH100',id),make,model,'Chennai',seats,gear,price,IF(id=6,'PENDING','APPROVED'),TRUE,2024,kind,fuel,'Central station',CONCAT(make,' ',model,' with air conditioning and roadside assistance.'),JSON_ARRAY()
FROM (SELECT 1 id,'Tata' make,'Nexon' model,5 seats,'MANUAL' gear,240000 price,'SUV' kind,'PETROL' fuel
 UNION ALL SELECT 2,'Maruti Suzuki','Swift',5,'MANUAL',155000,'HATCHBACK','PETROL'
 UNION ALL SELECT 3,'Honda','City',5,'AUTOMATIC',275000,'SEDAN','HYBRID'
 UNION ALL SELECT 4,'Toyota','Innova',7,'MANUAL',360000,'MUV','DIESEL'
 UNION ALL SELECT 5,'Tata','Tiago EV',5,'AUTOMATIC',210000,'HATCHBACK','ELECTRIC'
 UNION ALL SELECT 6,'Hyundai','Creta',5,'AUTOMATIC',290000,'SUV','DIESEL') fleet;
INSERT INTO maintenance_services VALUES
(1,1,'Oil and filter change','OIL_CHANGE','Oil, filter and fluid inspection','Anna Nagar',60,180000,TRUE),
(2,1,'Wheel alignment','TYRES','Alignment and tyre inspection','Anna Nagar',60,95000,TRUE),
(3,1,'Safety inspection','INSPECTION','Brake, battery and light check','Anna Nagar',60,125000,TRUE);
INSERT INTO service_slots (vendor_id,label,starts_at,ends_at,price_minor,offered,service_id,location)
WITH RECURSIVE dates(d) AS (SELECT DATE(@now + INTERVAL 330 MINUTE) + INTERVAL 1 DAY
 UNION ALL SELECT d + INTERVAL 1 DAY FROM dates WHERE d < DATE(@now + INTERVAL 330 MINUTE) + INTERVAL 30 DAY)
SELECT vendor_id,name,TIMESTAMPADD(HOUR,3+id,d),TIMESTAMPADD(HOUR,4+id,d),price_minor,TRUE,id,location
FROM maintenance_services CROSS JOIN dates;
INSERT INTO bookings (id,customer_id,vendor_id,kind,car_id,start_date,end_date,starts_at,ends_at,status,created_at,expires_at,updated_at,unit_price_minor,quantity,total_minor,currency,request_key,request_hash,vehicle_label,pickup_label)
SELECT id,IF(id=2,5,1),1,'RENTAL',id,DATE(@now)-INTERVAL 4 DAY,DATE(@now)-INTERVAL 2 DAY,
 DATE(@now)-INTERVAL 4 DAY-INTERVAL 330 MINUTE,DATE(@now)-INTERVAL 2 DAY-INTERVAL 330 MINUTE,
 IF(id=3,'CANCELLED','COMPLETED'),@now-INTERVAL 6 DAY,@now-INTERVAL 6 DAY+INTERVAL 15 MINUTE,@now-INTERVAL 1 DAY,
 daily_rate_minor,2,daily_rate_minor*2,'INR',CONCAT('demo-',id),UNHEX(SHA2(CONCAT('demo-',id),256)),CONCAT(make,' ',model),pickup_location
FROM cars WHERE id<=3;
INSERT INTO reviews (booking_id,rating,review_text,moderation_state,created_at,updated_at,decided_by)
VALUES (2,5,'Clean car and quick pickup at the station.','PUBLISHED',@now,@now,3);
INSERT INTO notifications (recipient_user_id,booking_id,booking_status,created_at)
SELECT customer_id,id,status,@now FROM bookings;
