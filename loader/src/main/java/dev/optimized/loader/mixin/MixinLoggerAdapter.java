package dev.optimized.loader.mixin;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.logging.Level;
import org.spongepowered.asm.logging.LoggerAdapterAbstract;

/** Routes Mixin's logging into SLF4J (Log4j2 at runtime, configured by the launcher). */
final class MixinLoggerAdapter extends LoggerAdapterAbstract {
    private final Logger logger;

    MixinLoggerAdapter(String id) {
        super(id);
        this.logger = LoggerFactory.getLogger(id);
    }

    @Override
    public String getType() {
        return "SLF4J (Optimized)";
    }

    @Override
    public void catching(Level level, Throwable t) {
        log(level, "Catching " + t, t);
    }

    @Override
    public void log(Level level, String message, Object... params) {
        switch (level) {
            case FATAL, ERROR -> logger.error(message, params);
            case WARN -> logger.warn(message, params);
            case INFO -> logger.info(message, params);
            case DEBUG -> logger.debug(message, params);
            case TRACE -> logger.trace(message, params);
        }
    }

    @Override
    public void log(Level level, String message, Throwable t) {
        switch (level) {
            case FATAL, ERROR -> logger.error(message, t);
            case WARN -> logger.warn(message, t);
            case INFO -> logger.info(message, t);
            case DEBUG -> logger.debug(message, t);
            case TRACE -> logger.trace(message, t);
        }
    }

    @Override
    public <T extends Throwable> T throwing(T t) {
        logger.debug("Throwing", t);
        return t;
    }
}
