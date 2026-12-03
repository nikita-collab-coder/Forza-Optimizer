package dev.optimized.mod.lod;

import com.mojang.renderpearl.api.pipeline.ShaderType;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/** Feature {@code lod}: sources of the mod's own shaders ({@code optimized:core/<name>}), read from the mod jar. */
public final class LodShaders {
    public static final String NAMESPACE = "optimized";

    private LodShaders() {
    }

    /** Source of an {@code optimized:} shader, or null for any other id. */
    public static @Nullable String source(Identifier id, ShaderType type) {
        if (!id.getNamespace().equals(NAMESPACE)) {
            return null;
        }
        String path = id.getPath();
        String name = path.substring(path.lastIndexOf('/') + 1) + switch (type) {
            case VERTEX -> ".vsh";
            case FRAGMENT -> ".fsh";
        };
        try (InputStream in = LodShaders.class.getResourceAsStream("/optimized/shaders/" + name)) {
            if (in == null) {
                return null;
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read shader " + name, e);
        }
    }
}
