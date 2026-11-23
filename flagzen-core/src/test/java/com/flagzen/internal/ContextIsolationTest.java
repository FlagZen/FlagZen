package com.flagzen.internal;

import com.flagzen.EvaluationContext;
import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagContext;
import com.flagzen.acceptance.fixtures.CheckoutFlow;
import com.flagzen.spi.ContextAccessor;
import com.flagzen.spi.FlagProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regression tests for the context leak fixed in 2.0.0: {@code resolve(...)} must never
 * write {@link FlagContext}, an explicit context binds to the returned proxy, and the
 * accessor and default context are consulted at dispatch time on the dispatching thread.
 *
 * <p>Each test records the targeting key the provider saw per dispatch
 * ({@value #NO_CONTEXT} when the proxy made a contextless lookup).
 */
class ContextIsolationTest {

    private static final String NO_CONTEXT = "<none>";

    private final List<String> seen = new CopyOnWriteArrayList<>();
    private final FlagProvider provider = recordingProvider(seen);

    /**
     * Every test scopes context with {@link FlagContext#run}, never the deprecated
     * {@code set}/{@code clear}, so nothing may be left on the thread to clean up.
     */
    @AfterEach
    void noContextIsLeftOnTheThread() {
        assertThat(FlagContext.current()).isNull();
    }

    @Test
    void boundProxiesForTwoContextsCoexist() {
        FeatureDispatcher dispatcher = new DefaultFeatureDispatcher(provider);

        CheckoutFlow alice = dispatcher.resolve(CheckoutFlow.class, ctx("alice"));
        CheckoutFlow bob = dispatcher.resolve(CheckoutFlow.class, ctx("bob"));
        alice.execute();
        bob.execute();
        alice.execute();

        assertThat(seen).containsExactly("alice", "bob", "alice");
    }

    @Test
    void resolveWithExplicitContextNeverWritesTheThreadContext() {
        FeatureDispatcher dispatcher = dispatcherWithAccessorAndDefaultContext();

        dispatcher.resolve(CheckoutFlow.class, ctx("alice"));

        assertThat(FlagContext.current()).isNull();
    }

    @Test
    void resolveWithoutContextNeverWritesTheThreadContext() {
        FeatureDispatcher dispatcher = dispatcherWithAccessorAndDefaultContext();

        dispatcher.resolve(CheckoutFlow.class);

        assertThat(FlagContext.current()).isNull();
    }

    @Test
    void resolveWithNullContextNeverWritesTheThreadContext() {
        FeatureDispatcher dispatcher = dispatcherWithAccessorAndDefaultContext();

        dispatcher.resolve(CheckoutFlow.class, null);

        assertThat(FlagContext.current()).isNull();
    }

    @Test
    void explicitContextDoesNotLeakIntoTheNextTaskOnAPooledThread() throws Exception {
        FeatureDispatcher dispatcher = new DefaultFeatureDispatcher(provider);
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            pool.submit(() -> dispatcher.resolve(CheckoutFlow.class, ctx("request-1-user")).execute()).get();
            pool.submit(() -> dispatcher.resolve(CheckoutFlow.class).execute()).get();
            Object leftover = pool.submit(FlagContext::current).get();

            assertThat(seen).containsExactly("request-1-user", NO_CONTEXT);
            assertThat(leftover).isNull();
        } finally {
            pool.shutdownNow();
            pool.awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    @Test
    void nestedResolveInsideAScopedBlockKeepsTheScopedContext() {
        FeatureDispatcher dispatcher = new DefaultFeatureDispatcher(provider);
        EvaluationContext vip = ctx("vip");

        FlagContext.run(vip, () -> {
            CheckoutFlow scoped = dispatcher.resolve(CheckoutFlow.class);
            scoped.execute();
            dispatcher.resolve(CheckoutFlow.class, ctx("other")).execute();
            scoped.execute();
            dispatcher.resolve(CheckoutFlow.class, null).execute();
            scoped.execute();
            assertThat(FlagContext.current()).isSameAs(vip);
        });

        assertThat(seen).containsExactly("vip", "other", "vip", "vip", "vip");
    }

    @Test
    void defaultContextAppliesOnAThreadOtherThanTheResolvingOne() throws Exception {
        FeatureDispatcher dispatcher = new DefaultFeatureDispatcher(provider, ctx("default-user"));
        CheckoutFlow proxy = dispatcher.resolve(CheckoutFlow.class);

        runOnOtherThread(proxy::execute);

        assertThat(seen).containsExactly("default-user");
    }

    @Test
    void accessorIsConsultedOnTheDispatchingThreadAtCallTime() throws Exception {
        ThreadLocal<String> requestUser = new ThreadLocal<>();
        ContextAccessor accessor = new ContextAccessor() {
            @Override
            public Optional<EvaluationContext> getContext() {
                return Optional.ofNullable(requestUser.get()).map(ContextIsolationTest::ctx);
            }

            @Override
            public int priority() {
                return 0;
            }
        };
        FeatureDispatcher dispatcher = new DefaultFeatureDispatcher(provider, accessor);
        // Resolved once, as a Spring singleton is, before any request exists.
        CheckoutFlow proxy = dispatcher.resolve(CheckoutFlow.class);

        runOnOtherThread(() -> {
            requestUser.set("worker-user");
            proxy.execute();
        });
        requestUser.set("main-user");
        proxy.execute();
        requestUser.set("next-user");
        proxy.execute();
        requestUser.remove();

        assertThat(seen).containsExactly("worker-user", "main-user", "next-user");
    }

    @Test
    void boundContextBeatsAccessorAndScopedContextOnEveryCall() {
        ContextAccessor accessor = fixedAccessor("accessor-user");
        FeatureDispatcher dispatcher = new DefaultFeatureDispatcher(provider, ctx("default-user"), accessor);
        CheckoutFlow bound = dispatcher.resolve(CheckoutFlow.class, ctx("explicit-user"));

        bound.execute();
        FlagContext.run(ctx("scoped-user"), bound::execute);

        assertThat(seen).containsExactly("explicit-user", "explicit-user");
    }

    @Test
    void nullExplicitContextDispatchesLikeResolveWithoutContext() {
        FeatureDispatcher dispatcher = new DefaultFeatureDispatcher(provider, ctx("default-user"));

        CheckoutFlow viaNull = dispatcher.resolve(CheckoutFlow.class, null);
        viaNull.execute();
        FlagContext.run(ctx("scoped-user"), viaNull::execute);

        assertThat(seen).containsExactly("default-user", "scoped-user");
    }

    @Test
    void nullExplicitContextResolvesTheSameProxyAsResolveWithoutContext() {
        FeatureDispatcher dispatcher = new DefaultFeatureDispatcher(provider, ctx("default-user"));

        CheckoutFlow viaNull = dispatcher.resolve(CheckoutFlow.class, null);

        assertThat(viaNull).isSameAs(dispatcher.resolve(CheckoutFlow.class));
    }

    // --- Helpers ---

    private FeatureDispatcher dispatcherWithAccessorAndDefaultContext() {
        return new DefaultFeatureDispatcher(provider, ctx("default-user"), fixedAccessor("accessor-user"));
    }

    private static void runOnOtherThread(Runnable task) throws InterruptedException {
        Thread thread = new Thread(task);
        thread.start();
        thread.join();
    }

    private static EvaluationContext ctx(String targetingKey) {
        return EvaluationContext.builder().targetingKey(targetingKey).build();
    }

    private static ContextAccessor fixedAccessor(String targetingKey) {
        return new ContextAccessor() {
            @Override
            public Optional<EvaluationContext> getContext() {
                return Optional.of(ctx(targetingKey));
            }

            @Override
            public int priority() {
                return 0;
            }
        };
    }

    private static FlagProvider recordingProvider(List<String> seen) {
        return new FlagProvider() {
            @Override
            public Optional<String> getString(String key) {
                seen.add(NO_CONTEXT);
                return Optional.of("CLASSIC");
            }

            @Override
            public Optional<String> getString(String key, EvaluationContext context) {
                seen.add(context.targetingKey());
                return Optional.of("CLASSIC");
            }
        };
    }
}
