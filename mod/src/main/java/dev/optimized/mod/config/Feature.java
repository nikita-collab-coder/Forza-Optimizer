package dev.optimized.mod.config;

import dev.optimized.mod.lang.Lang;

import java.util.List;

/**
 * One switchable optimization. {@code minimum} is the weakest preset that enables it; {@code visual} marks features
 * that change the picture; {@code live} features are applied immediately (their mixins are always present and check
 * {@link #enabled()}), the others need a restart (their mixins are applied or not at startup).
 */
public enum Feature {
    MEMORY("memory", Preset.SAFE, false, false,
            List.of("common.ChunkMapMixin", "common.EntityEquipmentMixin", "common.EntityFluidInteractionMixin",
                    "common.EntityMixin", "common.EnvironmentAttributeValueSamplerMixin",
                    "common.InsideBlockEffectCollectorMixin", "common.LevelMixin", "common.ServerLevelMixin",
                    "common.TrackerAccessor", "common.PalettedContainerOwnerMixin")),
    REDSTONE("redstone", Preset.SAFE, false, true,
            List.of("common.LevelSignalMixin", "common.DefaultRedstoneWireEvaluatorMixin", "common.RedstoneWireEvaluatorMixin",
                    "common.BlockStateWirePowerMixin")),
    MOB_AI("mob_ai", Preset.SAFE, false, true,
            List.of("common.BrainMixin")),
    EXPLOSIONS("explosions", Preset.SAFE, false, true,
            List.of("common.ServerExplosionMixin", "common.LevelBlockChangeCounterMixin", "common.LevelChunkBlockChangeMixin")),
    BLOCK_ENTITY_SLEEP("block_entity_sleep", Preset.SAFE, false, true,
            List.of("common.BlockEntitySleepMixin", "common.ContainerBlockEntityWakeMixin", "common.FurnaceAccessor", "common.CampfireAccessor", "common.BrewingStandAccessor", "common.CrafterSleepMixin",
                    "common.BoundTickingBlockEntityMixin")),
    ENTITY_COLLISIONS("entity_collisions", Preset.SAFE, false, true,
            List.of("common.EntitySectionCollisionMixin", "common.LevelEntityGetterAdapterAccessor", "common.LevelEntityCollisionMixin")),
    BLOCK_COLLISIONS("block_collisions", Preset.SAFE, false, true,
            List.of("common.VoxelShapeAccessor", "common.BlockCollisionsShapeMixin")),
    CHUNK_SAVING("chunk_saving", Preset.SAFE, false, true,
            List.of("common.PalettedContainerPackMixin", "common.PalettedContainerCountMixin")),
    FAST_WORLDGEN("fast_worldgen", Preset.SAFE, false, true,
            List.of("common.BiomeSourceGridSearchMixin", "common.PerlinNoiseVolumeMixin", "common.SmearedPerlinNoiseVolumeMixin")),
    FAST_QUIT("fast_quit", Preset.SAFE, false, true,
            List.of("client.MinecraftFastQuitMixin", "client.MinecraftFrameInvoker", "client.LevelStorageSourceFastQuitMixin")),
    FAST_CHUNK_LOADING("fast_chunk_loading", Preset.SAFE, false, false,
            List.of("common.DistanceManagerLoadingMixin", "client.ClientLevelLightQueueMixin")),
    PACKET_BUDGET("packet_budget", Preset.SAFE, false, true,
            List.of("client.MinecraftPacketBudgetMixin", "common.PacketProcessorBudgetMixin", "common.ListenerAndPacketInvoker")),
    POI_INDEX("poi_index", Preset.SAFE, false, true,
            List.of("common.SectionStorageMixin", "common.PoiManagerMixin")),
    GL_STATE_CACHE("gl_state_cache", Preset.SAFE, false, false,
            List.of("client.GlStateManagerMixin", "client.VertexArrayMixin")),
    SIGN_TEXT("sign_text", Preset.SAFE, false, true,
            List.of("client.AbstractSignRendererMixin")),
    CHUNK_DRAW_LISTS("chunk_draw_lists", Preset.SAFE, false, true,
            List.of("client.LevelRendererDrawListMixin", "client.UberGpuBufferMixin", "client.CompiledSectionMeshMixin",
                    "client.DynamicGpuDataStorageMappedMixin")),
    FACE_CULLING("face_culling", Preset.SAFE, false, true,
            List.of("client.SectionCompilerFacingMixin", "client.SectionCompilerResultsMixin", "client.LevelRendererFaceCullingMixin")),
    FOG_CULLING("fog_culling", Preset.SAFE, false, true,
            List.of("client.LevelExtractorFogCullingMixin", "client.SectionOcclusionGraphAccessor")),
    LEAVES_CULLING("leaves_culling", Preset.BALANCED, true, false,
            List.of("client.ModelBlockRendererLeavesMixin")),
    DYNAMIC_LIGHTS("dynamic_lights", Preset.AGGRESSIVE, true, true, true,
            List.of("client.LightCoordsDynamicLightsMixin", "client.MinecraftDynamicLightsMixin")),
    FAST_MODELS("fast_models", Preset.SAFE, false, true,
            List.of("client.ModelCubeMixin")),
    PARALLEL_MODELS("parallel_models", Preset.SAFE, false, true,
            List.of("client.ModelFeatureRendererParallelMixin", "client.StagedVertexBufferMixin", "client.StagedVertexBufferAccessor",
                    "client.StagedDrawAccessor", "client.ModelPartAccessor", "client.ByteBufferBuilderAccessor",
                    "client.ByteBufferBuilderPaddingMixin")),
    BIOME_BLEND("biome_blend", Preset.SAFE, false, true,
            List.of("client.ClientLevelBiomeBlendMixin", "client.BiomeManagerAccessor")),
    LIGHT_CACHE("light_cache", Preset.SAFE, false, true,
            List.of("client.BlockModelLighterAccessor", "client.BlockModelLighterCacheMixin", "client.SectionCompilerLightCacheMixin")),
    PARTICLE_PHYSICS("particle_physics", Preset.SAFE, false, true,
            List.of("client.ParticleMixin")),
    AMBIENT_PARTICLES("ambient_particles", Preset.SAFE, false, true,
            List.of("client.ClientLevelAnimateRandomMixin")),
    BACKGROUND_FPS("background_fps", Preset.BALANCED, false, true,
            List.of("client.FramerateLimitTrackerMixin")),
    BAKED_CHESTS("baked_chests", Preset.AGGRESSIVE, true, false,
            List.of("client.SpriteSourceListMixin", "client.SectionCompilerChestMixin", "client.ChestLidTickMixin", "client.ShulkerBoxAnimationMixin")),
    NVIDIUM("nvidium", Preset.AGGRESSIVE, false, false,
            List.of("client.VulkanFeatureSetsMixin", "client.VulkanConstMixin", "client.DrawIndirectMixin", "client.FrontendRenderPassAccessor",
                    "client.VulkanRenderPassAccessor", "client.FrontendGpuDeviceAccessor")),
    LOD("lod", Preset.AGGRESSIVE, true, true,
            List.of("client.ShaderConfigsLodMixin", "client.RenderPipelinesLodMixin", "client.LevelRendererLodMixin", "client.CameraLodMixin",
                    "client.FogRendererLodMixin", "client.ClientChunkCacheLodMixin", "client.MinecraftLodMixin", "client.SpriteContentsAccessor")),
    SIGN_TEXT_DISTANCE("sign_text_distance", Preset.AGGRESSIVE, true, true,
            List.of()),
    OCCLUSION_CULLING("occlusion_culling", Preset.AGGRESSIVE, true, true,
            List.of("client.LevelExtractorCullingMixin", "client.BlockEntityRenderDispatcherCullingMixin", "client.EntityCullStateMixin", "client.BlockEntityCullStateMixin",
                    "client.EntityRendererAccessor", "client.SectionCompilerOpacityMixin", "client.CompileTaskOpacityMixin", "client.VisGraphAccessor",
                    "client.LevelRendererOpacityResetMixin", "client.LevelExtractorParticleCullingMixin", "client.QuadParticleGroupCullingMixin"));

