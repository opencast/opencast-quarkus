package org.opencast.quarkus.security.tenant;

import io.agroal.api.AgroalDataSource;
import io.agroal.api.configuration.supplier.AgroalDataSourceConfigurationSupplier;
import io.agroal.api.security.NamePrincipal;
import io.agroal.api.security.SimplePassword;
import io.agroal.narayana.NarayanaTransactionIntegration;
import io.quarkiverse.multitenancy.core.runtime.context.ReservedTenantIds;
import io.quarkus.agroal.DataSource;
import io.quarkus.hibernate.orm.PersistenceUnitExtension;
import io.quarkus.hibernate.orm.runtime.customized.QuarkusConnectionProvider;
import io.quarkus.hibernate.orm.runtime.tenant.TenantConnectionResolver;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.TransactionManager;
import jakarta.transaction.TransactionSynchronizationRegistry;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.hibernate.engine.jdbc.connections.spi.ConnectionProvider;
import org.jboss.logging.Logger;
import org.opencast.quarkus.security.tenant.api.TenantConnectionCatalog;
import org.opencast.quarkus.security.tenant.api.TenantDatabase;

/**
 * Programmatic Hibernate ORM connection resolver for
 * {@code quarkus.hibernate-orm.multitenant=DATABASE}, following the quarkus-multitenancy demo.
 *
 * <p>
 * The tenant id comes from the quarkus-multitenancy {@code TenantContext} (via the ORM module's
 * {@code OrmTenantResolverAdapter}). On first use of a tenant, its connection details are read
 * from the {@link TenantConnectionCatalog} (the central tenant master database) and an Agroal pool
 * joined to the Narayana transaction manager is created. Hibernate's startup tenant,
 * {@code __bootstrap}, is served by the tenant master datasource, which is the persistence unit's
 * datasource and the only Quarkus-managed one.
 *
 * <p>
 * Lifecycle boundary: Hibernate caches the provider it gets per tenant, and so does this class.
 * Changing a tenant's connection data after first use has no effect until restart; disabling or
 * deleting a tenant makes {@link OrganizationResolver} reject its requests but does not close its
 * pool. Pools created here are not covered by the Quarkus datasource health checks or metrics.
 */
@ApplicationScoped
@PersistenceUnitExtension
public class ProgrammaticTenantConnectionResolver implements TenantConnectionResolver {

    private static final Logger LOG = Logger.getLogger(ProgrammaticTenantConnectionResolver.class);

    private final TenantConnectionCatalog catalog;
    private final ConnectionProvider bootstrapProvider;
    private final NarayanaTransactionIntegration transactionIntegration;
    private final Duration acquisitionTimeout;
    private final Duration maxLifetime;
    private final Map<String, ManagedProvider> providers = new ConcurrentHashMap<>();

    public ProgrammaticTenantConnectionResolver(TenantConnectionCatalog catalog,
            @DataSource(DatabaseTenantConnectionCatalog.MASTER_DATASOURCE) AgroalDataSource masterDataSource,
            TransactionManager transactionManager,
            TransactionSynchronizationRegistry transactionSynchronizationRegistry,
            @ConfigProperty(name = "opencast.tenant.pool.acquisition-timeout", defaultValue = "30S") Duration acquisitionTimeout,
            @ConfigProperty(name = "opencast.tenant.pool.max-lifetime", defaultValue = "5M") Duration maxLifetime) {
        this.catalog = catalog;
        this.bootstrapProvider = new QuarkusConnectionProvider(masterDataSource);
        this.transactionIntegration = new NarayanaTransactionIntegration(
                transactionManager, transactionSynchronizationRegistry);
        this.acquisitionTimeout = acquisitionTimeout;
        this.maxLifetime = maxLifetime;
    }

    @Override
    public ConnectionProvider resolve(String tenantId) {
        if (ReservedTenantIds.ORM_BOOTSTRAP.equals(tenantId)) {
            return bootstrapProvider;
        }
        return providers.computeIfAbsent(tenantId, this::createProvider).connectionProvider();
    }

    @PreDestroy
    void closeTenantPools() {
        providers.forEach((tenantId, provider) -> {
            LOG.debugv("Closing connection pool for tenant {0}", tenantId);
            provider.dataSource().close();
        });
        providers.clear();
    }

    private ManagedProvider createProvider(String tenantId) {
        TenantDatabase database = catalog.find(tenantId)
                .orElseThrow(() -> new UnknownTenantException(tenantId));
        try {
            AgroalDataSource dataSource = AgroalDataSource.from(new AgroalDataSourceConfigurationSupplier()
                    .connectionPoolConfiguration(pool -> pool
                            .initialSize(database.minPoolSize())
                            .minSize(database.minPoolSize())
                            .maxSize(database.maxPoolSize())
                            .acquisitionTimeout(acquisitionTimeout)
                            .maxLifetime(maxLifetime)
                            .transactionIntegration(transactionIntegration)
                            .connectionFactoryConfiguration(connection -> {
                                connection.jdbcUrl(database.jdbcUrl())
                                        .principal(new NamePrincipal(database.username()));
                                return database.password() == null
                                        ? connection
                                        : connection.credential(new SimplePassword(database.password()));
                            })));
            LOG.infov("Created connection pool for tenant {0}", tenantId);
            return new ManagedProvider(new QuarkusConnectionProvider(dataSource), dataSource);
        } catch (SQLException e) {
            // Do not include the JDBC URL: it may contain credentials.
            throw new IllegalStateException("Unable to create connection pool for tenant " + tenantId, e);
        }
    }

    private record ManagedProvider(ConnectionProvider connectionProvider, AgroalDataSource dataSource) {
    }
}
