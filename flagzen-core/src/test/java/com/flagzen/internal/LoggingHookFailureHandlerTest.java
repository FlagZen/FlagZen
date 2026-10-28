package com.flagzen.internal;

import com.flagzen.spi.DispatchEvent;
import com.flagzen.spi.DispatchHook;
import com.flagzen.spi.DispatchOutcome;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for the default hook-failure sink: WARNING-level System.Logger
 * output on the {@code com.flagzen.hooks} logger carrying the hook's class,
 * the exception, and the dispatched feature key (ADR-027 D7).
 *
 * <p>Captured through java.util.logging: with no other System.Logger provider on
 * the core test classpath, the JDK default LoggerFinder bridges to JUL.
 */
class LoggingHookFailureHandlerTest {

    private final Logger julLogger = Logger.getLogger("com.flagzen.hooks");
    private final List<LogRecord> capturedRecords = new ArrayList<>();
    private final Handler capturingHandler = new Handler() {
        @Override
        public void publish(LogRecord record) {
            capturedRecords.add(record);
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    };
    private boolean previousUseParentHandlers;

    @BeforeEach
    void captureJulOutput() {
        previousUseParentHandlers = julLogger.getUseParentHandlers();
        julLogger.setUseParentHandlers(false);
        julLogger.addHandler(capturingHandler);
    }

    @AfterEach
    void releaseJulOutput() {
        julLogger.removeHandler(capturingHandler);
        julLogger.setUseParentHandlers(previousUseParentHandlers);
    }

    @Test
    void logsHookClassAndExceptionAtWarningOnTheFlagzenHooksLogger() {
        DispatchHook failingHook = event -> {
        };
        DispatchEvent event =
                new DispatchEvent("checkout-flow", DispatchOutcome.RESOLVED, "STREAMLINED", "STREAMLINED");
        NullPointerException failure = new NullPointerException("event sink is null");

        LoggingHookFailureHandler.INSTANCE.onHookFailure(failingHook, event, failure);

        assertThat(capturedRecords).hasSize(1);
        LogRecord record = capturedRecords.get(0);
        assertThat(record.getLevel()).isEqualTo(Level.WARNING);
        assertThat(record.getMessage())
                .contains("flagzen hook failure")
                .contains(failingHook.getClass().getName())
                .contains("NullPointerException")
                .contains("checkout-flow");
        assertThat(record.getThrown()).isSameAs(failure);
    }
}
