-- ============================================================
-- RestaurantMS — optional demo data
-- Run AFTER schema.sql on a fresh database (phpMyAdmin → Import,
-- or: mysql -u root -p < demo_data.sql).
--
-- Creates the demo restaurant "Friends Kitchen" with two branches,
-- one login per role, a menu, tables, customers, today's bookings,
-- orders in the kitchen, food ready to serve, a bill waiting for the
-- cashier and a week of payments for the manager's overview. Times
-- are relative to NOW(), so the demo always looks current on the day
-- you import it.
--
-- Demo logins (Downtown branch; the manager sees every branch):
--   demo.manager       Manager#2026
--   demo.receptionist  Receptionist#2026
--   demo.waiter        Waiter#2026
--   demo.chef          Chef#2026
--   demo.cashier       Cashier#2026
-- A registration waiting for approval: sevara.i / Sevara#2026
-- Passwords below are salted PBKDF2 hashes (see PasswordHasher.java).
--
-- Generated from one dataset together with docs/assets/demo-data.js
-- (the web demo), so both show the same restaurant.
-- ============================================================

USE restaurant_ms;

-- Next quarter hour — bookings "later today" start from here
SET @quarter = FROM_UNIXTIME(CEIL(UNIX_TIMESTAMP(NOW()) / 900) * 900);

-- ── Restaurant & branches ────────────────────────────────────
INSERT IGNORE INTO restaurant (restaurant_id, name) VALUES (1, 'Friends Kitchen');
UPDATE restaurant SET name = 'Friends Kitchen' WHERE restaurant_id = 1;

INSERT INTO branch (restaurant_id, name, street_address, city, country) VALUES (1, 'Downtown', 'Central Square 1, Tashkent', 'Tashkent', 'Uzbekistan');
SET @b1 = LAST_INSERT_ID();
INSERT INTO branch (restaurant_id, name, street_address, city, country) VALUES (1, 'Airport', 'Terminal 2, Tashkent Airport', 'Tashkent', 'Uzbekistan');
SET @b2 = LAST_INSERT_ID();

-- ── Staff (one per role) + one pending registration ─────────
INSERT INTO users (username, password, full_name, email, role, branch_id, is_active) VALUES
  ('demo.manager', 'pbkdf2_sha256$600000$WxeK/KWM8HZhjo+ZGEoj6Q==$oZDEVi7d5ot9nQ46C3aMVVwdUeP8/X/Ihtlb1RNfwNo=', 'Malika Yusupova', 'manager@friends-kitchen.example', 'MANAGER', NULL, TRUE),
  ('demo.receptionist', 'pbkdf2_sha256$600000$NawIrNg72nVv9RKakEzVFQ==$9fhxvKtTsxot4S9vnXDPkBrZKlt809yYarcre2rnfcM=', 'Jasur Aliyev', 'reception@friends-kitchen.example', 'RECEPTIONIST', @b1, TRUE),
  ('demo.waiter', 'pbkdf2_sha256$600000$/pPfFGSrz7jhK+RWU7Y//A==$UONbasjd9JhAgYtKpdiZ7aRixRDeOm8VcyIiNMjXpUo=', 'Bekzod Toshmatov', 'waiter@friends-kitchen.example', 'WAITER', @b1, TRUE),
  ('demo.chef', 'pbkdf2_sha256$600000$LbHYCVQeqP6au2KqIFqETA==$Nts3APY18/ejZL8hlCH+dTz//AC8Sn1UH855BecJa6Q=', 'Rustam Nazarov', 'chef@friends-kitchen.example', 'CHEF', @b1, TRUE),
  ('demo.cashier', 'pbkdf2_sha256$600000$cmSZhaRVpEKcr9//+pF1NQ==$uz2ZRDZ4fpwgdE668gOj933SRbAgs/GIAypdx36gWG4=', 'Nilufar Saidova', 'cashier@friends-kitchen.example', 'CASHIER', @b1, TRUE),
  ('sevara.i', 'pbkdf2_sha256$600000$ZM1WqrDjLnSe6zpXk6KY4Q==$932DIPSVdrpLcZlBIXsHeVTu/iCj5WNpBUp6pNY5d/k=', 'Sevara Ismoilova', 'sevara@friends-kitchen.example', 'WAITER', @b1, FALSE);
SET @waiter       = (SELECT user_id FROM users WHERE username = 'demo.waiter');
SET @receptionist = (SELECT user_id FROM users WHERE username = 'demo.receptionist');

