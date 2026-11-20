-- H2 stand-in for the PostgreSQL tenant master database (docker-testing-setup/db/tenant-master/ next to the project).
-- Runs on every new connection (H2 INIT), so everything is idempotent.
CREATE TABLE IF NOT EXISTS tenant (
    id            VARCHAR(64)   PRIMARY KEY,
    jdbc_url      VARCHAR(1024) NOT NULL,
    username      VARCHAR(128)  NOT NULL,
    password      VARCHAR(256),
    enabled       BOOLEAN       DEFAULT TRUE NOT NULL,
    min_pool_size INT           DEFAULT 0 NOT NULL,
    max_pool_size INT           DEFAULT 10 NOT NULL
);

MERGE INTO tenant (id, jdbc_url, username) KEY (id) VALUES
    ('tenant1', 'jdbc:h2:mem:tenant1;DB_CLOSE_DELAY=-1;INIT=RUNSCRIPT FROM ''classpath:h2/tenant1.sql''', 'sa'),
    ('tenant2', 'jdbc:h2:mem:tenant2;DB_CLOSE_DELAY=-1;INIT=RUNSCRIPT FROM ''classpath:h2/tenant2.sql''', 'sa');
