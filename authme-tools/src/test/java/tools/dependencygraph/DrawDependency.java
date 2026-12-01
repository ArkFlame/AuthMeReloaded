package tools.dependencygraph;

import ch.jalu.injector.context.ObjectIdentifier;
import ch.jalu.injector.factory.Factory;
import ch.jalu.injector.factory.SingletonStore;
import ch.jalu.injector.handlers.instantiation.Resolution;
import ch.jalu.injector.utils.ReflectionUtils;
import com.google.common.collect.HashMultimap;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.Multimap;
import fr.xephi.authme.ClassCollector;
import fr.xephi.authme.TestHelper;
import fr.xephi.authme.command.ExecutableCommand;
import fr.xephi.authme.command.executable.authme.debug.DebugCommand;
import fr.xephi.authme.data.limbo.persistence.LimboPersistence;
import fr.xephi.authme.datasource.converter.Converter;
import fr.xephi.authme.initialization.DataFolder;
import fr.xephi.authme.process.AsynchronousProcess;
import fr.xephi.authme.process.SynchronousProcess;
import fr.xephi.authme.process.register.executors.RegistrationExecutor;
import fr.xephi.authme.security.crypts.EncryptionMethod;
import org.bukkit.event.Listener;
import tools.utils.InjectorUtils;
import tools.utils.ToolTask;

import java.io.IOException;
import java.lang.annotation.Annotation;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Scanner;

/**
 * Creates a DOT file of the dependencies in AuthMe classes.
 */
public class DrawDependency implements ToolTask {

    /** Default output directory for the generated graph, relative to the working directory. */
    static final Path DEFAULT_OUTPUT_DIRECTORY = Paths.get("target", "dependencygraph");

    private static final List<Class<?>> SUPER_TYPES = buildSuperTypesList();

    /** Annotation types by which dependencies are identified. */
    private static final List<Class<? extends Annotation>> ANNOTATION_TYPES = ImmutableList.of(DataFolder.class);

    private final Path outputFile;
    private boolean mapToSupertype;
    // Map with the graph's nodes: value is one of the key's dependencies
    private final Multimap<Class<?>, String> foundDependencies = HashMultimap.create();

    /** Creates a task writing the graph into {@link #DEFAULT_OUTPUT_DIRECTORY}. */
    public DrawDependency() {
        this(DEFAULT_OUTPUT_DIRECTORY);
    }

    DrawDependency(Path outputDirectory) {
        this.outputFile = outputDirectory.resolve("graph.dot");
    }

    @Override
    public String getTaskName() {
        return "drawDependencyGraph";
    }

    @Override
    public void execute(Scanner scanner) {
        System.out.println("Summarize classes to their generic super type where applicable?");
        mapToSupertype = "y".equalsIgnoreCase(scanner.nextLine());

        // Gather all connections
        ClassCollector collector = new ClassCollector(TestHelper.SOURCES_FOLDER, TestHelper.PROJECT_ROOT);
        for (Class<?> clazz : collector.collectClasses()) {
            processClass(clazz);
        }

        // Prompt user for simplification of graph
        System.out.println("Do you want to remove classes that are not used as dependency elsewhere?");
        System.out.println("Specify the number of times to do this: [0=keep all]");
        int stripVerticesCount;
        try {
            stripVerticesCount = Integer.valueOf(scanner.nextLine());
        } catch (NumberFormatException e) {
            stripVerticesCount = 0;
        }

        // Perform simplification as per user's wish
        for (int i = 0; i < stripVerticesCount; ++i) {
            stripNodesWithNoOutgoingEdges();
        }

        writeDotFile();
    }

    /**
     * Registers a dependency edge; package-private seam so tests can build a graph without scanning the sources.
     *
     * @param source the class that has the dependency
     * @param dependency the class it depends on
     */
    void addDependency(Class<?> source, Class<?> dependency) {
        foundDependencies.put(source, dependency.getName());
    }

