package dev.optimized.loader.mixin;

import dev.optimized.loader.classloading.GameClassLoader;
import dev.optimized.loader.launch.LaunchContext;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.launch.platform.container.ContainerHandleURI;
import org.spongepowered.asm.launch.platform.container.IContainerHandle;
import org.spongepowered.asm.logging.ILogger;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;
import org.spongepowered.asm.mixin.transformer.IMixinTransformerFactory;
import org.spongepowered.asm.service.IAdviceProvider;
import org.spongepowered.asm.service.IClassBytecodeProvider;
import org.spongepowered.asm.service.IClassProvider;
import org.spongepowered.asm.service.IClassTracker;
import org.spongepowered.asm.service.IFeatureValidator;
import org.spongepowered.asm.service.IMixinAuditTrail;
import org.spongepowered.asm.service.IMixinInternal;
import org.spongepowered.asm.service.ITransformer;
import org.spongepowered.asm.service.ITransformerProvider;
import org.spongepowered.asm.service.MixinServiceAbstract;

import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.net.URL;
import java.util.Collection;
import java.util.List;

/**
 * Mixin host service for the Optimized loader: gives Mixin access to the game class loader, raw class bytes
 * and resources, and receives Mixin's transformer factory.
 */
public final class OptimizedMixinService extends MixinServiceAbstract
        implements IClassProvider, IClassBytecodeProvider, ITransformerProvider, IClassTracker {
    static final String NAME = "Optimized";

    private volatile IMixinTransformerFactory transformerFactory;

    private static GameClassLoader loader() {
        return LaunchContext.current().classLoader();
    }

    // ---- IMixinService ----

    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public boolean isValid() {
        return LaunchContext.isActive();
    }

    @Override
    public void offer(IMixinInternal internal) {
        if (internal instanceof IMixinTransformerFactory factory) {
            transformerFactory = factory;
        }
        super.offer(internal);
    }

    /** Creates Mixin's class transformer; valid once Mixin has offered its factory during bootstrap. */
    IMixinTransformer createTransformer() {
        IMixinTransformerFactory factory = transformerFactory;
        if (factory == null) {
            throw new IllegalStateException("Mixin has not offered a transformer factory to the service");
        }
        return factory.createTransformer();
    }

    @Override
    public IClassProvider getClassProvider() {
        return this;
    }

    @Override
    public IClassBytecodeProvider getBytecodeProvider() {
        return this;
    }

    @Override
    public ITransformerProvider getTransformerProvider() {
        return this;
    }

    @Override
    public IClassTracker getClassTracker() {
        return this;
    }

    @Override
    public IMixinAuditTrail getAuditTrail() {
        return null;
    }

    @Override
    public IFeatureValidator getFeatureValidator() {
        return IFeatureValidator.ALLOW_ALL;
    }

    @Override
    public IAdviceProvider getAdviceProvider() {
        return IAdviceProvider.GENERIC;
    }

    @Override
    public Collection<String> getPlatformAgents() {
        return List.of("org.spongepowered.asm.launch.platform.MixinPlatformAgentDefault",
                OptimizedPlatformAgent.class.getName());
    }

    @Override
    public IContainerHandle getPrimaryContainer() {
        try {
            return new ContainerHandleURI(OptimizedMixinService.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (URISyntaxException e) {
            throw new IllegalStateException("Loader code source is not a valid URI", e);
        }
    }

    @Override
    public InputStream getResourceAsStream(String name) {
        return loader().getResourceAsStream(name);
    }

    @Override
    public MixinEnvironment.CompatibilityLevel getMaxCompatibilityLevel() {
        return MixinEnvironment.CompatibilityLevel.JAVA_25;
    }

    @Override
    protected ILogger createLogger(String name) {
        return new MixinLoggerAdapter(name);
    }

    // ---- IClassProvider ----

    @Override
    @Deprecated
    public URL[] getClassPath() {
        return new URL[0];
    }

    @Override
    public Class<?> findClass(String name) throws ClassNotFoundException {
        return Class.forName(name, true, loader());
    }

    @Override
    public Class<?> findClass(String name, boolean initialize) throws ClassNotFoundException {
        return Class.forName(name, initialize, loader());
    }

    @Override
    public Class<?> findAgentClass(String name, boolean initialize) throws ClassNotFoundException {
        return Class.forName(name, initialize, OptimizedMixinService.class.getClassLoader());
    }

    // ---- IClassBytecodeProvider ----

    @Override
    public ClassNode getClassNode(String name) throws ClassNotFoundException, IOException {
        return getClassNode(name, true);
    }

    @Override
    public ClassNode getClassNode(String name, boolean runTransformers) throws ClassNotFoundException, IOException {
        return getClassNode(name, runTransformers, ClassReader.EXPAND_FRAMES);
    }

    /**
     * {@code runTransformers} asks for the output of non-Mixin transformers; the loader has none, so the raw
     * bytes are exactly that input.
     */
    @Override
    public ClassNode getClassNode(String name, boolean runTransformers, int readerFlags)
            throws ClassNotFoundException, IOException {
        String className = name.replace('/', '.');
        byte[] bytes = loader().getRawClassBytes(className);
        if (bytes == null) {
            throw new ClassNotFoundException(className);
        }
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, readerFlags);
        return node;
    }

    // ---- ITransformerProvider: the loader has no transformers besides Mixin itself ----

    @Override
    public Collection<ITransformer> getTransformers() {
        return List.of();
    }

    @Override
    public Collection<ITransformer> getDelegatedTransformers() {
        return List.of();
    }

    @Override
    public void addTransformerExclusion(String name) {
        // No foreign transformers exist that could be excluded.
    }

    // ---- IClassTracker ----

    @Override
    public void registerInvalidClass(String className) {
        loader().registerInvalidClass(className.replace('/', '.'));
    }

    @Override
    public boolean isClassLoaded(String className) {
        return loader().isClassLoaded(className.replace('/', '.'));
    }

    @Override
    public String getClassRestrictions(String className) {
        return "";
    }
}
