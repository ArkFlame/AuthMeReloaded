package fr.xephi.authme.platform;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/**
 * Class loader simulating a server that lacks some classes. Names starting with a hidden prefix are not found.
 * The platform adapters and {@code Utils} are defined from their bytes here (child-first), so that the
 * {@code Utils.isClassLoaded} checks behind {@code getCompatibilityError()} see the simulated server. Everything
 * else is delegated to the test class loader.
 */
final class SimulatedServerClassLoader extends ClassLoader {

    private static final String PLATFORM_PACKAGE = "fr.xephi.authme.platform.";
    private static final String UTILS_CLASS = "fr.xephi.authme.util.Utils";

    private final List<String> hiddenPrefixes;

    SimulatedServerClassLoader(List<String> hiddenPrefixes) {
        super(SimulatedServerClassLoader.class.getClassLoader());
        this.hiddenPrefixes = hiddenPrefixes;
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        synchronized (getClassLoadingLock(name)) {
            if (isHidden(name)) {
                throw new ClassNotFoundException(name + " is not available on the simulated server");
            }
            if (!name.startsWith(PLATFORM_PACKAGE) && !UTILS_CLASS.equals(name)) {
                return super.loadClass(name, resolve);
            }
            Class<?> clazz = findLoadedClass(name);
            if (clazz == null) {
                clazz = defineFromParentBytes(name);
            }
            if (resolve) {
                resolveClass(clazz);
            }
            return clazz;
        }
    }

    private boolean isHidden(String name) {
        for (String prefix : hiddenPrefixes) {
            if (name.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private Class<?> defineFromParentBytes(String name) throws ClassNotFoundException {
        try (InputStream in = getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
            if (in == null) {
                throw new ClassNotFoundException(name);
            }
            byte[] bytes = in.readAllBytes();
            return defineClass(name, bytes, 0, bytes.length);
        } catch (IOException e) {
            throw new ClassNotFoundException(name, e);
        }
    }
}
