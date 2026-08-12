-- ============================================================
-- 用户表建表脚本（数据库：travel_planning_agent）
-- ============================================================
USE travel_planning_agent;

CREATE TABLE IF NOT EXISTS user (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    username      VARCHAR(50)  NOT NULL UNIQUE COMMENT '用户名（唯一标识）',
    password      VARCHAR(255) NOT NULL        COMMENT 'BCrypt 加密密码',
    email         VARCHAR(100)                 COMMENT '电子邮箱',
    nickname      VARCHAR(50)                  COMMENT '账号昵称',
    avatar        VARCHAR(500)                 COMMENT '头像URL',
    phone         VARCHAR(20)                  COMMENT '手机号',
    gender        VARCHAR(10)  DEFAULT '保密'  COMMENT '性别：男/女/保密',
    birthday      DATE                         COMMENT '生日',
    bio           VARCHAR(500)                 COMMENT '个人简介',
    created_at    DATETIME     DEFAULT CURRENT_TIMESTAMP,
    last_login_at DATETIME                     COMMENT '最后登录时间',
    deleted       TINYINT      DEFAULT 0       COMMENT '逻辑删除：0未删1已删',
    INDEX idx_username (username),
    INDEX idx_email (email)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户表';

-- ============================================================
-- 初始化测试用户（密码：123456，BCrypt 加密）
-- ============================================================
INSERT INTO user (username, password, email, nickname, bio)
SELECT 'testuser', '$2a$10$N.ZOn9G6/YLFixAOPMg/h.z7pCu6v2XyFDtC4q.jeeGm/TEZyj3C6',
       'test@example.com', '测试用户', '热爱旅行，喜欢探索未知'
WHERE NOT EXISTS (SELECT 1 FROM user WHERE username = 'testuser');

-- ============================================================
-- 旅行规划表建表脚本
-- ============================================================
CREATE TABLE IF NOT EXISTS travel_plan (
    id                   BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id              BIGINT       NOT NULL         COMMENT '关联用户ID',
    trip_title           VARCHAR(200)                  COMMENT '行程标题',
    city                 VARCHAR(50)  NOT NULL         COMMENT '目的地城市',
    start_date           DATE         NOT NULL         COMMENT '开始日期',
    end_date             DATE         NOT NULL         COMMENT '结束日期',
    travelers            INT          NOT NULL         COMMENT '旅行人数',
    pace                 VARCHAR(20)                   COMMENT '节奏偏好',
    accommodation        VARCHAR(20)                   COMMENT '住宿偏好',
    budget               INT                           COMMENT '预算金额',
    travel_preferences   VARCHAR(500)                  COMMENT '旅行偏好JSON数组',
    food_preferences     VARCHAR(500)                  COMMENT '饮食偏好JSON数组',
    extra_requirements   VARCHAR(500)                  COMMENT '额外要求',
    plan_content         LONGTEXT     NOT NULL         COMMENT 'AI生成的完整规划JSON',
    created_at           DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    INDEX idx_user_id (user_id),
    INDEX idx_created_at (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='旅行规划表';
