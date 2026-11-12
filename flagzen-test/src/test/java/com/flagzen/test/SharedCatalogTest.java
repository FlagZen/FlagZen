package com.flagzen.test;

import com.flagzen.FlagZenException;
import com.flagzen.internal.FeatureCatalog;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The catalog is loaded once and shared by every test context, so its startup completeness
 * warnings are logged once per test JVM instead of once per test.
 */
class SharedCatalogTest {

    @Test
    void loadsTheCatalogOnceForAllCallers() {
        AtomicInteger loads = new AtomicInteger();
        SharedCatalog shared = new SharedCatalog(() -> {
            loads.incrementAndGet();
            return FeatureCatalog.load();
        });

        FeatureCatalog first = shared.get();
        FeatureCatalog second = shared.get();

        assertThat(second).isSameAs(first);
        assertThat(loads).hasValue(1);
    }

    @Test
    void retriesAfterAFailedLoad() {
        AtomicInteger loads = new AtomicInteger();
        Supplier<FeatureCatalog> failsOnce = () -> {
            if (loads.incrementAndGet() == 1) {
                throw new FlagZenException("catalog refused");
            }
            return FeatureCatalog.load();
        };
        SharedCatalog shared = new SharedCatalog(failsOnce);

        assertThatThrownBy(shared::get).isInstanceOf(FlagZenException.class).hasMessage("catalog refused");
        assertThat(shared.get()).isNotNull();
        assertThat(loads).hasValue(2);
    }

    @Test
    void testContextsShareTheProcessWideCatalog() {
        assertThat(TestFlagContext.create().catalog()).isSameAs(TestFlagContext.create().catalog());
    }
}
