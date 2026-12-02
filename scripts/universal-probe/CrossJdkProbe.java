import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Cross-JDK probe for the AuthMe universal jar. Compiled with {@code javac --release 8}, so it runs on
 * JDK 8, 21 and 25 alike.
 *
 * <p>Usage: {@code CrossJdkProbe <spigot|bungee|velocity> <universal.jar> <platform-api.jar> [extras]}
 *
 * <p>The isolated loader holds only the universal jar and one platform API jar. Its parent is the platform
 * (extension) loader, so this probe class and its own classpath stay invisible to the loaded code.
 * Exit code 0 means PASS, 1 means FAIL, 2 means usage or setup error. Output is one line per run.
 */
public final class CrossJdkProbe {

    private static final String PREFIX = "fr/xephi/authme/";
    private static final String BUNGEE = PREFIX + "bungee/";
    private static final String VELOCITY = PREFIX + "velocity/";
    private static final String ENTRY_SPIGOT = "fr.xephi.authme.AuthMe";
    private static final String ENTRY_BUNGEE = "fr.xephi.authme.bungee.AuthMeBungeePlugin";
    private static final String ENTRY_VELOCITY = "fr.xephi.authme.velocity.AuthMeVelocityPlugin";

    private CrossJdkProbe() {
    }

    public static void main(String[] args) {
        if (args.length != 3 && args.length != 4) {
            System.out.println("USAGE CrossJdkProbe <spigot|bungee|velocity> <universal.jar> <api.jar> [extra.jar:extra2.jar]");
            System.exit(2);
            return;
        }
        String platform = args[0];
        if (!"spigot".equals(platform) && !"bungee".equals(platform) && !"velocity".equals(platform)) {
            System.out.println("USAGE unknown platform " + platform);
            System.exit(2);
            return;
        }
        int runtimeMajor = runtimeClassMajor();
        String jdk = System.getProperty("java.specification.version") + " (" + System.getProperty("java.version") + ")";
        try {
            String extras = args.length == 4 ? args[3] : "";
            System.exit(probe(platform, new File(args[1]), new File(args[2]), extras, runtimeMajor, jdk));
        } catch (Throwable t) {
            System.out.println("FAIL platform=" + platform + " jdk=" + jdk + " reason=probe-error " + t);
            System.exit(1);
        }
    }

    private static int probe(String platform, File universal, File api, String extras, int runtimeMajor, String jdk) throws IOException {
        List<String> failures = new ArrayList<String>();
        List<String> classes = new ArrayList<String>();
        List<Integer> majors = new ArrayList<Integer>();
        try (JarFile jar = new JarFile(universal)) {
            Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                String name = entry.getName();
                if (!name.endsWith(".class") || !name.startsWith(PREFIX) || !inGroup(platform, name)) {
                    continue;
                }
                classes.add(name.substring(0, name.length() - ".class".length()).replace('/', '.'));
                majors.add(classMajor(jar, entry));
            }
        }
        List<URL> urlList = new ArrayList<URL>();
        urlList.add(universal.toURI().toURL());
        urlList.add(api.toURI().toURL());
        for (String extra : extras.split(File.pathSeparator)) {
            if (!extra.isEmpty()) {
                urlList.add(new File(extra).toURI().toURL());
            }
        }
        URL[] urls = urlList.toArray(new URL[0]);
        // Parent is the platform loader: JDK classes visible, this probe's classpath not visible.
        ClassLoader parent = ClassLoader.getSystemClassLoader().getParent();
        URLClassLoader loader = new URLClassLoader(urls, parent);

        String entryClass = "spigot".equals(platform) ? ENTRY_SPIGOT
                : "bungee".equals(platform) ? ENTRY_BUNGEE : ENTRY_VELOCITY;
        String apiProbe = "spigot".equals(platform) ? "org/bukkit/plugin/java/JavaPlugin.class"
                : "bungee".equals(platform) ? "net/md_5/bungee/api/plugin/Plugin.class"
                : "com/velocitypowered/api/plugin/Plugin.class";
        String foreignApi = "spigot".equals(platform) ? "net/md_5/bungee/api/plugin/Plugin.class"
                : "org/bukkit/plugin/java/JavaPlugin.class";

