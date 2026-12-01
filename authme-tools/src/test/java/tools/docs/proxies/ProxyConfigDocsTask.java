package tools.docs.proxies;

import ch.jalu.configme.SettingsHolder;
import ch.jalu.configme.SettingsManager;
import ch.jalu.configme.SettingsManagerBuilder;
import fr.xephi.authme.bungee.config.BungeeConfigProperties;
import fr.xephi.authme.velocity.config.VelocityConfigProperties;
import tools.utils.AutoToolTask;
import tools.utils.FileIoUtils;
import tools.utils.TagValueHolder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static tools.utils.ToolsConstants.DOCS_FOLDER;
import static tools.utils.ToolsConstants.TOOLS_SOURCE_ROOT;

/**
 * Generates reference proxy config files in the docs folder.
 */
public class ProxyConfigDocsTask implements AutoToolTask {

    /** BungeeCord and Velocity config classes target Java 21+, so this task cannot run on older runtimes. */
    static final int MINIMUM_JAVA_FEATURE = 21;

    private static final Path PROXIES_DOCS_ROOT = Paths.get(DOCS_FOLDER, "proxies");
    private static final Path PROXIES_TEMPLATE_ROOT = Paths.get(TOOLS_SOURCE_ROOT, "docs", "proxies");

    @Override
    public String getTaskName() {
        return "updateProxyConfigDocs";
    }

    /**
     * Fails with a clear message when the runtime cannot load the proxy config classes.
     *
     * @param javaFeature the runtime's Java feature version, e.g. 21
     */
    public static void checkRuntimeSupport(int javaFeature) {
        if (javaFeature < MINIMUM_JAVA_FEATURE) {
            throw new IllegalStateException("Proxy config docs require Java " + MINIMUM_JAVA_FEATURE
                + " or newer (the BungeeCord and Velocity config classes target Java 21+), but the runtime is Java "
                + javaFeature + ". Run this task with a JDK " + MINIMUM_JAVA_FEATURE + "+ toolchain.");
        }
    }

    @Override
    public void executeDefault() {
        checkRuntimeSupport(Runtime.version().feature());
        writeConfig(BungeeConfigProperties.class,
            PROXIES_TEMPLATE_ROOT.resolve(Paths.get("bungee", "config.tpl.yml")),
            PROXIES_DOCS_ROOT.resolve(Paths.get("bungee", "config.yml")));
        writeConfig(VelocityConfigProperties.class,
            PROXIES_TEMPLATE_ROOT.resolve(Paths.get("velocity", "config.tpl.yml")),
            PROXIES_DOCS_ROOT.resolve(Paths.get("velocity", "config.yml")));
    }

    private static void writeConfig(Class<? extends SettingsHolder> propertiesClass, Path templateFile, Path outputFile) {
        try {
            Path temporaryConfig = Files.createTempFile("authme-proxy-config-", ".yml");
            try {
                SettingsManager settingsManager = SettingsManagerBuilder.withYamlFile(temporaryConfig.toFile())
                    .configurationData(propertiesClass)
                    .create();
                settingsManager.save();

                Files.createDirectories(outputFile.getParent());
                FileIoUtils.generateFileFromTemplate(templateFile.toString(), outputFile.toString(),
                    TagValueHolder.create().put("config", FileIoUtils.readFromFile(temporaryConfig)));
                System.out.println("Wrote to '" + outputFile + "'");
            } finally {
                Files.deleteIfExists(temporaryConfig);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Could not generate proxy config docs for '" + outputFile + "'", e);
        }
    }
}
