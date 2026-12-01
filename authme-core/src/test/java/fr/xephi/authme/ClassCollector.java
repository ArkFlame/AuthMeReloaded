package fr.xephi.authme;

import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Collects available classes by walking through a source directory.
 * <p>
 * This is a naive, zero dependency collector that walks through a file directory
 * and loads classes from the class loader based on the .java files it encounters.
 * The result of a scan is cached for the lifetime of the JVM: many consistency tests
 * scan overlapping folders, so repeating the filesystem walk and the class loading
 * for every test would be needlessly slow.
 */
public class ClassCollector {

    /** Immutable snapshots of the classes found below each scanned root. */
    private static final Map<String, List<Class<?>>> CLASS_CACHE = new ConcurrentHashMap<>();

    private final String root;
    private final String nonCodePath;

    /**
     * Constructor. The arguments make up the path from which the collector will start scanning.
     *
     * @param nonCodePath beginning of the starting path that are not Java packages, e.g. {@code src/main/java/}
     * @param packagePath folders following {@code nonCodePath} that are packages, e.g. {@code com/project/app}
     */
    public ClassCollector(String nonCodePath, String packagePath) {
        if (!nonCodePath.endsWith("/") && !nonCodePath.endsWith("\\")) {
            nonCodePath = nonCodePath.concat(File.separator);
        }
        this.root = nonCodePath + packagePath;
        this.nonCodePath = nonCodePath;
    }

    /**
     * Collects all classes from the parent folder and below. The returned snapshot is shared
     * between collectors with the same root and must not be modified.
     *
     * @return all classes
     */
    public List<Class<?>> collectClasses() {
        return CLASS_CACHE.computeIfAbsent(root, key -> List.copyOf(scanClasses()));
    }

    /**
     * Collects all classes from the parent folder and below which are of type {@link T}.
     *
     * @param parent the parent which classes need to extend (or be equal to) in order to be collected
     * @param <T> the parent type
     * @return list of matching classes
     */
    @SuppressWarnings({ "unchecked", "rawtypes" })
    public <T> List<Class<? extends T>> collectClasses(Class<T> parent) {
        List<Class<?>> classes = collectClasses(parent::isAssignableFrom);
        return new ArrayList<>((List) classes);
    }

    /**
     * Collects all classes from the parent folder and below which match the given predicate.
     *
     * @param filter the predicate classes need to satisfy in order to be collected
     * @return list of matching classes
     */
    public List<Class<?>> collectClasses(Predicate<Class<?>> filter) {
        List<Class<?>> cached = collectClasses();
        List<Class<?>> collection = new ArrayList<>(cached.size());
        for (Class<?> clazz : cached) {
            if (filter.test(clazz)) {
                collection.add(clazz);
            }
        }
        return collection;
    }

    /**
     * Discards all cached scans. Only needed by tests which change the source tree at runtime.
     */
    public static void clearCache() {
        CLASS_CACHE.clear();
    }

    /**
     * Constructs an instance of all classes which are of the provided type {@code clazz}.
     * This method assumes that every class has an accessible no-args constructor for creation.
     *
     * @param parent the parent which classes need to extend (or be equal to) in order to be instantiated
     * @param <T> the parent type
     * @return collection of created objects
     */
    public <T> List<T> getInstancesOfType(Class<T> parent) {
        return getInstancesOfType(parent, clz -> {
            if (!canInstantiate(clz)) {
                return null;
            }
            try {
                Constructor<? extends T> constructor = clz.getDeclaredConstructor();
                constructor.setAccessible(true);
                return constructor.newInstance();
            } catch (NoSuchMethodException | InstantiationException | IllegalAccessException e) {
                throw new IllegalStateException("Could not instantiate '" + clz.getName() + "'", e);
            } catch (InvocationTargetException e) {
                throw new IllegalStateException("Could not instantiate '" + clz.getName() + "'", e.getCause());
            }
        });
    }

    /**
     * Constructs an instance of all classes which are of the provided type {@code clazz}
     * with the provided {@code instantiator}.
     *
     * @param parent the parent which classes need to extend (or be equal to) in order to be instantiated
     * @param instantiator function which returns an object of the given class, or null to skip the class
     * @param <T> the parent type
     * @return collection of created objects
     */
    public <T> List<T> getInstancesOfType(Class<T> parent, Function<Class<? extends T>, T> instantiator) {
        return collectClasses(parent)
            .stream()
            .map(instantiator)
            .filter(o -> o != null)
            .collect(Collectors.toList());
    }

    /**
     * Returns whether the given class can be instantiated, i.e. if it is not abstract, an interface, etc.
     *
     * @param clazz the class to process
     * @return true if the class can be instantiated, false otherwise
     */
    public static boolean canInstantiate(Class<?> clazz) {
        return clazz != null && !clazz.isEnum() && !clazz.isInterface()
            && !clazz.isArray() && !Modifier.isAbstract(clazz.getModifiers());
    }

    /** Performs the actual filesystem walk and class loading for a root that is not cached yet. */
    private List<Class<?>> scanClasses() {
        List<Class<?>> collection = new ArrayList<>();
        gatherClassesFromFile(new File(root), collection);
        return collection;
    }

    /**
     * Recursively collects the classes based on the files in the directory and in its child directories.
     *
     * @param folder the folder to scan
     * @param collection collection to add classes to
     */
    private void gatherClassesFromFile(File folder, List<Class<?>> collection) {
        File[] files = folder.listFiles();
        if (files == null) {
            throw new IllegalStateException("Could not read files from '" + folder + "'");
        }
        for (File file : files) {
            if (file.isDirectory()) {
                gatherClassesFromFile(file, collection);
            } else if (file.getName().endsWith(".java")) {
                collection.add(loadClassFromFile(file));
            }
        }
    }

    /**
     * Loads a class from the class loader based on the given file.
     *
     * @param file the Java source file whose corresponding class should be retrieved
     * @return the corresponding class
     */
    private Class<?> loadClassFromFile(File file) {
        String filePath = file.getPath();
        String className = filePath
            .substring(nonCodePath.length(), filePath.length() - ".java".length())
            .replace(File.separator, ".");
        try {
            return Class.forName(className);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("Could not load class '" + className + "' from " + file, e);
        }
    }
}
