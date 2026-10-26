-- Workflow instances (oc_workflow and its child tables). Schema owned by Flyway (ADR-0005).
-- Mapping decisions are in tasks/proposals/workflow-service-mapping.md:
--  * oc_workflow.id is the id of the job that runs the workflow and is assigned by the workflow service: no sequence;
--  * oc_workflow_operation.id comes from a sequence (ADR-0005, increment = allocation size 50);
--  * no organization_id column (ADR-0005), the old column and its index are gone;
--  * enums are stored by ordinal as before (state columns INTEGER); WorkflowIndexData reads oc_workflow.state as int;
--  * instants are points in time; old @Lob columns are ${text_long}, the media package ${text_medium}.
-- Flyway placeholders, per database kind (see the P0-8 test profiles):
--   ts:          H2/PostgreSQL: TIMESTAMP WITH TIME ZONE   MariaDB: TIMESTAMP(6)
--   text_medium: H2: CLOB   PostgreSQL: TEXT   MariaDB: MEDIUMTEXT
--   text_long:   H2: CLOB   PostgreSQL: TEXT   MariaDB: LONGTEXT

CREATE SEQUENCE oc_workflow_operation_seq START WITH 1 INCREMENT BY 50;

CREATE TABLE oc_workflow (
  id BIGINT NOT NULL,
  state INTEGER,
  template VARCHAR(255),
  title VARCHAR(255),
  description ${text_long},
  creator_id VARCHAR(255),
  date_created ${ts},
  date_completed ${ts},
  mediapackage ${text_medium},
  mediapackage_id VARCHAR(128),
  series_id VARCHAR(128),
  PRIMARY KEY (id)
);
CREATE INDEX IX_oc_workflow_mediapackage_id ON oc_workflow (mediapackage_id);
CREATE INDEX IX_oc_workflow_series_id ON oc_workflow (series_id);

CREATE TABLE oc_workflow_configuration (
  workflow_id BIGINT NOT NULL,
  configuration_key VARCHAR(255) NOT NULL,
  configuration_value ${text_long},
  PRIMARY KEY (workflow_id, configuration_key),
  CONSTRAINT FK_oc_workflow_configuration_workflow FOREIGN KEY (workflow_id) REFERENCES oc_workflow (id)
);
CREATE INDEX IX_oc_workflow_configuration_workflow_id ON oc_workflow_configuration (workflow_id);

CREATE TABLE oc_workflow_operation (
  id BIGINT NOT NULL,
  workflow_id BIGINT NOT NULL,
  position INTEGER,
  template VARCHAR(255),
  job BIGINT,
  state INTEGER,
  description ${text_long},
  fail_on_error BOOLEAN NOT NULL,
  if_condition ${text_long},
  exception_handler_workflow VARCHAR(255),
  abortable BOOLEAN,
  continuable BOOLEAN,
  started ${ts},
  completed ${ts},
  time_in_queue BIGINT,
  max_attempts INTEGER NOT NULL,
  failed_attempts INTEGER NOT NULL,
  execution_host VARCHAR(255),
  retry_strategy INTEGER,
  PRIMARY KEY (id),
  CONSTRAINT FK_oc_workflow_operation_workflow FOREIGN KEY (workflow_id) REFERENCES oc_workflow (id)
);
CREATE INDEX IX_oc_workflow_operation_workflow_id ON oc_workflow_operation (workflow_id);

CREATE TABLE oc_workflow_operation_configuration (
  workflow_operation_id BIGINT NOT NULL,
  configuration_key VARCHAR(255) NOT NULL,
  configuration_value ${text_long},
  PRIMARY KEY (workflow_operation_id, configuration_key),
  CONSTRAINT FK_oc_workflow_operation_configuration_operation FOREIGN KEY (workflow_operation_id)
    REFERENCES oc_workflow_operation (id)
);
CREATE INDEX IX_oc_workflow_operation_configuration_workflow_operation_id
  ON oc_workflow_operation_configuration (workflow_operation_id);
