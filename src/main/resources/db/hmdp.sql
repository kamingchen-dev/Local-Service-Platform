SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;
CREATE TABLE IF NOT EXISTS `tb_blog`  (
  `id` bigint(20) UNSIGNED NOT NULL AUTO_INCREMENT COMMENT 'Primary key',
  `shop_id` bigint(20) NOT NULL COMMENT 'Shop ID',
  `user_id` bigint(20) UNSIGNED NOT NULL COMMENT 'Member ID',
  `title` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'Title',
  `images` varchar(2048) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT 'Comma-separated image paths',
  `content` varchar(2048) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT 'Review or comment text',
  `liked` int(8) UNSIGNED NULL DEFAULT 0 COMMENT 'Like count',
  `comments` int(8) UNSIGNED NULL DEFAULT NULL COMMENT 'Comment count',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Created at',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT 'Updated at',
  PRIMARY KEY (`id`) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 23 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci ROW_FORMAT = Compact;
CREATE TABLE IF NOT EXISTS `tb_blog_comments`  (
  `id` bigint(20) UNSIGNED NOT NULL AUTO_INCREMENT COMMENT 'Primary key',
  `user_id` bigint(20) UNSIGNED NOT NULL COMMENT 'Member ID',
  `blog_id` bigint(20) UNSIGNED NOT NULL COMMENT 'Review ID',
  `parent_id` bigint(20) UNSIGNED NOT NULL COMMENT 'Root comment ID, or zero for a top-level comment',
  `answer_id` bigint(20) UNSIGNED NOT NULL COMMENT 'ID of the comment being replied to',
  `content` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT 'Review or comment text',
  `liked` int(8) UNSIGNED NULL DEFAULT NULL COMMENT 'Like count',
  `status` tinyint(1) UNSIGNED NULL DEFAULT NULL COMMENT '0 visible, 1 reported, 2 hidden',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Created at',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT 'Updated at',
  PRIMARY KEY (`id`) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 1 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci ROW_FORMAT = Compact;
CREATE TABLE IF NOT EXISTS `tb_follow`  (
  `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT 'Primary key',
  `user_id` bigint(20) UNSIGNED NOT NULL COMMENT 'Member ID',
  `follow_user_id` bigint(20) UNSIGNED NOT NULL COMMENT 'Followed member ID',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Created at',
  PRIMARY KEY (`id`) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 1 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci ROW_FORMAT = Compact;
CREATE TABLE IF NOT EXISTS `tb_seckill_voucher`  (
  `voucher_id` bigint(20) UNSIGNED NOT NULL COMMENT 'Voucher ID',
  `stock` int(8) NOT NULL COMMENT 'Remaining stock',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Created at',
  `begin_time` timestamp NOT NULL COMMENT 'Starts at',
  `end_time` timestamp NOT NULL COMMENT 'Ends at',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT 'Updated at',
  PRIMARY KEY (`voucher_id`) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT 'Flash-sale schedule and inventory' ROW_FORMAT = Compact;
CREATE TABLE IF NOT EXISTS `tb_shop`  (
  `id` bigint(20) UNSIGNED NOT NULL AUTO_INCREMENT COMMENT 'Primary key',
  `name` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT 'Display name',
  `type_id` bigint(20) UNSIGNED NOT NULL COMMENT 'Shop category ID',
  `images` varchar(1024) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT 'Comma-separated image paths',
  `area` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT 'Neighborhood',
  `address` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT 'Street address',
  `x` double UNSIGNED NOT NULL COMMENT 'Longitude',
  `y` double UNSIGNED NOT NULL COMMENT 'Latitude',
  `avg_price` bigint(10) UNSIGNED NULL DEFAULT NULL COMMENT 'Average price in whole currency units',
  `sold` int(10) UNSIGNED ZEROFILL NOT NULL COMMENT 'Sales count',
  `comments` int(10) UNSIGNED ZEROFILL NOT NULL COMMENT 'Comment count',
  `score` int(2) UNSIGNED ZEROFILL NOT NULL COMMENT 'Rating on the 0 to 50 scale',
  `open_hours` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT 'Opening hours',
  `create_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Created at',
  `update_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT 'Updated at',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `foreign_key_type`(`type_id`) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 15 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci ROW_FORMAT = Compact;
CREATE TABLE IF NOT EXISTS `tb_shop_type`  (
  `id` bigint(20) UNSIGNED NOT NULL AUTO_INCREMENT COMMENT 'Primary key',
  `name` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT 'Display name',
  `icon` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT 'Icon path',
  `sort` int(3) UNSIGNED NULL DEFAULT NULL COMMENT 'Sort order',
  `create_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Created at',
  `update_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT 'Updated at',
  PRIMARY KEY (`id`) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 11 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci ROW_FORMAT = Compact;
CREATE TABLE IF NOT EXISTS `tb_sign`  (
  `id` bigint(20) UNSIGNED NOT NULL AUTO_INCREMENT COMMENT 'Primary key',
  `user_id` bigint(20) UNSIGNED NOT NULL COMMENT 'Member ID',
  `year` year NOT NULL COMMENT 'Check-in year',
  `month` tinyint(2) NOT NULL COMMENT 'Check-in month',
  `date` date NOT NULL COMMENT 'Check-in date',
  `is_backup` tinyint(1) UNSIGNED NULL DEFAULT NULL COMMENT 'Backup check-in indicator',
  PRIMARY KEY (`id`) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 1 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci ROW_FORMAT = Compact;
CREATE TABLE IF NOT EXISTS `tb_user`  (
  `id` bigint(20) UNSIGNED NOT NULL AUTO_INCREMENT COMMENT 'Primary key',
  `phone` varchar(11) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT 'Phone number',
  `password` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT 'Password hash',
  `nick_name` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT 'Display name',
  `icon` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT 'Icon path',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Created at',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT 'Updated at',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uniqe_key_phone`(`phone`) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 1010 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci ROW_FORMAT = Compact;
CREATE TABLE IF NOT EXISTS `tb_user_info`  (
  `user_id` bigint(20) UNSIGNED NOT NULL COMMENT 'Member ID',
  `city` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT '' COMMENT 'City',
  `introduce` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT 'Short biography',
  `fans` int(8) UNSIGNED NULL DEFAULT 0 COMMENT 'Follower count',
  `followee` int(8) UNSIGNED NULL DEFAULT 0 COMMENT 'Following count',
  `gender` tinyint(1) UNSIGNED NULL DEFAULT 0 COMMENT 'Profile gender value',
  `birthday` date NULL DEFAULT NULL COMMENT 'Birth date',
  `credits` int(8) UNSIGNED NULL DEFAULT 0 COMMENT 'Member credits',
  `level` tinyint(1) UNSIGNED NULL DEFAULT 0 COMMENT 'Membership level',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Created at',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT 'Updated at',
  PRIMARY KEY (`user_id`) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci ROW_FORMAT = Compact;
CREATE TABLE IF NOT EXISTS `tb_voucher`  (
  `id` bigint(20) UNSIGNED NOT NULL AUTO_INCREMENT COMMENT 'Primary key',
  `shop_id` bigint(20) UNSIGNED NULL DEFAULT NULL COMMENT 'Shop ID',
  `title` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT 'Title',
  `sub_title` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT 'Short description',
  `rules` varchar(1024) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT 'Redemption terms',
  `pay_value` bigint(10) UNSIGNED NOT NULL COMMENT 'Cost in cents',
  `actual_value` bigint(10) NOT NULL COMMENT 'Face value in cents',
  `type` tinyint(1) UNSIGNED NOT NULL DEFAULT 0 COMMENT '0 for regular vouchers, 1 for flash-sale vouchers',
  `status` tinyint(1) UNSIGNED NOT NULL DEFAULT 1 COMMENT '1 available, 2 hidden, 3 expired',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Created at',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT 'Updated at',
  PRIMARY KEY (`id`) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 10 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci ROW_FORMAT = Compact;
CREATE TABLE IF NOT EXISTS `tb_voucher_order`  (
  `id` bigint(20) NOT NULL COMMENT 'Primary key',
  `user_id` bigint(20) UNSIGNED NOT NULL COMMENT 'Member ID',
  `voucher_id` bigint(20) UNSIGNED NOT NULL COMMENT 'Voucher ID',
  `pay_type` tinyint(1) UNSIGNED NOT NULL DEFAULT 1 COMMENT 'Payment method code',
  `status` tinyint(1) UNSIGNED NOT NULL DEFAULT 1 COMMENT '1 unpaid, 2 paid, 3 redeemed, 4 canceled, 5 refunding, 6 refunded',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Created at',
  `pay_time` timestamp NULL DEFAULT NULL COMMENT 'Payment time',
  `use_time` timestamp NULL DEFAULT NULL COMMENT 'Redemption time',
  `refund_time` timestamp NULL DEFAULT NULL COMMENT 'Refund time',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT 'Updated at',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE KEY uq_voucher_order_member (`user_id`, `voucher_id`)
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci ROW_FORMAT = Compact;

SET FOREIGN_KEY_CHECKS = 1;
