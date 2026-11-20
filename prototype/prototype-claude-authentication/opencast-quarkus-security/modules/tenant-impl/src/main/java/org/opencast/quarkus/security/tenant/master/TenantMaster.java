package org.opencast.quarkus.security.tenant.master;

/** Names of the central tenant master database in the Quarkus configuration. */
public final class TenantMaster {

    /** Quarkus datasource pointing at the tenant master database. */
    public static final String DATASOURCE = "tenant-master";

    /**
     * Hibernate persistence unit holding {@link TenantEntity}. Not multitenant; uses
     * {@link #DATASOURCE}.
     */
    public static final String PERSISTENCE_UNIT = "tenant-master";

    private TenantMaster() {
    }
}