    /**
     * Renders the collected dependencies into the DOT file, creating the output directory if necessary.
     */
    void writeDotFile() {
        final String pattern = "\t\"%s\" -> \"%s\";%n";
        StringBuilder dotFile = new StringBuilder("digraph G {\n");
        for (Map.Entry<Class<?>, String> entry : foundDependencies.entries()) {
            dotFile.append(String.format(pattern, entry.getKey().getName(), entry.getValue()));
        }
        dotFile.append("}\n");

        Path parent = outputFile.toAbsolutePath().getParent();
        try {
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.write(outputFile, dotFile.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("Could not write dependency graph to '" + outputFile + "'", e);
        }
        System.out.println("Graph file written to '" + outputFile + "'");
        System.out.format("Run 'dot -Tpng %s -o graph.png' to generate image (requires GraphViz)%n", outputFile);
    }

    private void processClass(Class<?> clazz) {
        Resolution<?> instantiation = InjectorUtils.getResolution(clazz);
        if (instantiation == null) {
            return;
        }
        List<String> dependencies = formatInjectionDependencies(instantiation);
        foundDependencies.putAll(mapToSuper(clazz), dependencies);
    }

    private Class<?> mapToSuper(Class<?> clazz) {
        if (!mapToSupertype || clazz == null) {
            return clazz;
        }
        for (Class<?> parent : SUPER_TYPES) {
            if (parent.isAssignableFrom(clazz)) {
                return parent;
            }
        }
        return clazz;
    }

    /**
     * Returns the parameter of generic container classes, otherwise the input class.
     * This is interesting so that a dependency in a class to {@code Factory<Foo>} is
     * rendered as a dependency to {@code Foo}, not to {@code Factory}.
     *
     * @param genericType generic type of the dependency
     * @return the class to use to render the dependency
     */
    private Class<?> unwrapGenericClass(Type genericType) {
        if (genericType == Factory.class || genericType == SingletonStore.class) {
            Class<?> parameterType = ReflectionUtils.getGenericType(genericType);
            Objects.requireNonNull(parameterType,
                "Parameter type for '" + genericType + "' should be a concrete class");
            return parameterType;
        }
        return InjectorUtils.convertToClass(genericType);
    }

    /**
     * Formats the dependencies returned by the given injection appropriately:
     * if the dependency has an annotation, the annotation will be returned;
     * otherwise the class name.
     *
     * @param injection the injection whose dependencies should be formatted
     * @return list of dependencies in a friendly format
     */
    private List<String> formatInjectionDependencies(Resolution<?> injection) {
        List<ObjectIdentifier> dependencies = injection.getDependencies();
        List<String> result = new ArrayList<>(dependencies.size());
        for (ObjectIdentifier dependency : dependencies) {
            Class<?> annotation = getRelevantAnnotationClass(dependency.getAnnotations());
            if (annotation != null) {
                result.add("@" + annotation.getSimpleName());
            } else {
                Class<?> clazz = unwrapGenericClass(dependency.getType());
                result.add(mapToSuper(clazz).getName());
            }
        }
        return result;
    }

    private static Class<? extends Annotation> getRelevantAnnotationClass(List<Annotation> annotations) {
        for (Annotation annotation : annotations) {
            if (ANNOTATION_TYPES.contains(annotation.annotationType())) {
                return annotation.annotationType();
            }
        }
        return null;
    }

    /**
     * Removes all vertices in the graph that have no outgoing edges, i.e. all classes
     * in the graph that only receive dependencies but are not used as a dependency anywhere.
     * This process can be repeated multiple times.
     */
    private void stripNodesWithNoOutgoingEdges() {
        Map<String, Boolean> dependencies = new HashMap<>();
        for (Map.Entry<Class<?>, String> entry : foundDependencies.entries()) {
            dependencies.put(entry.getKey().getName(), Boolean.FALSE);
            dependencies.put(entry.getValue(), Boolean.TRUE);
        }

        foundDependencies.keys().removeIf(
            clazz -> !Boolean.TRUE.equals(dependencies.get(clazz.getName())));
    }

    /**
     * @return list of classes in AuthMe which have multiple extensions
     */
    private static List<Class<?>> buildSuperTypesList() {
        try {
            // Get package-private classes
            Class<?> debugSectionClass = Class.forName(
                DebugCommand.class.getPackage().getName() + ".DebugSection");
            Class<?> limboPersistenceClass = Class.forName(
                LimboPersistence.class.getPackage().getName() + ".LimboPersistenceHandler");

            return ImmutableList.of(ExecutableCommand.class, SynchronousProcess.class, AsynchronousProcess.class,
                EncryptionMethod.class, Converter.class, Listener.class, RegistrationExecutor.class, debugSectionClass,
                limboPersistenceClass);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }
}
