-- MySQL dump 10.13  Distrib 8.0.45, for Linux (x86_64)
--
-- Host: localhost    Database: ai_chat_application_db
-- ------------------------------------------------------
-- Server version	8.0.45

/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;

--
-- Table structure for table `ai_behavior_score`
--

DROP TABLE IF EXISTS `ai_behavior_score`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `ai_behavior_score` (
  `id` int NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `behavior_code` varchar(50) NOT NULL COMMENT '关联AI行为编码',
  `score_type` varchar(30) NOT NULL COMMENT '分值类型：LIKE/ACTIVITY/FAMILIARITY',
  `score_val` tinyint DEFAULT NULL COMMENT '变动分值（-100~100）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_ai_behavior_score_type` (`behavior_code`,`score_type`) COMMENT 'AI行为+分值类型唯一'
) ENGINE=InnoDB AUTO_INCREMENT=10 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='AI行为分值配置表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `ai_behavior_score`
--

LOCK TABLES `ai_behavior_score` WRITE;
/*!40000 ALTER TABLE `ai_behavior_score` DISABLE KEYS */;
INSERT INTO `ai_behavior_score` VALUES (1,'USER_SEND_MSG','ACTIVITY',-10,'2026-05-20 16:52:40','2026-05-25 16:25:26'),(2,'USER_SEND_MSG','LIKE',1,'2026-05-20 16:52:40','2026-05-20 16:52:40'),(3,'USER_SEND_MSG','FAMILIARITY',0,'2026-05-20 16:52:40','2026-05-20 16:52:40'),(4,'AI_ACTIVE_SEND_MSG','ACTIVITY',-100,'2026-05-20 16:52:40','2026-05-20 16:52:40'),(5,'AI_ACTIVE_SEND_MSG','LIKE',-1,'2026-05-20 16:52:40','2026-05-20 16:52:40'),(6,'AI_ACTIVE_SEND_MSG','FAMILIARITY',0,'2026-05-20 16:52:40','2026-05-20 16:52:40'),(7,'WAIT','ACTIVITY',NULL,'2026-05-20 16:52:40','2026-05-20 16:52:40'),(8,'WAIT','LIKE',0,'2026-05-20 16:52:40','2026-05-20 16:52:40'),(9,'WAIT','FAMILIARITY',0,'2026-05-20 16:52:40','2026-05-20 16:52:40');
/*!40000 ALTER TABLE `ai_behavior_score` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `base_ai_behavior`
--

DROP TABLE IF EXISTS `base_ai_behavior`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `base_ai_behavior` (
  `behavior_id` int NOT NULL AUTO_INCREMENT COMMENT 'AI行为ID（主键）',
  `behavior_code` varchar(50) NOT NULL COMMENT 'AI行为编码（如AI_ACTIVE_SEND_MSG）',
  `behavior_name` varchar(30) NOT NULL COMMENT 'AI行为名称（中文描述）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`behavior_id`),
  UNIQUE KEY `uk_ai_behavior_code` (`behavior_code`) COMMENT 'AI行为编码唯一'
) ENGINE=InnoDB AUTO_INCREMENT=4 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='AI行为字典表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `base_ai_behavior`
--

LOCK TABLES `base_ai_behavior` WRITE;
/*!40000 ALTER TABLE `base_ai_behavior` DISABLE KEYS */;
INSERT INTO `base_ai_behavior` VALUES (1,'USER_SEND_MSG','AI收到用户消息','2026-05-20 16:52:40','2026-05-20 16:52:40'),(2,'AI_ACTIVE_SEND_MSG','AI主动发送消息','2026-05-20 16:52:40','2026-05-20 16:52:40'),(3,'WAIT','AI等待','2026-05-20 16:52:40','2026-05-20 16:52:40');
/*!40000 ALTER TABLE `base_ai_behavior` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `ai_emotion_log_detail`
--

DROP TABLE IF EXISTS `ai_emotion_log_detail`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `ai_emotion_log_detail` (
  `id` bigint NOT NULL COMMENT '雪花ID（主键）',
  `user_id` bigint NOT NULL COMMENT '用户ID',
  `behavior_id` int NOT NULL COMMENT '触发变动的行为ID',
  `emotion_type` varchar(20) NOT NULL COMMENT '情绪类型',
  `change_value` smallint NOT NULL COMMENT '变动分值',
  `value_after` bigint NOT NULL COMMENT '变动后分值',
  `change_reason` varchar(255) DEFAULT NULL COMMENT '变动原因',
  `behavior_time` bigint NOT NULL COMMENT '行为时间戳(毫秒)',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_user_emotion` (`user_id`,`emotion_type`),
  KEY `idx_create_time` (`create_time`),
  KEY `idx_behavior_time` (`behavior_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='AI情绪变动流水表';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `ai_emotion_log_detail`
--

LOCK TABLES `ai_emotion_log_detail` WRITE;
/*!40000 ALTER TABLE `ai_emotion_log_detail` DISABLE KEYS */;
/*!40000 ALTER TABLE `ai_emotion_log_detail` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `ai_emotion_real_state`
--

DROP TABLE IF EXISTS `ai_emotion_real_state`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `ai_emotion_real_state` (
  `id` bigint NOT NULL COMMENT '主键ID（雪花ID，手动生成）',
  `user_id` bigint NOT NULL COMMENT '归属用户ID（Integer类型，非空，关联base_user_info的user_id）',
  `like_value` bigint NOT NULL DEFAULT '0' COMMENT '喜爱值（情绪状态机核心值：-100=极度愤怒，0=冷静（初始值），100=极度喜爱）',
  `activity_value` tinyint NOT NULL DEFAULT '50' COMMENT '活跃度（0=最低/沉默，50=中等/正常，100=最高/亢奋，控制AI回复的积极程度）',
  `familiarity` tinyint NOT NULL DEFAULT '0' COMMENT '熟悉度（0=完全陌生，100=极度熟悉，反映AI对用户的了解程度）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '状态创建时间（用户首次触发情绪时生成）',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '状态更新时间（每次情绪值变化自动更新）',
  `is_valid` tinyint NOT NULL DEFAULT '1' COMMENT '是否有效（1=有效，0=无效/用户注销）',
  `is_deleted` tinyint NOT NULL DEFAULT '0' COMMENT '删除状态（0=未删除，1=已删除）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_id` (`user_id`) COMMENT '用户唯一索引（保证一个用户只有一条实时情绪状态）',
  KEY `idx_update_time` (`update_time`) COMMENT '按状态更新时间索引',
  KEY `idx_activity_update` (`activity_value`,`update_time`) COMMENT '按活跃度+更新时间索引，适配活跃度=100的查询',
  KEY `idx_is_deleted_like_update_user` (`is_deleted`,`like_value`,`update_time`,`user_id`) COMMENT '喜爱度>0查询专用覆盖索引'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='AI情绪实时状态表（动态存储喜爱值/活跃度，约束AI情绪变化，避免突变）';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `ai_emotion_real_state`
--

LOCK TABLES `ai_emotion_real_state` WRITE;
/*!40000 ALTER TABLE `ai_emotion_real_state` DISABLE KEYS */;
INSERT INTO `ai_emotion_real_state` VALUES (2057022121359441920,2,0,50,0,'2026-05-20 16:54:26','2026-05-20 16:54:26',1,0),(2068211035050868736,3,0,50,0,'2026-06-20 13:55:10','2026-06-20 13:55:10',1,0);
/*!40000 ALTER TABLE `ai_emotion_real_state` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `ai_mood_config`
--

DROP TABLE IF EXISTS `ai_mood_config`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `ai_mood_config` (
  `id` bigint NOT NULL COMMENT '主键ID（雪花ID，手动生成）',
  `user_id` bigint DEFAULT NULL COMMENT '归属用户ID（Integer类型，null=所有用户通用，非null=该用户专属配置）',
  `ai_mood_code` tinyint NOT NULL DEFAULT '1' COMMENT 'AI心情编码（关联AiMoodEnum枚举code，默认无心情（1））',
  `ai_strength_code` tinyint NOT NULL DEFAULT '1' COMMENT 'AI强度编码（关联AiMoodStrengthEnum枚举code，默认1级）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `is_valid` tinyint NOT NULL DEFAULT '1' COMMENT '是否有效（1=有效，0=无效）',
  `is_deleted` tinyint NOT NULL DEFAULT '0' COMMENT '删除状态（0=未删除，1=已删除）',
  PRIMARY KEY (`id`),
  KEY `idx_user_id` (`user_id`) COMMENT '用户索引（核心查询索引）',
  KEY `idx_create_time` (`create_time`) COMMENT '按创建时间排序索引'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='AI心情配置表（控制AI说话风格和强度，一个用户可配置多个心情）';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `ai_mood_config`
--

LOCK TABLES `ai_mood_config` WRITE;
/*!40000 ALTER TABLE `ai_mood_config` DISABLE KEYS */;
/*!40000 ALTER TABLE `ai_mood_config` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `user_behavior_score`
--

DROP TABLE IF EXISTS `user_behavior_score`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `user_behavior_score` (
  `id` int NOT NULL AUTO_INCREMENT COMMENT '主键ID',
  `behavior_code` varchar(50) NOT NULL COMMENT '关联用户行为编码',
  `score_type` varchar(30) NOT NULL COMMENT '分值类型：LIKE-喜爱值,ACTIVITY-活跃度,FAMILIARITY-熟悉度',
  `score_val` tinyint DEFAULT NULL COMMENT '变动分值（可正可负，NULL表示不配置）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_behavior_score_type` (`behavior_code`,`score_type`) COMMENT '行为+分值类型唯一约束',
  CONSTRAINT `ck_score_val` CHECK ((`score_val` between -(100) and 100))
) ENGINE=InnoDB AUTO_INCREMENT=7 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户行为分值配置表（多维度分值独立配置）';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `user_behavior_score`
--

LOCK TABLES `user_behavior_score` WRITE;
/*!40000 ALTER TABLE `user_behavior_score` DISABLE KEYS */;
INSERT INTO `user_behavior_score` VALUES (1,'CHAT_SEND_MSG','ACTIVITY',10,'2026-05-20 16:40:09','2026-05-20 16:40:09'),(2,'CHAT_SEND_MSG','LIKE',0,'2026-05-20 16:40:09','2026-05-20 16:40:09'),(3,'CHAT_SEND_MSG','FAMILIARITY',0,'2026-05-20 16:40:09','2026-05-20 16:40:09'),(4,'USER_OFFLINE','ACTIVITY',NULL,'2026-05-20 16:40:09','2026-05-20 16:40:09'),(5,'USER_OFFLINE','LIKE',0,'2026-05-20 16:40:09','2026-05-20 16:40:09'),(6,'USER_OFFLINE','FAMILIARITY',0,'2026-05-20 16:40:09','2026-05-20 16:40:09');
/*!40000 ALTER TABLE `user_behavior_score` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `user_behavior_score_detail`
--

DROP TABLE IF EXISTS `user_behavior_score_detail`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `user_behavior_score_detail` (
  `id` bigint NOT NULL COMMENT '雪花ID（主键）',
  `user_id` int NOT NULL COMMENT '用户ID（冗余，优化查询）',
  `behavior_id` int NOT NULL COMMENT '关联base_user_behavior的行为ID（业务层保证数据一致性）',
  `feature_type` varchar(20) NOT NULL COMMENT '加分特征类型（ACTIVITY-活跃度/FAVOR-喜爱度/FAMILIAR-熟悉度）',
  `add_score` tinyint NOT NULL COMMENT '本次加分值（可正可负，范围-100~100）',
  `score_after` tinyint NOT NULL COMMENT '加分后特征分值（-100~100，便于回溯）',
  `behavior_time` bigint NOT NULL COMMENT '行为发生时间戳（毫秒，精准记录行为时间）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_user_id` (`user_id`),
  KEY `idx_behavior_id` (`behavior_id`),
  KEY `idx_feature_type` (`feature_type`),
  KEY `idx_behavior_time` (`behavior_time`),
  CONSTRAINT `ck_add_score` CHECK ((`add_score` between -(100) and 100)),
  CONSTRAINT `ck_score_after` CHECK ((`score_after` between -(100) and 100))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户行为加分明细表（按【用户】维度记录每一次行为的特征加分）';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `user_behavior_score_detail`
--

LOCK TABLES `user_behavior_score_detail` WRITE;
/*!40000 ALTER TABLE `user_behavior_score_detail` DISABLE KEYS */;
/*!40000 ALTER TABLE `user_behavior_score_detail` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `user_feature_score`
--

DROP TABLE IF EXISTS `user_feature_score`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `user_feature_score` (
  `id` bigint NOT NULL COMMENT '雪花ID（主键）',
  `user_id` int NOT NULL COMMENT '用户ID（关联业务维度用户ID）',
  `activity_score` tinyint NOT NULL DEFAULT '0' COMMENT '用户活跃度分值（0-100，默认0）',
  `favor_score` tinyint NOT NULL DEFAULT '0' COMMENT '用户对AI喜爱度分值（-100到100，默认0）',
  `familiar_score` tinyint NOT NULL DEFAULT '0' COMMENT 'AI对用户熟悉度分值（0-100，默认0）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_id` (`user_id`),
  KEY `idx_user_id` (`user_id`),
  KEY `idx_activity_update` (`activity_score`,`update_time`),
  CONSTRAINT `CK_ACTIVITY_SCORE` CHECK ((`activity_score` between 0 and 100)),
  CONSTRAINT `CK_FAMILIAR_SCORE` CHECK ((`familiar_score` between 0 and 100)),
  CONSTRAINT `CK_FAVOR_SCORE` CHECK ((`favor_score` between -(100) and 100))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户特征分值表（按【用户】维度存储活跃度/喜爱度/熟悉度）';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `user_feature_score`
--

LOCK TABLES `user_feature_score` WRITE;
/*!40000 ALTER TABLE `user_feature_score` DISABLE KEYS */;
INSERT INTO `user_feature_score` VALUES (2057022121330081792,2,0,0,0,'2026-05-20 16:54:26','2026-05-20 16:54:26'),(2068211035025702912,3,0,0,0,'2026-06-20 13:55:10','2026-06-20 13:55:10');
/*!40000 ALTER TABLE `user_feature_score` ENABLE KEYS */;
UNLOCK TABLES;

