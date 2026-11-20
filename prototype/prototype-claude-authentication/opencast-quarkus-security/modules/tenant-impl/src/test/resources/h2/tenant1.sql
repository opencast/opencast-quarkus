CREATE TABLE IF NOT EXISTS tenant_record (id BIGINT PRIMARY KEY, label VARCHAR(64));
MERGE INTO tenant_record KEY (id) VALUES (1, 'tenant1');