-- ── Menus ───────────────────────────────────────────────────
INSERT INTO menu (branch_id, title, description) VALUES (@b1, 'Downtown Menu', 'Uzbek classics, grill and tea');
SET @menu_b1 = LAST_INSERT_ID();
INSERT INTO menu_section (menu_id, title, description) VALUES (@menu_b1, 'Starters', 'Salads, soups and pastries');
SET @sec = LAST_INSERT_ID();
INSERT INTO menu_item (section_id, title, description, price) VALUES
  (@sec, 'Achichuk Salad', 'Tomato, cucumber and sweet onion', 4.50),
  (@sec, 'Beef Samsa', 'Tandoor-baked pastry with spiced beef', 3.20),
  (@sec, 'Lentil Soup', 'Red lentils, cumin and lemon', 5.00);
INSERT INTO menu_section (menu_id, title, description) VALUES (@menu_b1, 'Mains', 'From the kazan and the grill');
SET @sec = LAST_INSERT_ID();
INSERT INTO menu_item (section_id, title, description, price) VALUES
  (@sec, 'Tashkent Plov', 'Rice with lamb, carrots, chickpeas and quail egg', 11.50),
  (@sec, 'Lamb Shashlik', 'Two charcoal skewers with onions and naan', 13.90),
  (@sec, 'Lagman', 'Hand-pulled noodles with beef and vegetables', 9.80),
  (@sec, 'Manti', 'Five steamed dumplings with lamb and pumpkin', 10.40),
  (@sec, 'Grilled Chicken', 'Half chicken, herb marinade and fries', 12.20);
INSERT INTO menu_section (menu_id, title, description) VALUES (@menu_b1, 'Desserts', 'Sweet things');
SET @sec = LAST_INSERT_ID();
INSERT INTO menu_item (section_id, title, description, price) VALUES
  (@sec, 'Napoleon Cake', 'Layered puff pastry with vanilla cream', 5.60),
  (@sec, 'Chak-chak', 'Fried dough with honey and walnuts', 4.20);
INSERT INTO menu_section (menu_id, title, description) VALUES (@menu_b1, 'Drinks', 'Hot and cold');
SET @sec = LAST_INSERT_ID();
INSERT INTO menu_item (section_id, title, description, price) VALUES
  (@sec, 'Green Tea Pot', 'Loose-leaf green tea for the table', 2.80),
  (@sec, 'Ayran', 'Chilled salted yoghurt drink', 2.50),
  (@sec, 'Fresh Lemonade', 'Lemon, mint and soda', 3.40),
  (@sec, 'Espresso', 'Double shot', 2.60);
INSERT INTO menu (branch_id, title, description) VALUES (@b2, 'Airport Menu', 'Quick bites for travellers');
SET @menu_b2 = LAST_INSERT_ID();
INSERT INTO menu_section (menu_id, title, description) VALUES (@menu_b2, 'Mains', 'Ready in ten minutes');
SET @sec = LAST_INSERT_ID();
INSERT INTO menu_item (section_id, title, description, price) VALUES
  (@sec, 'Tashkent Plov', 'Rice with lamb, carrots and chickpeas', 12.50),
  (@sec, 'Chicken Wrap', 'Grilled chicken, salad and garlic sauce', 8.90),
  (@sec, 'Beef Samsa', 'Tandoor-baked pastry with spiced beef', 3.60);
INSERT INTO menu_section (menu_id, title, description) VALUES (@menu_b2, 'Drinks', 'Hot and cold');
SET @sec = LAST_INSERT_ID();
INSERT INTO menu_item (section_id, title, description, price) VALUES
  (@sec, 'Green Tea Pot', 'Loose-leaf green tea', 3.20),
  (@sec, 'Espresso', 'Double shot', 3.00);

