-- Central tenant master database: one row per tenant.
-- Read by TenantConnectionCatalog (modules/tenant) every opencast.tenant.catalog.refresh-interval.
CREATE TABLE tenant (
    -- Tenant id = value of the Organization-Id request header. Must match
    -- quarkus.multi-tenant.http.tenant-id.pattern ([A-Za-z0-9_-]+, max. 64 characters).
    id            VARCHAR(64)   PRIMARY KEY,
    jdbc_url      VARCHAR(1024) NOT NULL,
    username      VARCHAR(128)  NOT NULL,
    -- Plain text for now. NULL if the database needs no password.
    password      VARCHAR(256),
    -- Disabled tenants are rejected with HTTP 401.
    enabled       BOOLEAN       NOT NULL DEFAULT TRUE,
    min_pool_size INTEGER       NOT NULL DEFAULT 0  CHECK (min_pool_size >= 0),
    max_pool_size INTEGER       NOT NULL DEFAULT 10 CHECK (max_pool_size >= 1),
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT tenant_id_format CHECK (id ~ '^[A-Za-z0-9_-]{1,64}$' AND id <> '__bootstrap'),
    CONSTRAINT tenant_pool_sizes CHECK (min_pool_size <= max_pool_size)
);
