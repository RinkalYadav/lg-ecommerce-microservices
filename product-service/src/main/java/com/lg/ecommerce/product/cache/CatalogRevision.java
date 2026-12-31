package com.lg.ecommerce.product.cache;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.UUID;

@Component
public class CatalogRevision implements ApplicationRunner {
    private final JdbcTemplate jdbc;
    private final MeterRegistry meters;

    public CatalogRevision(JdbcTemplate jdbc, MeterRegistry meters) {
        this.jdbc = jdbc;
        this.meters = meters;
    }

    // Hibernate creates this metadata table before the runner executes.
    @Override
    public void run(ApplicationArguments args) {
        try {
            jdbc.update("INSERT INTO catalog_cache_revision (id, revision) " +
                    "SELECT 1, ? WHERE NOT EXISTS (SELECT 1 FROM catalog_cache_revision WHERE id = 1)",
                    UUID.randomUUID().toString());
        } catch (DuplicateKeyException concurrentStartup) {
            // Another instance inserted the singleton first; verify it below.
        }
        current();
    }

    public String current() {
        meters.counter("product.cache.revision.reads").increment();
        return jdbc.queryForObject("SELECT revision FROM catalog_cache_revision WHERE id = 1", String.class);
    }

    // Same MySQL transaction as the product/category write. Rollback restores the old revision.
    @Transactional(propagation = Propagation.MANDATORY)
    public void changed() {
        if (jdbc.update("UPDATE catalog_cache_revision SET revision = ? WHERE id = 1",
                UUID.randomUUID().toString()) != 1) {
            throw new IllegalStateException("Catalog cache revision is missing");
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                meters.counter("product.cache.invalidations").increment();
            }
        });
    }
}