-- Downtown dishes used by the demo orders
SET @dish_achichuk_salad = (SELECT mi.item_id FROM menu_item mi JOIN menu_section ms ON mi.section_id = ms.section_id WHERE ms.menu_id = @menu_b1 AND mi.title = 'Achichuk Salad');
SET @dish_beef_samsa = (SELECT mi.item_id FROM menu_item mi JOIN menu_section ms ON mi.section_id = ms.section_id WHERE ms.menu_id = @menu_b1 AND mi.title = 'Beef Samsa');
SET @dish_lentil_soup = (SELECT mi.item_id FROM menu_item mi JOIN menu_section ms ON mi.section_id = ms.section_id WHERE ms.menu_id = @menu_b1 AND mi.title = 'Lentil Soup');
SET @dish_tashkent_plov = (SELECT mi.item_id FROM menu_item mi JOIN menu_section ms ON mi.section_id = ms.section_id WHERE ms.menu_id = @menu_b1 AND mi.title = 'Tashkent Plov');
SET @dish_lamb_shashlik = (SELECT mi.item_id FROM menu_item mi JOIN menu_section ms ON mi.section_id = ms.section_id WHERE ms.menu_id = @menu_b1 AND mi.title = 'Lamb Shashlik');
SET @dish_lagman = (SELECT mi.item_id FROM menu_item mi JOIN menu_section ms ON mi.section_id = ms.section_id WHERE ms.menu_id = @menu_b1 AND mi.title = 'Lagman');
SET @dish_manti = (SELECT mi.item_id FROM menu_item mi JOIN menu_section ms ON mi.section_id = ms.section_id WHERE ms.menu_id = @menu_b1 AND mi.title = 'Manti');
SET @dish_grilled_chicken = (SELECT mi.item_id FROM menu_item mi JOIN menu_section ms ON mi.section_id = ms.section_id WHERE ms.menu_id = @menu_b1 AND mi.title = 'Grilled Chicken');
SET @dish_napoleon_cake = (SELECT mi.item_id FROM menu_item mi JOIN menu_section ms ON mi.section_id = ms.section_id WHERE ms.menu_id = @menu_b1 AND mi.title = 'Napoleon Cake');
SET @dish_chak_chak = (SELECT mi.item_id FROM menu_item mi JOIN menu_section ms ON mi.section_id = ms.section_id WHERE ms.menu_id = @menu_b1 AND mi.title = 'Chak-chak');
SET @dish_green_tea_pot = (SELECT mi.item_id FROM menu_item mi JOIN menu_section ms ON mi.section_id = ms.section_id WHERE ms.menu_id = @menu_b1 AND mi.title = 'Green Tea Pot');
SET @dish_ayran = (SELECT mi.item_id FROM menu_item mi JOIN menu_section ms ON mi.section_id = ms.section_id WHERE ms.menu_id = @menu_b1 AND mi.title = 'Ayran');
SET @dish_fresh_lemonade = (SELECT mi.item_id FROM menu_item mi JOIN menu_section ms ON mi.section_id = ms.section_id WHERE ms.menu_id = @menu_b1 AND mi.title = 'Fresh Lemonade');
SET @dish_espresso = (SELECT mi.item_id FROM menu_item mi JOIN menu_section ms ON mi.section_id = ms.section_id WHERE ms.menu_id = @menu_b1 AND mi.title = 'Espresso');

-- ── Tables (seats are generated below) ──────────────────────
INSERT INTO restaurant_table (branch_id, table_number, max_capacity, location_identifier, status) VALUES
  (@b1, 'T-01', 2, 'Window', 'OCCUPIED'),
  (@b1, 'T-02', 2, 'Window', 'FREE'),
  (@b1, 'T-03', 4, 'Main hall', 'OCCUPIED'),
  (@b1, 'T-04', 4, 'Main hall', 'OCCUPIED'),
  (@b1, 'T-05', 6, 'Main hall', 'FREE'),
  (@b1, 'T-06', 4, 'Terrace', 'RESERVED'),
  (@b1, 'T-07', 8, 'Private room', 'FREE'),
  (@b1, 'T-08', 2, 'Bar', 'OCCUPIED');
INSERT INTO restaurant_table (branch_id, table_number, max_capacity, location_identifier, status) VALUES
  (@b2, 'A-01', 2, 'Gate side', 'FREE'),
  (@b2, 'A-02', 4, 'Lounge', 'FREE'),
  (@b2, 'A-03', 4, 'Lounge', 'FREE');
INSERT INTO table_seat (table_id, seat_number, seat_type)
SELECT t.table_id, n.n, 'REGULAR'
FROM restaurant_table t
JOIN (SELECT 1 AS n UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4
      UNION ALL SELECT 5 UNION ALL SELECT 6 UNION ALL SELECT 7 UNION ALL SELECT 8) n
  ON n.n <= t.max_capacity
