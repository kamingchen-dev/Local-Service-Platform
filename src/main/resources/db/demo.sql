SET NAMES utf8mb4;

INSERT INTO tb_shop_type (id, name, sort) VALUES
(1, 'Restaurants', 1), (2, 'Coffee', 2);

INSERT INTO tb_shop (id, name, type_id, images, area, address, x, y, avg_price, sold, comments, score, open_hours) VALUES
(1, 'Harbour Table', 1, '/images/harbour-table.jpg', 'Central', '18 Harbour Walk, Central', 114.1577, 22.2819, 160, 42, 1, 48, '11:30 - 22:00'),
(2, 'Morning Kind Cafe', 2, '/images/morning-kind-cafe.jpg', 'Sheung Wan', '24 Market Lane, Sheung Wan', 114.1507, 22.2853, 65, 31, 0, 47, '08:00 - 18:00'),
(3, 'Lantern Noodle Bar', 1, '/images/lantern-noodle-bar.jpg', 'Central', '6 Lantern Lane, Central', 114.1548, 22.2822, 95, 19, 0, 46, '11:00 - 21:00');

INSERT INTO tb_user (id, phone, nick_name, icon) VALUES
(1, '55501001', 'Jamie Park', ''),
(2, '55501002', 'Morgan Lee', ''),
(3, '55501003', 'Alex Brooks', '');

INSERT INTO tb_blog (id, shop_id, user_id, title, images, content, liked, comments) VALUES
(1, 1, 2, 'Dinner by the harbour', '/images/harbour-table.jpg',
 'A relaxed room for an early dinner. Get a table along the windows if you can.', 0, 1),
(2, 2, 3, 'A quiet coffee break', '/images/morning-kind-cafe.jpg',
 'I stopped here for a flat white before exploring the neighborhood. The window seats are worth a look.', 0, 0),
(3, 3, 2, 'A warm bowl after work', '/images/lantern-noodle-bar.jpg',
 'The broth was rich and the noodles kept their bite. I would order the same bowl again.', 0, 0);

INSERT INTO tb_blog_comments (id, user_id, blog_id, parent_id, answer_id, content, liked, status) VALUES
(1, 3, 1, 0, 0, 'The early dinner service was great on my visit too.', 0, 0);

INSERT INTO tb_voucher (id, shop_id, title, sub_title, rules, pay_value, actual_value, type, status) VALUES
(1, 1, 'Harbour dinner credit', 'Flash sale', 'Reserve one voucher per account. Valid during dinner service.', 8800, 12000, 1, 1),
(2, 1, 'Lunch table credit', 'Regular voucher', 'Available for a weekday lunch reservation.', 6000, 8000, 0, 1),
(3, 2, 'Coffee and pastry credit', 'Flash sale', 'Reserve one voucher per account. Valid during opening hours.', 2500, 3800, 1, 1),
(4, 3, 'Noodle bowl credit', 'Regular voucher', 'Redeem during opening hours.', 6800, 8500, 0, 1);

INSERT INTO tb_seckill_voucher (voucher_id, stock, begin_time, end_time) VALUES
(1, 24, DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_ADD(NOW(), INTERVAL 90 DAY)),
(3, 24, DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_ADD(NOW(), INTERVAL 90 DAY));
