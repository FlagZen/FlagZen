package com.flagzen.spi;

/**
 * The kind of outcome a single flag dispatch produced, as observed by {@link DispatchHook}s.
 *
 * <p>Maps 1:1 to the exit paths of a generated proxy's variant resolution.
 *
 * <p><strong>Extension policy:</strong> this enum may gain constants in minor releases.
 * Hook implementations must tolerate outcome kinds unknown at their compile time.
 */
public enum DispatchOutcome {

    /**
     * Flag value present and a variant matched; the matched variant was created and served.
     * Emitted only once the variant instance exists: a variant whose constructor throws
     * propagates that exception and emits no event.
     */
    RESOLVED,

    /**
     * The default variant was served because the flag value was missing or unmatched.
     * Emitted only once the default instance exists: a default whose constructor throws
     * propagates that exception and emits no event.
     */
    DEFAULT_VARIANT,

    /** {@code FallbackStrategy.NOOP} null-object behavior was served. */
    NOOP_FALLBACK,

    /** Flag value present but no variant matched; an exception was thrown. */
    UNMATCHED_VALUE,

    /** No flag value was found; an exception was thrown. */
    FLAG_MISSING
}