WHERE t.branch_id IN (@b1, @b2);
SET @table_t_01 = (SELECT table_id FROM restaurant_table WHERE branch_id = @b1 AND table_number = 'T-01');
SET @table_t_02 = (SELECT table_id FROM restaurant_table WHERE branch_id = @b1 AND table_number = 'T-02');
SET @table_t_03 = (SELECT table_id FROM restaurant_table WHERE branch_id = @b1 AND table_number = 'T-03');
SET @table_t_04 = (SELECT table_id FROM restaurant_table WHERE branch_id = @b1 AND table_number = 'T-04');
SET @table_t_05 = (SELECT table_id FROM restaurant_table WHERE branch_id = @b1 AND table_number = 'T-05');
SET @table_t_06 = (SELECT table_id FROM restaurant_table WHERE branch_id = @b1 AND table_number = 'T-06');
SET @table_t_07 = (SELECT table_id FROM restaurant_table WHERE branch_id = @b1 AND table_number = 'T-07');
SET @table_t_08 = (SELECT table_id FROM restaurant_table WHERE branch_id = @b1 AND table_number = 'T-08');

-- ── Customers ───────────────────────────────────────────────
INSERT INTO customer (full_name, email, phone, last_visited) VALUES ('Laylo Hasanova', 'laylo.h@example.com', '+998 90 000 11 01', NULL);
SET @customer0 = LAST_INSERT_ID();
INSERT INTO customer (full_name, email, phone, last_visited) VALUES ('Timur Ergashev', 'timur.e@example.com', '+998 90 000 11 02', NULL);
SET @customer1 = LAST_INSERT_ID();
INSERT INTO customer (full_name, email, phone, last_visited) VALUES ('Dilnoza Rashidova', 'dilnoza.r@example.com', '+998 90 000 11 03', NULL);
SET @customer2 = LAST_INSERT_ID();
INSERT INTO customer (full_name, email, phone, last_visited) VALUES ('Anvar Sobirov', NULL, '+998 90 000 11 04', NULL);
SET @customer3 = LAST_INSERT_ID();
INSERT INTO customer (full_name, email, phone, last_visited) VALUES ('Kamola Yuldasheva', 'kamola.y@example.com', '+998 90 000 11 05', CURDATE() - INTERVAL 1 DAY);
SET @customer4 = LAST_INSERT_ID();
INSERT INTO customer (full_name, email, phone, last_visited) VALUES ('Oybek Mirzaev', 'oybek.m@example.com', '+998 90 000 11 06', NULL);
SET @customer5 = LAST_INSERT_ID();

-- ── Reservations ────────────────────────────────────────────
INSERT INTO reservation (table_id, customer_id, reserved_by_user_id, time_of_reservation, people_count, status, notes, checkin_time) VALUES (@table_t_06, @customer0, @receptionist, (@quarter + INTERVAL 30 MINUTE), 4, 'CONFIRMED', 'Terrace please — one high chair', NULL);
INSERT INTO reservation (table_id, customer_id, reserved_by_user_id, time_of_reservation, people_count, status, notes, checkin_time) VALUES (@table_t_05, @customer1, @receptionist, (@quarter + INTERVAL 180 MINUTE), 6, 'CONFIRMED', 'Business dinner', NULL);
INSERT INTO reservation (table_id, customer_id, reserved_by_user_id, time_of_reservation, people_count, status, notes, checkin_time) VALUES (@table_t_07, @customer2, @receptionist, (TIMESTAMP(CURDATE() + INTERVAL 1 DAY, '19:00:00')), 8, 'CONFIRMED', 'Birthday — cake at 20:30', NULL);
INSERT INTO reservation (table_id, customer_id, reserved_by_user_id, time_of_reservation, people_count, status, notes, checkin_time) VALUES (@table_t_03, @customer3, @receptionist, (TIMESTAMP(CURDATE() + INTERVAL 1 DAY, '13:00:00')), 2, 'CONFIRMED', NULL, NULL);
INSERT INTO reservation (table_id, customer_id, reserved_by_user_id, time_of_reservation, people_count, status, notes, checkin_time) VALUES (@table_t_04, @customer4, @receptionist, (TIMESTAMP(CURDATE() + INTERVAL -1 DAY, '19:30:00')), 4, 'CHECKED_IN', NULL, (TIMESTAMP(CURDATE() + INTERVAL -1 DAY, '19:30:00') + INTERVAL 5 MINUTE));

-- ── Orders → meals → meal items → bills → payments ──────────

