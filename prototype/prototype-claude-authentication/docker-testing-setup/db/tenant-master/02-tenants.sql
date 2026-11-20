-- The three test tenants from compose.yaml, reachable from the host via their published ports.
INSERT INTO tenant (id, jdbc_url, username, password) VALUES
    ('tenantA', 'jdbc:postgresql://localhost:5433/tenantA', 'tenantA', 'tenantA'),
    ('tenantB', 'jdbc:postgresql://localhost:5434/tenantB', 'tenantB', 'tenantB'),
    ('tenantC', 'jdbc:postgresql://localhost:5435/tenantC', 'tenantC', 'tenantC');