--
-- Table structure for table `base_user_behavior`
--

DROP TABLE IF EXISTS `base_user_behavior`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `base_user_behavior` (
  `behavior_id` int NOT NULL AUTO_INCREMENT COMMENT '行为ID（主键）',
  `behavior_code` varchar(50) NOT NULL COMMENT '行为编码（对应BehaviorEnum的code，如CHAT_SEND_MSG、LIKE_AI_REPLY）',
  `behavior_name` varchar(30) NOT NULL COMMENT '行为名称（中文描述，如：发送聊天消息、点赞AI回复）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`behavior_id`),
  UNIQUE KEY `uk_behavior_code` (`behavior_code`)
) ENGINE=InnoDB AUTO_INCREMENT=4 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户行为字典表（原子化存储所有用户行为定义）';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `base_user_behavior`
--

LOCK TABLES `base_user_behavior` WRITE;
/*!40000 ALTER TABLE `base_user_behavior` DISABLE KEYS */;
INSERT INTO `base_user_behavior` VALUES (1,'CHAT_SEND_MSG','发送AI聊天消息','2026-05-20 16:41:04','2026-05-20 16:41:04'),(2,'USER_OFFLINE','用户离线','2026-05-20 16:41:04','2026-05-20 16:41:04');
/*!40000 ALTER TABLE `base_user_behavior` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-12-20 20:24:11
