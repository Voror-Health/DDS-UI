-- The subscriber_transform tables, from vhp-dbversions MySQL/subscriber_transform.sql (2026-11-30) without its CREATE DATABASE and USE lines.
-- MySQL dump 10.13  Distrib 8.0.44, for Win64 (x86_64)
--
-- ------------------------------------------------------
-- Server version	8.4.9

/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;

--
-- Table structure for table `code_set`
--

DROP TABLE IF EXISTS `code_set`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `code_set` (
  `id` int NOT NULL,
  `code_set_name` varchar(255) NOT NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `code_set_codes`
--

DROP TABLE IF EXISTS `code_set_codes`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `code_set_codes` (
  `code_set_id` int NOT NULL,
  `read2_concept_id` varchar(12) CHARACTER SET utf8mb3 COLLATE utf8mb3_bin NOT NULL,
  `ctv3_concept_id` varchar(12) CHARACTER SET utf8mb3 COLLATE utf8mb3_bin NOT NULL,
  `sct_concept_id` varchar(18) NOT NULL,
  PRIMARY KEY (`code_set_id`,`read2_concept_id`,`ctv3_concept_id`,`sct_concept_id`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `enterprise_age`
--

DROP TABLE IF EXISTS `enterprise_age`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `enterprise_age` (
  `enterprise_patient_id` bigint NOT NULL,
  `date_of_birth` date NOT NULL,
  `date_next_change` date NOT NULL,
  PRIMARY KEY (`enterprise_patient_id`),
  KEY `ix_date_next_change` (`date_next_change`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `enterprise_id_map`
--

DROP TABLE IF EXISTS `enterprise_id_map`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `enterprise_id_map` (
  `resource_type` varchar(50) NOT NULL,
  `resource_id` char(36) NOT NULL,
  `enterprise_id` bigint NOT NULL AUTO_INCREMENT,
  PRIMARY KEY (`resource_id`,`resource_type`),
  UNIQUE KEY `uix_enterprise_id_map_auto_increment` (`enterprise_id`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `enterprise_id_map_3`
--

DROP TABLE IF EXISTS `enterprise_id_map_3`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `enterprise_id_map_3` (
  `resource_type` varchar(50) NOT NULL,
  `resource_id` char(36) NOT NULL,
  `enterprise_id` bigint NOT NULL AUTO_INCREMENT,
  PRIMARY KEY (`resource_id`,`resource_type`),
  UNIQUE KEY `uix_enterprise_id_map_3_auto_increment` (`enterprise_id`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `enterprise_instance_map`
--

DROP TABLE IF EXISTS `enterprise_instance_map`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `enterprise_instance_map` (
  `resource_type` varchar(50) NOT NULL,
  `resource_id_from` char(36) NOT NULL,
  `resource_id_to` char(36) DEFAULT NULL,
  `mapping_value` varchar(1000) DEFAULT NULL,
  PRIMARY KEY (`resource_id_from`,`resource_type`),
  KEY `ix_enterprise_instance_map_type_value` (`resource_type`,`mapping_value`),
  KEY `ix_resource_to` (`resource_id_to`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `enterprise_organisation_id_map`
--

DROP TABLE IF EXISTS `enterprise_organisation_id_map`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `enterprise_organisation_id_map` (
  `service_id` char(36) NOT NULL,
  `enterprise_id` bigint NOT NULL,
  PRIMARY KEY (`service_id`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `enterprise_person_id_map`
--

DROP TABLE IF EXISTS `enterprise_person_id_map`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `enterprise_person_id_map` (
  `enterprise_person_id` bigint NOT NULL AUTO_INCREMENT,
  `person_id` char(36) NOT NULL,
  PRIMARY KEY (`person_id`),
  UNIQUE KEY `uix_enterprise_person_id_map_auto_increment` (`enterprise_person_id`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `enterprise_person_update_history`
--

DROP TABLE IF EXISTS `enterprise_person_update_history`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `enterprise_person_update_history` (
  `date_run` timestamp NOT NULL,
  PRIMARY KEY (`date_run`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `exchange_batch_extra_resources`
--

DROP TABLE IF EXISTS `exchange_batch_extra_resources`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `exchange_batch_extra_resources` (
  `exchange_id` char(36) NOT NULL,
  `batch_id` char(36) NOT NULL,
  `resource_id` char(36) NOT NULL,
  `resource_type` varchar(50) NOT NULL,
  PRIMARY KEY (`exchange_id`,`batch_id`,`resource_id`,`resource_type`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `explicit_cohort_patient`
--

DROP TABLE IF EXISTS `explicit_cohort_patient`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `explicit_cohort_patient` (
  `subscriber_config_name` varchar(60) NOT NULL,
  `nhs_number` varchar(10) NOT NULL,
  `dt_updated` datetime(3) NOT NULL,
  `in_cohort` tinyint(1) DEFAULT NULL,
  PRIMARY KEY (`subscriber_config_name`,`nhs_number`,`dt_updated`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 ROW_FORMAT=COMPRESSED KEY_BLOCK_SIZE=8 COMMENT='defines patient list in explicit cohorts';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `patient_version_transformed`
--

DROP TABLE IF EXISTS `patient_version_transformed`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `patient_version_transformed` (
  `patient_id` char(36) NOT NULL COMMENT 'FHIR Patient resource UUID',
  `subscriber_config_name` varchar(50) NOT NULL COMMENT 'necessary for when multiple feeds use the same subscriber_transform DB',
  `subscriber_id` bigint DEFAULT NULL COMMENT 'subscriber ID corresponding to the patient UUID',
  `dt_version` datetime DEFAULT NULL COMMENT 'datetime of the FHIR Patient version',
  PRIMARY KEY (`patient_id`,`subscriber_config_name`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COMMENT='records the specific version of the Patient resource last sent to the the subscriber';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `pseudo_id_audit`
--

DROP TABLE IF EXISTS `pseudo_id_audit`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `pseudo_id_audit` (
  `salt_key_name` varchar(255) NOT NULL,
  `source_values` varchar(255) NOT NULL,
  `pseudo_id` varchar(255) NOT NULL,
  PRIMARY KEY (`salt_key_name`,`source_values`),
  KEY `ix` (`pseudo_id`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 COMMENT='audit of all pseudo IDs ever generated and what from';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `pseudo_id_map`
--

DROP TABLE IF EXISTS `pseudo_id_map`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `pseudo_id_map` (
  `patient_id` char(36) NOT NULL,
  `pseudo_id` varchar(255) NOT NULL,
  PRIMARY KEY (`patient_id`),
  KEY `ix_pseudo_id_map_pseudo_id` (`pseudo_id`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `subscriber_cohort`
--

DROP TABLE IF EXISTS `subscriber_cohort`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `subscriber_cohort` (
  `patient_id` char(36) NOT NULL,
  `subscriber_config_name` varchar(50) NOT NULL,
  `service_id` char(36) NOT NULL,
  `in_cohort` tinyint(1) NOT NULL,
  `reason` varchar(255) DEFAULT NULL,
  `dt_updated` datetime(3) NOT NULL,
  `batch_id_updated` char(36) NOT NULL,
  PRIMARY KEY (`patient_id`,`subscriber_config_name`,`batch_id_updated`,`dt_updated`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1 ROW_FORMAT=COMPRESSED KEY_BLOCK_SIZE=8 COMMENT='records when a patient entered or left a subscriber cohort';
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `subscriber_id_map`
--

DROP TABLE IF EXISTS `subscriber_id_map`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `subscriber_id_map` (
  `subscriber_table` tinyint NOT NULL COMMENT 'ID of the target table this ID is for',
  `subscriber_id` bigint NOT NULL AUTO_INCREMENT,
  `source_id` varchar(250) NOT NULL COMMENT 'Source ID (e.g. FHIR reference) that this ID is mapped from',
  PRIMARY KEY (`source_id`,`subscriber_table`),
  UNIQUE KEY `uix_subscriber_id_map_auto_increment` (`subscriber_id`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `subscriber_id_map_3`
--

DROP TABLE IF EXISTS `subscriber_id_map_3`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `subscriber_id_map_3` (
  `subscriber_table` tinyint NOT NULL COMMENT 'ID of the target table this ID is for',
  `subscriber_id` bigint NOT NULL AUTO_INCREMENT,
  `source_id` varchar(250) NOT NULL COMMENT 'Source ID (e.g. FHIR reference) that this ID is mapped from',
  PRIMARY KEY (`source_id`,`subscriber_table`),
  UNIQUE KEY `uix_subscriber_id_map_3_auto_increment` (`subscriber_id`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `subscriber_pseudo_id_map`
--

DROP TABLE IF EXISTS `subscriber_pseudo_id_map`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `subscriber_pseudo_id_map` (
  `patient_id` char(36) NOT NULL,
  `subscriber_patient_id` bigint NOT NULL,
  `salt_key_name` varchar(255) NOT NULL,
  `pseudo_id` varchar(255) NOT NULL,
  PRIMARY KEY (`patient_id`,`salt_key_name`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Dumping events
--

--
-- Dumping routines
--
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-11-30 14:19:38