        int loaded = 0;
        int gated = 0;
        int unresolved = 0;
        boolean entryOk = false;
        String entryNote = "";
        for (int i = 0; i < classes.size(); i++) {
            String name = classes.get(i);
            int major = majors.get(i);
            boolean expectLoad = major <= runtimeMajor;
            try {
                Class.forName(name, false, loader);
                if (expectLoad) {
                    loaded++;
                    if (name.equals(entryClass)) {
                        entryOk = true;
                    }
                } else {
                    failures.add(name + " loaded although class major " + major + " > runtime " + runtimeMajor);
                }
            } catch (UnsupportedClassVersionError e) {
                if (expectLoad) {
                    failures.add(name + " UnsupportedClassVersionError major=" + major + " runtime=" + runtimeMajor);
                } else {
                    gated++;
                }
            } catch (NoClassDefFoundError e) {
                // The JVM parses the class file (version check included) before it resolves supertypes, so a
                // NoClassDefFoundError here means the version was accepted and only an optional third-party
                // dependency (netty, packetevents, log4j, adventure ...) is absent from this probe classpath.
                if (expectLoad) {
                    unresolved++;
                    if (name.equals(entryClass)) {
                        entryOk = true;
                        entryNote = " entryDepMissing=" + e.getMessage();
                    }
                } else {
                    failures.add(name + " passed version gate above runtime " + runtimeMajor + ": " + e);
                }
            } catch (Throwable t) {
                if (expectLoad) {
                    failures.add(name + " " + t);
                }
            }
        }
        if (!entryOk) {
            failures.add("entrypoint " + entryClass + " did not load");
        }
        if (loaded == 0) {
            failures.add("no classes loaded for platform " + platform);
        }
        boolean apiVisible = loader.getResource(apiProbe) != null;
        boolean foreignVisible = loader.getResource(foreignApi) != null;
        boolean probeVisible = loader.getResource("CrossJdkProbe.class") != null;
        if (!apiVisible) {
            failures.add("platform API class not visible: " + apiProbe);
        }
        if (foreignVisible) {
            failures.add("foreign platform API leaked into classpath: " + foreignApi);
        }
        if (probeVisible) {
            failures.add("probe classpath leaked into isolated loader");
        }

        String verdict = failures.isEmpty() ? "PASS" : "FAIL";
        System.out.println(verdict + " platform=" + platform + " jdk=" + jdk
                + " runtimeMajor=" + runtimeMajor + " api=" + api.getName()
                + " loaded=" + loaded + " versionAcceptedDepMissing=" + unresolved
                + " gatedNewerClasses=" + gated + entryNote
                + " isolation=" + (foreignVisible || probeVisible ? "broken" : "ok"));
        for (String failure : failures) {
            System.out.println("  detail: " + failure);
        }
        return failures.isEmpty() ? 0 : 1;
    }

    /** Spigot group is everything under fr/xephi/authme that is not a Bungee or Velocity class. */
    private static boolean inGroup(String platform, String name) {
        if ("bungee".equals(platform)) {
            return name.startsWith(BUNGEE);
        }
        if ("velocity".equals(platform)) {
            return name.startsWith(VELOCITY);
        }
        return !name.startsWith(BUNGEE) && !name.startsWith(VELOCITY);
    }

    private static int classMajor(JarFile jar, JarEntry entry) throws IOException {
        try (InputStream in = jar.getInputStream(entry); DataInputStream data = new DataInputStream(in)) {
            data.readInt();
            data.readUnsignedShort();
            return data.readUnsignedShort();
        }
    }

    /** Class file major for the running JDK: Java N maps to 44 + N (Java 8 is 52, Java 25 is 69). */
    private static int runtimeClassMajor() {
        String spec = System.getProperty("java.specification.version");
        int version = spec.startsWith("1.") ? Integer.parseInt(spec.substring(2)) : Integer.parseInt(spec);
        return 44 + version;
    }
}
