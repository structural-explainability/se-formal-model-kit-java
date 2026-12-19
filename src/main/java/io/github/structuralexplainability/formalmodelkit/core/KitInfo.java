package io.github.structuralexplainability.formalmodelkit.core;

/** Version information for the kit and the Java runtime, for reproducibility. */
public final class KitInfo {

    private KitInfo() {
    }

    /**
     * Returns the kit version from the jar manifest.
     *
     * @return the version, or "dev" when not running from a built jar
     */
    public static String kitVersion() {
        String v = KitInfo.class.getPackage().getImplementationVersion();
        return v == null ? "dev" : v;
    }

    /**
     * Returns the Java runtime version.
     *
     * @return the runtime version string
     */
    public static String javaVersion() {
        return Runtime.version().toString();
    }

    /**
     * Returns the Java runtime vendor and name.
     *
     * @return vendor and runtime name
     */
    public static String javaVendor() {
        return System.getProperty("java.vendor", "unknown") + ", "
            + System.getProperty("java.runtime.name", "unknown");
    }

    /**
     * Returns a one-line description of the kit version.
     *
     * @return the description
     */
    public static String describe() {
        return "se-formal-model-kit-java " + kitVersion();
    }
}