-- Order 1: table T-03, PREPARING
INSERT INTO `order` (table_id, waiter_id, status, created_at) VALUES (@table_t_03, @waiter, 'PREPARING', (NOW() - INTERVAL 25 MINUTE));
SET @o = LAST_INSERT_ID();
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_03 AND seat_number = 1));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_tashkent_plov, 1, 11.50), (@meal, @dish_green_tea_pot, 1, 2.80);
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_03 AND seat_number = 2));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_lamb_shashlik, 1, 13.90), (@meal, @dish_ayran, 1, 2.50);
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_03 AND seat_number = 3));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_lagman, 1, 9.80);

-- Order 2: table T-01, RECEIVED
INSERT INTO `order` (table_id, waiter_id, status, created_at) VALUES (@table_t_01, @waiter, 'RECEIVED', (NOW() - INTERVAL 4 MINUTE));
SET @o = LAST_INSERT_ID();
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_01 AND seat_number = 1));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_beef_samsa, 2, 3.20), (@meal, @dish_lentil_soup, 1, 5.00);
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_01 AND seat_number = 2));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_grilled_chicken, 1, 12.20), (@meal, @dish_fresh_lemonade, 1, 3.40);

-- Order 3: table T-04, COMPLETE, bill waiting for the cashier
INSERT INTO `order` (table_id, waiter_id, status, created_at) VALUES (@table_t_04, @waiter, 'COMPLETE', (NOW() - INTERVAL 55 MINUTE));
SET @o = LAST_INSERT_ID();
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_04 AND seat_number = 1));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_manti, 1, 10.40), (@meal, @dish_fresh_lemonade, 1, 3.40);
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_04 AND seat_number = 2));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_tashkent_plov, 1, 11.50), (@meal, @dish_napoleon_cake, 1, 5.60);
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_04 AND seat_number = 3));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_achichuk_salad, 1, 4.50), (@meal, @dish_green_tea_pot, 1, 2.80);
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_04 AND seat_number = 4));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_lamb_shashlik, 1, 13.90), (@meal, @dish_espresso, 1, 2.60);
INSERT INTO bill (order_id, amount, tax, tip, is_paid, created_at) VALUES (@o, 54.70, 5.47, 0.00, FALSE, (NOW() - INTERVAL 55 MINUTE + INTERVAL 50 MINUTE));

-- Order 4: table T-08, COMPLETE
INSERT INTO `order` (table_id, waiter_id, status, created_at) VALUES (@table_t_08, @waiter, 'COMPLETE', (NOW() - INTERVAL 14 MINUTE));
SET @o = LAST_INSERT_ID();
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_08 AND seat_number = 1));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_beef_samsa, 1, 3.20), (@meal, @dish_espresso, 1, 2.60);
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_08 AND seat_number = 2));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_lentil_soup, 1, 5.00), (@meal, @dish_green_tea_pot, 1, 2.80);

-- Order 5: table T-08, COMPLETE, bill paid
INSERT INTO `order` (table_id, waiter_id, status, created_at) VALUES (@table_t_08, @waiter, 'COMPLETE', (NOW() - INTERVAL 185 MINUTE));
SET @o = LAST_INSERT_ID();
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_08 AND seat_number = 1));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_lagman, 1, 9.80), (@meal, @dish_green_tea_pot, 1, 2.80);
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_08 AND seat_number = 2));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_manti, 1, 10.40), (@meal, @dish_chak_chak, 1, 4.20);
INSERT INTO bill (order_id, amount, tax, tip, is_paid, created_at) VALUES (@o, 27.20, 2.72, 0.00, TRUE, (NOW() - INTERVAL 185 MINUTE + INTERVAL 60 MINUTE));
INSERT INTO payment (bill_id, amount, payment_type, cash_tendered, created_at) VALUES (LAST_INSERT_ID(), 29.92, 'CASH', 40.00, (NOW() - INTERVAL 185 MINUTE + INTERVAL 65 MINUTE));

