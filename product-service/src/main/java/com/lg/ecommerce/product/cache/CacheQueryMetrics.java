package com.lg.ecommerce.product.cache;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.ApplicationArguments;
import org.springframework.stereotype.Component;

/** Optional Hibernate SQL count for the local benchmark; JDBC generation reads are separate. */
@Component
public class CacheQueryMetrics implements ApplicationRunner {
    private final EntityManagerFactory emf;
    private final MeterRegistry meters;
    public CacheQueryMetrics(EntityManagerFactory emf, MeterRegistry meters) {
        this.emf = emf;
        this.meters = meters;
    }
    @Override public void run(ApplicationArguments args) {
        var statistics = emf.unwrap(SessionFactory.class).getStatistics();
        if (statistics.isStatisticsEnabled()) {
            Gauge.builder("product.cache.hibernate.statements", statistics, s -> s.getPrepareStatementCount())
                    .description("Hibernate prepared statements since application startup; excludes direct JDBC revision lookup")
                    .register(meters);
        }
    }
}
