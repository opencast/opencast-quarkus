package org.opencast.quarkus.security.tenant.testdata;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Test entity whose table exists in every tenant database with tenant-specific content. Lives in its
 * own package because the default persistence unit is configured by package, and the package
 * {@code org.opencast.quarkus.security.tenant} would also include the {@code tenant.master} package
 * of the tenant-master persistence unit.
 */
@Entity
@Table(name = "tenant_record")
public class TenantRecord {

    @Id
    public Long id;

    public String label;
}