-- Order 6: table T-02, COMPLETE, bill paid
INSERT INTO `order` (table_id, waiter_id, status, created_at) VALUES (@table_t_02, @waiter, 'COMPLETE', (NOW() - INTERVAL 125 MINUTE));
SET @o = LAST_INSERT_ID();
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_02 AND seat_number = 1));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_lamb_shashlik, 1, 13.90), (@meal, @dish_fresh_lemonade, 1, 3.40);
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_02 AND seat_number = 2));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_tashkent_plov, 1, 11.50), (@meal, @dish_ayran, 1, 2.50);
INSERT INTO bill (order_id, amount, tax, tip, is_paid, created_at) VALUES (@o, 31.30, 3.13, 3.00, TRUE, (NOW() - INTERVAL 125 MINUTE + INTERVAL 55 MINUTE));
INSERT INTO payment (bill_id, amount, payment_type, name_on_card, card_last_four, created_at) VALUES (LAST_INSERT_ID(), 37.43, 'CREDIT_CARD', 'Oybek Mirzaev', '4821', (NOW() - INTERVAL 125 MINUTE + INTERVAL 60 MINUTE));

-- Order 7: table T-05, COMPLETE, bill paid
INSERT INTO `order` (table_id, waiter_id, status, created_at) VALUES (@table_t_05, @waiter, 'COMPLETE', (TIMESTAMP(CURDATE() + INTERVAL -1 DAY, '19:40:00')));
SET @o = LAST_INSERT_ID();
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_05 AND seat_number = 1));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_tashkent_plov, 1, 11.50), (@meal, @dish_green_tea_pot, 1, 2.80);
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_05 AND seat_number = 2));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_lamb_shashlik, 1, 13.90);
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_05 AND seat_number = 3));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_lamb_shashlik, 1, 13.90), (@meal, @dish_ayran, 1, 2.50);
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_05 AND seat_number = 4));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_manti, 1, 10.40);
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_05 AND seat_number = 5));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_grilled_chicken, 1, 12.20), (@meal, @dish_fresh_lemonade, 1, 3.40);
INSERT INTO bill (order_id, amount, tax, tip, is_paid, created_at) VALUES (@o, 70.60, 7.06, 6.00, TRUE, (TIMESTAMP(CURDATE() + INTERVAL -1 DAY, '19:40:00') + INTERVAL 70 MINUTE));
INSERT INTO payment (bill_id, amount, payment_type, name_on_card, card_last_four, created_at) VALUES (LAST_INSERT_ID(), 83.66, 'CREDIT_CARD', 'Kamola Yuldasheva', '1907', (TIMESTAMP(CURDATE() + INTERVAL -1 DAY, '19:40:00') + INTERVAL 75 MINUTE));

-- Order 8: table T-02, COMPLETE, bill paid
INSERT INTO `order` (table_id, waiter_id, status, created_at) VALUES (@table_t_02, @waiter, 'COMPLETE', (TIMESTAMP(CURDATE() + INTERVAL -1 DAY, '13:10:00')));
SET @o = LAST_INSERT_ID();
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_02 AND seat_number = 1));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_lagman, 1, 9.80), (@meal, @dish_espresso, 1, 2.60);
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_02 AND seat_number = 2));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_achichuk_salad, 1, 4.50), (@meal, @dish_lentil_soup, 1, 5.00);
INSERT INTO bill (order_id, amount, tax, tip, is_paid, created_at) VALUES (@o, 21.90, 2.19, 0.00, TRUE, (TIMESTAMP(CURDATE() + INTERVAL -1 DAY, '13:10:00') + INTERVAL 45 MINUTE));
INSERT INTO payment (bill_id, amount, payment_type, cash_tendered, created_at) VALUES (LAST_INSERT_ID(), 24.09, 'CASH', 30.00, (TIMESTAMP(CURDATE() + INTERVAL -1 DAY, '13:10:00') + INTERVAL 50 MINUTE));

-- Order 9: table T-07, COMPLETE, bill paid
INSERT INTO `order` (table_id, waiter_id, status, created_at) VALUES (@table_t_07, @waiter, 'COMPLETE', (TIMESTAMP(CURDATE() + INTERVAL -2 DAY, '20:00:00')));
SET @o = LAST_INSERT_ID();
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_07 AND seat_number = 1));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_tashkent_plov, 1, 11.50);
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_07 AND seat_number = 2));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_tashkent_plov, 1, 11.50);
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_07 AND seat_number = 3));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_lamb_shashlik, 1, 13.90);
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_07 AND seat_number = 4));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_lamb_shashlik, 1, 13.90);
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_07 AND seat_number = 5));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_manti, 1, 10.40), (@meal, @dish_napoleon_cake, 1, 5.60);
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_07 AND seat_number = 6));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_grilled_chicken, 1, 12.20), (@meal, @dish_napoleon_cake, 1, 5.60), (@meal, @dish_green_tea_pot, 2, 2.80);
INSERT INTO bill (order_id, amount, tax, tip, is_paid, created_at) VALUES (@o, 90.20, 9.02, 8.00, TRUE, (TIMESTAMP(CURDATE() + INTERVAL -2 DAY, '20:00:00') + INTERVAL 90 MINUTE));
INSERT INTO payment (bill_id, amount, payment_type, bank_name, check_number, created_at) VALUES (LAST_INSERT_ID(), 107.22, 'CHECK', 'Kapitalbank', '000731', (TIMESTAMP(CURDATE() + INTERVAL -2 DAY, '20:00:00') + INTERVAL 95 MINUTE));

