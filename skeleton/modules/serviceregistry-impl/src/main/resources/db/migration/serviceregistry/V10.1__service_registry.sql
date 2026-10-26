-- Service registry and job queue. Schema owned by Flyway (ADR-0005); IDs come from sequences, see ADR-0005.
-- All instants are stored as points in time (Hibernate maps Instant to UTC); a column type without time zone made
-- the CURRENT_TIMESTAMP comparison of the dispatcher lease wrong whenever JVM and database time zones differed.
-- Portable between H2, PostgreSQL and MariaDB (10.3+). The Flyway placeholders carry the only vendor differences:
--   ts:          instants          H2/PostgreSQL: TIMESTAMP WITH TIME ZONE   MariaDB: TIMESTAMP(6)
--   text_medium: payload (up to 16 MB)   H2/PostgreSQL: TEXT   MariaDB: MEDIUMTEXT
--   text_long:   job arguments           H2/PostgreSQL: TEXT   MariaDB: LONGTEXT

CREATE SEQUENCE oc_host_registration_seq START WITH 1 INCREMENT BY 50;
CREATE SEQUENCE oc_service_registration_seq START WITH 1 INCREMENT BY 50;
CREATE SEQUENCE oc_job_seq START WITH 1 INCREMENT BY 50;
CREATE SEQUENCE oc_incident_seq START WITH 1 INCREMENT BY 50;

CREATE TABLE oc_host_registration (
  id BIGINT NOT NULL,
  host VARCHAR(255) NOT NULL,
  address VARCHAR(39) NOT NULL,
  node_name VARCHAR(255),
  memory BIGINT NOT NULL,
  cores INTEGER NOT NULL,
  max_load REAL NOT NULL,
  online BOOLEAN NOT NULL,
  active BOOLEAN NOT NULL,
  maintenance BOOLEAN NOT NULL,
  PRIMARY KEY (id),
  CONSTRAINT UNQ_oc_host_registration_host UNIQUE (host)
);
CREATE INDEX IX_oc_host_registration_online ON oc_host_registration (online);
CREATE INDEX IX_oc_host_registration_active ON oc_host_registration (active);

CREATE TABLE oc_service_registration (
  id BIGINT NOT NULL,
  online_from ${ts},
  service_type VARCHAR(255) NOT NULL,
  host_registration BIGINT,
  path VARCHAR(255) NOT NULL,
  service_state INTEGER NOT NULL,
  state_changed ${ts},
  warning_state_trigger INTEGER,
  error_state_trigger INTEGER,
  active BOOLEAN NOT NULL,
  online BOOLEAN NOT NULL,
  job_producer BOOLEAN NOT NULL,
  PRIMARY KEY (id),
  CONSTRAINT UNQ_oc_service_registration UNIQUE (host_registration, service_type),
  CONSTRAINT FK_oc_service_registration_host FOREIGN KEY (host_registration) REFERENCES oc_host_registration (id)
);
CREATE INDEX IX_oc_service_registration_service_type ON oc_service_registration (service_type);
CREATE INDEX IX_oc_service_registration_service_state ON oc_service_registration (service_state);
CREATE INDEX IX_oc_service_registration_active ON oc_service_registration (active);
CREATE INDEX IX_oc_service_registration_host_registration ON oc_service_registration (host_registration);

CREATE TABLE oc_job (
  id BIGINT NOT NULL,
  creator VARCHAR(255) NOT NULL,
  instance_version BIGINT NOT NULL,
  status INTEGER,
  operation VARCHAR(128),
  date_completed ${ts},
  date_created ${ts},
  date_started ${ts},
  queue_time BIGINT,
  run_time BIGINT,
  payload ${text_medium},
  dispatchable BOOLEAN,
  job_load REAL NOT NULL,
  creator_service BIGINT,
  processor_service BIGINT,
  parent BIGINT,
  root BIGINT,
  PRIMARY KEY (id),
  CONSTRAINT FK_oc_job_creator_service FOREIGN KEY (creator_service) REFERENCES oc_service_registration (id),
  CONSTRAINT FK_oc_job_processor_service FOREIGN KEY (processor_service) REFERENCES oc_service_registration (id),
  CONSTRAINT FK_oc_job_parent FOREIGN KEY (parent) REFERENCES oc_job (id),
  CONSTRAINT FK_oc_job_root FOREIGN KEY (root) REFERENCES oc_job (id)
);
CREATE INDEX IX_oc_job_parent ON oc_job (parent);
CREATE INDEX IX_oc_job_root ON oc_job (root);
CREATE INDEX IX_oc_job_creator_service ON oc_job (creator_service);
CREATE INDEX IX_oc_job_processor_service ON oc_job (processor_service);
CREATE INDEX IX_oc_job_status ON oc_job (status);
CREATE INDEX IX_oc_job_date_created ON oc_job (date_created);
CREATE INDEX IX_oc_job_date_completed ON oc_job (date_completed);
CREATE INDEX IX_oc_job_dispatchable ON oc_job (dispatchable);
CREATE INDEX IX_oc_job_operation ON oc_job (operation);

CREATE TABLE oc_job_argument (
  job_id BIGINT NOT NULL,
  argument_index INTEGER NOT NULL,
  argument ${text_long},
  PRIMARY KEY (job_id, argument_index),
  CONSTRAINT FK_oc_job_argument_job FOREIGN KEY (job_id) REFERENCES oc_job (id)
);
CREATE INDEX IX_oc_job_argument_job_id ON oc_job_argument (job_id);

CREATE TABLE oc_incident (
  id BIGINT NOT NULL,
  jobid BIGINT,
  created ${ts},
  code VARCHAR(255),
  severity INTEGER,
  parameters TEXT,
  details TEXT,
  PRIMARY KEY (id)
);
CREATE INDEX IX_oc_incident_jobid ON oc_incident (jobid);
CREATE INDEX IX_oc_incident_severity ON oc_incident (severity);

CREATE TABLE oc_incident_text (
  id VARCHAR(128) NOT NULL,
  text VARCHAR(2038) NOT NULL,
  PRIMARY KEY (id)
);

CREATE TABLE oc_dispatch_lock (
  id BIGINT NOT NULL,
  owner VARCHAR(255),
  lease_expires ${ts} NOT NULL,
  PRIMARY KEY (id)
);
-- The singleton row the dispatcher election works on (the old code seeded it lazily at runtime).
INSERT INTO oc_dispatch_lock (id, owner, lease_expires) VALUES (1, NULL, CURRENT_TIMESTAMP);
