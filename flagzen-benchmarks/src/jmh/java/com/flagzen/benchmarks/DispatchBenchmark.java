package com.flagzen.benchmarks;

import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.benchmarks.fixtures.CheckoutFlow;
import com.flagzen.benchmarks.fixtures.RetryPolicy;
import com.flagzen.internal.InMemoryFlagProvider;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;
import org.openjdk.jmh.infra.Blackhole;

import java.util.concurrent.TimeUnit;

/**
 * v1.1.x dispatch hot-path baseline (ADR-030, KPI-2 guardrail).
 *
 * <p>Measures the public-API dispatch path: a dispatcher built via
 * {@code FlagZen.dispatcher(c -> c.provider(inMemoryProvider))}, generated
 * proxies produced by the FlagZen annotation processor at compile time.</p>
 *
 * <ul>
 *   <li>{@code stringMapDispatch} -- proxy method call, STRING exact-match
 *       (map-based) dispatch: checkout-flow serving STREAMLINED</li>
 *   <li>{@code conditionOrderedIntDispatch} -- proxy method call, INT ordered
 *       dispatch walking past an exact-match variant to a
 *       {@code @Condition}-guarded variant</li>
 *   <li>{@code dispatcherResolve} -- {@code FeatureDispatcher.resolve()} cost
 *       (proxy acquisition, not the per-call dispatch)</li>
 * </ul>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Fork(2)
@Warmup(iterations = 5, time = 1)
@Measurement(iterations = 5, time = 1)
@State(Scope.Benchmark)
public class DispatchBenchmark {

    private FeatureDispatcher dispatcher;
    private CheckoutFlow checkoutFlow;
    private RetryPolicy retryPolicy;

    @Setup
    public void setUp() {
        InMemoryFlagProvider provider = new InMemoryFlagProvider();
        provider.set("checkout-flow", "STREAMLINED");
        provider.set("max-retries", "10");
        dispatcher = FlagZen.dispatcher(c -> c.provider(provider));
        checkoutFlow = dispatcher.resolve(CheckoutFlow.class);
        retryPolicy = dispatcher.resolve(RetryPolicy.class);
    }

    @Benchmark
    public void stringMapDispatch(Blackhole blackhole) {
        blackhole.consume(checkoutFlow.execute());
    }

    @Benchmark
    public void conditionOrderedIntDispatch(Blackhole blackhole) {
        blackhole.consume(retryPolicy.maxRetries());
    }

    @Benchmark
    public void dispatcherResolve(Blackhole blackhole) {
        blackhole.consume(dispatcher.resolve(CheckoutFlow.class));
    }
}
