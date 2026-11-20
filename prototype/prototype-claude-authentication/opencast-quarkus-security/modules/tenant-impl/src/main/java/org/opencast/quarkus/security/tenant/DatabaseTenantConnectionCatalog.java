package org.opencast.quarkus.security.tenant;

import io.quarkiverse.multitenancy.http.runtime.validation.TenantIdValidator;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.jboss.logging.Logger;
import org.opencast.quarkus.security.tenant.api.TenantConnectionCatalog;
import org.opencast.quarkus.security.tenant.api.TenantDatabase;
import org.opencast.quarkus.security.tenant.master.TenantEntity;
import org.opencast.quarkus.security.tenant.master.TenantMaster;
import org.opencast.quarkus.security.tenant.master.TenantRepository;

/**
 * {@link TenantConnectionCatalog} backed by the {@code tenant} table of the central tenant master
 * database, read through {@link TenantRepository} (persistence unit
 * {@value TenantMaster#PERSISTENCE_UNIT}, datasource {@value #MASTER_DATASOURCE}).
 *
 * <p>
 * All enabled tenants are kept in memory and reloaded every
 * {@code opencast.tenant.catalog.refresh-interval} (default 10s), so a tenant added to the table
 * is usable without a restart, and a disabled or deleted tenant is rejected from then on.
 * {@link #find(String)} only reads the in-memory copy. That matters because it is called from
 * {@link PreAuthenticationTenantFilter} on the Vert.x event loop, which must not block on JDBC.
 *
 * <p>
 * The first load happens at startup and fails the boot if the master database is unreachable.
 * Later reload failures are logged and the previous tenant list stays in use. Rows with an id
 * that violates the tenant-id policy (or is reserved, like {@code __bootstrap}) or with invalid
 * connection data are skipped with a warning.
 */
@ApplicationScoped
public class DatabaseTenantConnectionCatalog implements TenantConnectionCatalog {

    /** Name of the Quarkus datasource pointing at the central tenant master database. */
    public static final String MASTER_DATASOURCE = TenantMaster.DATASOURCE;

    private static final Logger LOG = Logger.getLogger(DatabaseTenantConnectionCatalog.class);

    private final TenantRepository tenantRepository;
    private final TenantIdValidator tenantIdValidator;
    private final AtomicReference<Map<String, TenantDatabase>> tenants = new AtomicReference<>(Map.of());

    public DatabaseTenantConnectionCatalog(TenantRepository tenantRepository, TenantIdValidator tenantIdValidator) {
        this.tenantRepository = tenantRepository;
        this.tenantIdValidator = tenantIdValidator;
    }

    @Override
    public Optional<TenantDatabase> find(String tenantId) {
        return Optional.ofNullable(tenants.get().get(tenantId));
    }

    @Override
    public Set<String> tenantIds() {
        return tenants.get().keySet();
    }

    @Override
    public synchronized void refresh() {
        Map<String, TenantDatabase> loaded = load();
        Map<String, TenantDatabase> previous = tenants.getAndSet(loaded);
        if (!previous.keySet().equals(loaded.keySet())) {
            LOG.infov("Tenant catalog now contains {0}", loaded.keySet());
        }
    }

    void loadOnStartup(@Observes StartupEvent event) {
        refresh();
    }

    @Scheduled(every = "${opencast.tenant.catalog.refresh-interval:10s}",
            concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void scheduledRefresh() {
        try {
            refresh();
        } catch (RuntimeException e) {
            LOG.warn("Reloading the tenant catalog failed; keeping the previous tenant list", e);
        }
    }

    private Map<String, TenantDatabase> load() {
        List<TenantEntity> rows;
        try {
            rows = QuarkusTransaction.requiringNew().call(() -> tenantRepository.findByEnabled(true));
        } catch (RuntimeException e) {
            throw new IllegalStateException("Unable to read tenants from the tenant master database", e);
        }
        Map<String, TenantDatabase> result = new HashMap<>();
        for (TenantEntity row : rows) {
            Optional<String> invalidId = tenantIdValidator.validate(row.id);
            if (invalidId.isPresent()) {
                LOG.warnf("Ignoring tenant row with invalid id: %s", invalidId.get());
                continue;
            }
            try {
                result.put(row.id, new TenantDatabaseEntry(row.jdbcUrl, row.username, row.password,
                        row.minPoolSize, row.maxPoolSize));
            } catch (IllegalArgumentException | NullPointerException e) {
                LOG.warnf("Ignoring tenant '%s' with invalid connection data: %s", row.id, e.getMessage());
            }
        }
        return Map.copyOf(result);
    }
}