-- Order 10: table T-03, COMPLETE, bill paid
INSERT INTO `order` (table_id, waiter_id, status, created_at) VALUES (@table_t_03, @waiter, 'COMPLETE', (TIMESTAMP(CURDATE() + INTERVAL -3 DAY, '19:15:00')));
SET @o = LAST_INSERT_ID();
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_03 AND seat_number = 1));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_lagman, 1, 9.80), (@meal, @dish_ayran, 1, 2.50);
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_03 AND seat_number = 2));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_manti, 1, 10.40), (@meal, @dish_green_tea_pot, 1, 2.80);
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_03 AND seat_number = 3));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_beef_samsa, 2, 3.20);
INSERT INTO bill (order_id, amount, tax, tip, is_paid, created_at) VALUES (@o, 31.90, 3.19, 2.00, TRUE, (TIMESTAMP(CURDATE() + INTERVAL -3 DAY, '19:15:00') + INTERVAL 60 MINUTE));
INSERT INTO payment (bill_id, amount, payment_type, name_on_card, card_last_four, created_at) VALUES (LAST_INSERT_ID(), 37.09, 'CREDIT_CARD', 'Timur Ergashev', '3310', (TIMESTAMP(CURDATE() + INTERVAL -3 DAY, '19:15:00') + INTERVAL 65 MINUTE));

-- Order 11: table T-08, COMPLETE, bill paid
INSERT INTO `order` (table_id, waiter_id, status, created_at) VALUES (@table_t_08, @waiter, 'COMPLETE', (TIMESTAMP(CURDATE() + INTERVAL -3 DAY, '16:30:00')));
SET @o = LAST_INSERT_ID();
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_08 AND seat_number = 1));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_espresso, 1, 2.60), (@meal, @dish_napoleon_cake, 1, 5.60);
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_08 AND seat_number = 2));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_fresh_lemonade, 1, 3.40);
INSERT INTO bill (order_id, amount, tax, tip, is_paid, created_at) VALUES (@o, 11.60, 1.16, 0.00, TRUE, (TIMESTAMP(CURDATE() + INTERVAL -3 DAY, '16:30:00') + INTERVAL 30 MINUTE));
INSERT INTO payment (bill_id, amount, payment_type, cash_tendered, created_at) VALUES (LAST_INSERT_ID(), 12.76, 'CASH', 20.00, (TIMESTAMP(CURDATE() + INTERVAL -3 DAY, '16:30:00') + INTERVAL 35 MINUTE));

-- Order 12: table T-04, COMPLETE, bill paid
INSERT INTO `order` (table_id, waiter_id, status, created_at) VALUES (@table_t_04, @waiter, 'COMPLETE', (TIMESTAMP(CURDATE() + INTERVAL -4 DAY, '19:00:00')));
SET @o = LAST_INSERT_ID();
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_04 AND seat_number = 1));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_tashkent_plov, 1, 11.50);
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_04 AND seat_number = 2));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_grilled_chicken, 1, 12.20);
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_04 AND seat_number = 3));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_lagman, 1, 9.80), (@meal, @dish_chak_chak, 1, 4.20);
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_04 AND seat_number = 4));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_achichuk_salad, 1, 4.50), (@meal, @dish_green_tea_pot, 1, 2.80);
INSERT INTO bill (order_id, amount, tax, tip, is_paid, created_at) VALUES (@o, 45.00, 4.50, 4.00, TRUE, (TIMESTAMP(CURDATE() + INTERVAL -4 DAY, '19:00:00') + INTERVAL 65 MINUTE));
INSERT INTO payment (bill_id, amount, payment_type, name_on_card, card_last_four, created_at) VALUES (LAST_INSERT_ID(), 53.50, 'CREDIT_CARD', 'Anvar Sobirov', '0442', (TIMESTAMP(CURDATE() + INTERVAL -4 DAY, '19:00:00') + INTERVAL 70 MINUTE));

