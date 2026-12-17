CREATE DATABASE IF NOT EXISTS flashlink DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE flashlink;

-- 1. 短链映射主表
CREATE TABLE IF NOT EXISTS `t_link` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `short_code` varchar(16) NOT NULL COMMENT '短链编码，如 aB3x9K',
  `origin_url` varchar(2048) NOT NULL COMMENT '原始长链接',
  `domain` varchar(128) NOT NULL DEFAULT 'localhost:8080' COMMENT '短链域名',
  `gid` varchar(32) NOT NULL DEFAULT 'default' COMMENT '业务分组ID',
  `valid_type` tinyint NOT NULL DEFAULT '0' COMMENT '有效期类型：0永久 1自定义',
  `valid_date` datetime DEFAULT NULL COMMENT '过期时间',
  `enable_status` tinyint NOT NULL DEFAULT '1' COMMENT '启用状态：1启用 0禁用',
  `total_pv` bigint NOT NULL DEFAULT '0' COMMENT '累计点击量',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `del_flag` tinyint NOT NULL DEFAULT '0' COMMENT '逻辑删除：0未删 1已删',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_short_code` (`short_code`),
  KEY `idx_gid_del_time` (`gid`, `del_flag`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='短链映射主表';

-- 2. 短链访问明细统计表（Day 1 先故意不建业务查询索引，用于对比 EXPLAIN）
CREATE TABLE IF NOT EXISTS `t_link_access_log` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `short_code` varchar(16) NOT NULL COMMENT '短链编码',
  `msg_id` varchar(64) NOT NULL COMMENT 'RocketMQ消息唯一ID（Day 4消费幂等去重用）',
  `ip` varchar(64) NOT NULL COMMENT '访问者IP',
  `os` varchar(64) NOT NULL COMMENT '操作系统',
  `browser` varchar(32) NOT NULL COMMENT '浏览器',
  `device` varchar(16) NOT NULL COMMENT '设备类型：PC/Mobile',
  `access_time` datetime NOT NULL COMMENT '访问时间',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '入库时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_msg_id` (`msg_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='短链访问明细表';

-- 3. 灌入 10 万条随机访问日志（MySQL 8.0 语法要求 WITH 写在 INSERT INTO 之后、SELECT 之前）
INSERT INTO t_link_access_log (short_code, msg_id, ip, os, browser, device, access_time)
WITH RECURSIVE
  t1 AS (SELECT 1 AS n UNION ALL SELECT n + 1 FROM t1 WHERE n < 500),
  t2 AS (SELECT 1 AS m UNION ALL SELECT m + 1 FROM t2 WHERE m < 200)
SELECT
  CONCAT('code', LPAD(FLOOR(RAND() * 500), 4, '0')),
  UUID(),
  CONCAT('192.168.', FLOOR(RAND() * 255), '.', FLOOR(RAND() * 255)),
  ELT(1 + FLOOR(RAND() * 4), 'Windows', 'macOS', 'Android', 'iOS'),
  ELT(1 + FLOOR(RAND() * 3), 'Chrome', 'Safari', 'Edge'),
  ELT(1 + FLOOR(RAND() * 2), 'PC', 'Mobile'),
  DATE_SUB(NOW(), INTERVAL FLOOR(RAND() * 43200) MINUTE)
FROM t1 CROSS JOIN t2;

-- 4. 实验第一步：无索引查询与 EXPLAIN（先运行下面两条看 type=ALL）
-- SELECT os, COUNT(*) AS cnt FROM t_link_access_log WHERE short_code = 'code0088' AND access_time >= DATE_SUB(NOW(), INTERVAL 7 DAY) GROUP BY os;
-- EXPLAIN SELECT os, COUNT(*) AS cnt FROM t_link_access_log WHERE short_code = 'code0088' AND access_time >= DATE_SUB(NOW(), INTERVAL 7 DAY) GROUP BY os;

-- 5. 实验第二步：加联合索引（覆盖索引）后再次执行上面的 SELECT 和 EXPLAIN
-- ALTER TABLE t_link_access_log ADD INDEX idx_code_time_os (short_code, access_time, os);
