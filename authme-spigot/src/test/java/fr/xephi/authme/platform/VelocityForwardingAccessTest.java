package fr.xephi.authme.platform;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

class VelocityForwardingAccessTest {

    @Test
    void resolvesReflectionOnlyOnceAcrossChecks() {
        CountingLoader loader = new CountingLoader();
        VelocityForwardingAccess access =
            new VelocityForwardingAccess(loader, ProxyConfig.class.getName());

        assertThat(access.check(), is(true));
        assertThat(access.check(), is(true));
        assertThat(loader.loads, is(1));
    }

    @Test
    void failingProbeIsCachedAndWarnedOnce() {
        ClassLoader failing = new ClassLoader(null) {
            @Override
            public Class<?> loadClass(String name) throws ClassNotFoundException {
                throw new ClassNotFoundException(name);
            }
        };
        Logger logger = Logger.getLogger(VelocityForwardingAccess.class.getName());
        CapturingHandler handler = new CapturingHandler();
        logger.addHandler(handler);
        try {
            VelocityForwardingAccess access = new VelocityForwardingAccess(failing);
            assertThat(access.check(), is(false));
            assertThat(access.check(), is(false));
            assertThat(handler.records.size(), is(1));
        } finally {
            logger.removeHandler(handler);
        }
    }

    /** Mirrors the shape of Paper's GlobalConfiguration.proxies.velocity.enabled chain. */
    public static final class ProxyConfig {
        private static final ProxyConfig INSTANCE = new ProxyConfig();
        public final Proxies proxies = new Proxies();

        public static ProxyConfig get() {
            return INSTANCE;
        }
    }

    public static final class Proxies {
        public final Velocity velocity = new Velocity();
    }

    public static final class Velocity {
        public boolean enabled = true;
    }

    private static final class CountingLoader extends ClassLoader {
        private int loads;

        CountingLoader() {
            super(VelocityForwardingAccessTest.class.getClassLoader());
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (ProxyConfig.class.getName().equals(name)) {
                loads++;
            }
            return super.loadClass(name, resolve);
        }
    }

    private static final class CapturingHandler extends Handler {
        private final List<LogRecord> records = new ArrayList<>();

        @Override
        public void publish(LogRecord record) {
            records.add(record);
        }

        @Override
        public void flush() {
            // Capture only; nothing to flush.
        }

        @Override
        public void close() {
            // Capture only; nothing to close.
        }
    }
}
