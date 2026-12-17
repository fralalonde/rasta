package rasta.lang;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/** Build version shared by the toolchain jars and native executables. */
public final class RastaVersion {

    private RastaVersion() {
    }

    public static String get() {
        try (InputStream in = RastaVersion.class.getResourceAsStream("/rasta/version.properties")) {
            if (in != null) {
                Properties properties = new Properties();
                properties.load(in);
                String version = properties.getProperty("version", "").trim();
                if (!version.isEmpty() && !version.contains("${")) {
                    return version;
                }
            }
        } catch (IOException ignored) {
            // Fall back to the package manifest or dev marker.
        }
        String version = RastaVersion.class.getPackage().getImplementationVersion();
        return version == null || version.isBlank() ? "dev" : version;
    }
}