-- Order 13: table T-06, COMPLETE, bill paid
INSERT INTO `order` (table_id, waiter_id, status, created_at) VALUES (@table_t_06, @waiter, 'COMPLETE', (TIMESTAMP(CURDATE() + INTERVAL -5 DAY, '18:20:00')));
SET @o = LAST_INSERT_ID();
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_06 AND seat_number = 1));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_lamb_shashlik, 1, 13.90), (@meal, @dish_ayran, 1, 2.50);
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_06 AND seat_number = 2));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_manti, 1, 10.40), (@meal, @dish_fresh_lemonade, 1, 3.40);
INSERT INTO bill (order_id, amount, tax, tip, is_paid, created_at) VALUES (@o, 30.20, 3.02, 0.00, TRUE, (TIMESTAMP(CURDATE() + INTERVAL -5 DAY, '18:20:00') + INTERVAL 55 MINUTE));
INSERT INTO payment (bill_id, amount, payment_type, cash_tendered, created_at) VALUES (LAST_INSERT_ID(), 33.22, 'CASH', 50.00, (TIMESTAMP(CURDATE() + INTERVAL -5 DAY, '18:20:00') + INTERVAL 60 MINUTE));

-- Order 14: table T-01, COMPLETE, bill paid
INSERT INTO `order` (table_id, waiter_id, status, created_at) VALUES (@table_t_01, @waiter, 'COMPLETE', (TIMESTAMP(CURDATE() + INTERVAL -5 DAY, '12:40:00')));
SET @o = LAST_INSERT_ID();
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_01 AND seat_number = 1));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_lentil_soup, 1, 5.00), (@meal, @dish_beef_samsa, 1, 3.20);
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_01 AND seat_number = 2));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_achichuk_salad, 1, 4.50), (@meal, @dish_green_tea_pot, 1, 2.80);
INSERT INTO bill (order_id, amount, tax, tip, is_paid, created_at) VALUES (@o, 15.50, 1.55, 0.00, TRUE, (TIMESTAMP(CURDATE() + INTERVAL -5 DAY, '12:40:00') + INTERVAL 40 MINUTE));
INSERT INTO payment (bill_id, amount, payment_type, cash_tendered, created_at) VALUES (LAST_INSERT_ID(), 17.05, 'CASH', 20.00, (TIMESTAMP(CURDATE() + INTERVAL -5 DAY, '12:40:00') + INTERVAL 45 MINUTE));

-- Order 15: table T-05, COMPLETE, bill paid
INSERT INTO `order` (table_id, waiter_id, status, created_at) VALUES (@table_t_05, @waiter, 'COMPLETE', (TIMESTAMP(CURDATE() + INTERVAL -6 DAY, '20:10:00')));
SET @o = LAST_INSERT_ID();
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_05 AND seat_number = 1));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_tashkent_plov, 1, 11.50);
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_05 AND seat_number = 2));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_tashkent_plov, 1, 11.50);
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_05 AND seat_number = 3));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_lagman, 1, 9.80);
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_05 AND seat_number = 4));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_manti, 1, 10.40);
INSERT INTO meal (order_id, seat_id) VALUES (@o, (SELECT seat_id FROM table_seat WHERE table_id = @table_t_05 AND seat_number = 5));
SET @meal = LAST_INSERT_ID();
INSERT INTO meal_item (meal_id, menu_item_id, quantity, unit_price) VALUES (@meal, @dish_napoleon_cake, 2, 5.60), (@meal, @dish_green_tea_pot, 2, 2.80);
INSERT INTO bill (order_id, amount, tax, tip, is_paid, created_at) VALUES (@o, 60.00, 6.00, 5.00, TRUE, (TIMESTAMP(CURDATE() + INTERVAL -6 DAY, '20:10:00') + INTERVAL 75 MINUTE));
INSERT INTO payment (bill_id, amount, payment_type, name_on_card, card_last_four, created_at) VALUES (LAST_INSERT_ID(), 71.00, 'CREDIT_CARD', 'Laylo Hasanova', '5528', (TIMESTAMP(CURDATE() + INTERVAL -6 DAY, '20:10:00') + INTERVAL 80 MINUTE));

SELECT '✓ Demo data loaded. Sign in as demo.manager / Manager#2026 (see README for every role).' AS status;