    private final String id;
    private final Preset minimum;
    private final boolean visual;
    private final boolean live;
    private final List<String> mixins;
    private final boolean experimental;
    private volatile boolean enabled;

    Feature(String id, Preset minimum, boolean visual, boolean live, List<String> mixins) {
        this(id, minimum, visual, live, false, mixins);
    }

    /** {@code experimental} features are in no preset: they are only enabled by their own switch. */
    Feature(String id, Preset minimum, boolean visual, boolean live, boolean experimental, List<String> mixins) {
        this.experimental = experimental;
        this.id = id;
        this.minimum = minimum;
        this.visual = visual;
        this.live = live;
        this.mixins = mixins;
    }

    /** Hot-path check; a plain volatile read. */
    public boolean enabled() {
        return enabled;
    }

    void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String id() {
        return id;
    }

    public Preset minimum() {
        return minimum;
    }

    public boolean visual() {
        return visual;
    }

    public boolean live() {
        return live;
    }

    /** Name in the game's language ({@link Lang}). */
    public String title() {
        return Lang.t("feature." + id + ".title");
    }

    /** Explanation in the game's language ({@link Lang}). */
    public String description() {
        return Lang.t("feature." + id + ".desc");
    }

    public List<String> mixins() {
        return mixins;
    }

    public boolean experimental() {
        return experimental;
    }

    public boolean includedIn(Preset preset) {
        return !experimental && preset != Preset.OFF && preset.ordinal() >= minimum.ordinal();
    }

    public static Feature ofMixin(String mixin) {
        for (Feature feature : values()) {
            if (feature.mixins.contains(mixin)) {
                return feature;
            }
        }
        return null;
    }
}
