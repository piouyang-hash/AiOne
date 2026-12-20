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
-- Table structure for table `ai_personality_config`
--

DROP TABLE IF EXISTS `ai_personality_config`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `ai_personality_config` (
  `id` bigint NOT NULL COMMENT '主键ID（雪花ID，手动生成）',
  `user_id` bigint DEFAULT NULL COMMENT '归属用户ID（Integer类型，null=所有用户通用，非null=该用户专属性格）',
  `ai_personality_code` tinyint NOT NULL DEFAULT '1' COMMENT 'AI基本性格编码（关联AiPersonalityEnum枚举code，默认中性（1））',
  `personality_strength_code` tinyint NOT NULL DEFAULT '1' COMMENT '性格强度编码（关联AiPersonalityStrengthEnum枚举code，默认1级：基础强度）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `is_valid` tinyint NOT NULL DEFAULT '1' COMMENT '是否有效（1=有效，0=无效）',
  `is_deleted` tinyint NOT NULL DEFAULT '0' COMMENT '删除状态（0=未删除，1=已删除）',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_id` (`user_id`) COMMENT '用户唯一索引（保证一个用户仅1套性格配置）',
  KEY `idx_create_time` (`create_time`) COMMENT '按创建时间排序索引'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='AI基本性格配置表（控制AI底层性格类型+强度等级，一个用户仅生效1套性格配置）';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping data for table `ai_personality_config`
--

LOCK TABLES `ai_personality_config` WRITE;
/*!40000 ALTER TABLE `ai_personality_config` DISABLE KEYS */;
/*!40000 ALTER TABLE `ai_personality_config` ENABLE KEYS */;
UNLOCK TABLES;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-12-20 20:27:27
