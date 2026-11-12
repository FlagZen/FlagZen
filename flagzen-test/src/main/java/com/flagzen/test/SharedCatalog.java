package com.flagzen.test;

import com.flagzen.internal.FeatureCatalog;

import java.util.function.Supplier;

/**
 * The feature catalog shared by every {@link TestFlagContext} in the JVM.
 *
 * <p>Loading the catalog walks {@code ServiceLoader} and logs its completeness warnings.
 * Without sharing, every test would build its own dispatcher, load the catalog again and
 * repeat those warnings. The catalog is immutable, so one instance serves all contexts.
 *
 * <p>The load happens on first use, outside any class initializer, so a catalog refusal
 * reaches the test as the {@code FlagZenException} it is rather than as an
 * {@code ExceptionInInitializerError}, and a later call retries. Two threads racing the
 * first call may both load; the results are equal and one of them is kept.
 */
final class SharedCatalog {

    static final SharedCatalog INSTANCE = new SharedCatalog(FeatureCatalog::load);

    private final Supplier<FeatureCatalog> loader;
    private volatile FeatureCatalog catalog;

    SharedCatalog(Supplier<FeatureCatalog> loader) {
        this.loader = loader;
    }

    FeatureCatalog get() {
        FeatureCatalog loaded = catalog;
        if (loaded == null) {
            loaded = loader.get();
            catalog = loaded;
        }
        return loaded;
    }
}
