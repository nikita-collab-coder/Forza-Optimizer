package dev.optimized.gradle;

import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.provider.Property;

/** Extension {@code clientRun}: settings for the dev client run and the launcher profile. */
public abstract class ClientRunExtension {
    /** Main class of the loader that replaces the vanilla main class. */
    public abstract Property<String> getMainClass();

    /** Maven coordinates under which the loader jar is installed into the launcher's libraries. */
    public abstract Property<String> getLoaderCoordinates();

    /** Maven coordinates under which the mod jar is installed as a library of the launcher profile. */
    public abstract Property<String> getModCoordinates();

    /** Game directory of the dev run. */
    public abstract DirectoryProperty getRunDirectory();

    /** Offline player name of the dev run. */
    public abstract Property<String> getUsername();

    /** Initial window width of the dev run. */
    public abstract Property<Integer> getWidth();

    /** Initial window height of the dev run. */
    public abstract Property<Integer> getHeight();
}
