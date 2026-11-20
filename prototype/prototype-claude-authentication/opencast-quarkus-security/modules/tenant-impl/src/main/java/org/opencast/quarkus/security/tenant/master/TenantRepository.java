package org.opencast.quarkus.security.tenant.master;

import jakarta.data.repository.Find;
import jakarta.data.repository.Repository;
import java.util.List;

/**
 * Jakarta Data repository for the {@code tenant} table of the tenant master database.
 *
 * <p>
 * The implementation ({@code TenantRepository_}) is generated at compile time by Hibernate's
 * annotation processor, which also checks the queries against {@link TenantEntity}; there is no
 * query string. {@code dataStore} binds it to the persistence unit {@value TenantMaster#PERSISTENCE_UNIT}.
 */
@Repository(dataStore = TenantMaster.PERSISTENCE_UNIT)
public interface TenantRepository {

    /** All tenants whose {@code enabled} flag has the given value. */
    @Find
    List<TenantEntity> findByEnabled(boolean enabled);
}
