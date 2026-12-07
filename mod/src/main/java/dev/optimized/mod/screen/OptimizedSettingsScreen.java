package dev.optimized.mod.screen;

import dev.optimized.mod.compat.ModCompat;
import dev.optimized.mod.config.Feature;
import dev.optimized.mod.config.OptimizedConfig;
import dev.optimized.mod.config.Preset;
import dev.optimized.mod.lang.Lang;
import dev.optimized.mod.shader.ShaderPacks;
import dev.optimized.mod.zoom.Zoom;
import com.mojang.blaze3d.Blaze3D;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * "Optimized" settings: the optimization strength (preset) and a switch per feature. Live features change
 * immediately (FPS can be compared on the spot); the others are marked as needing a restart.
 */
public final class OptimizedSettingsScreen extends OptionsSubScreen {
    private static final Component TITLE = Component.literal("Forza Optimizer");

    private static final int WARNING_SIZE = 12;
    private static final int WARNING_COLOR = 0xFFF59E0B;
    private static final int WARNING_TEXT_COLOR = 0xFF1A1203;

    /** Buttons that get a "!" warning badge on their left (the distant terrain settings). */
    private final List<AbstractWidget> warned = new ArrayList<>();

    /** Scroll position to restore once the list exists (after {@link #refresh()}). */
    private final double initialScroll;

    public OptimizedSettingsScreen(Screen lastScreen) {
        this(lastScreen, 0.0);
    }

    private OptimizedSettingsScreen(Screen lastScreen, double initialScroll) {
        super(lastScreen, Minecraft.getInstance().options, TITLE);
        this.initialScroll = initialScroll;
    }

    /**
     * Shows the changed values. The screen is opened anew rather than rebuilt in place: {@link OptionsSubScreen}'s
     * layout keeps the widgets it was given, so rebuilding would leave the old list drawn behind the new one.
     */
    private void refresh() {
        double scroll = this.list != null ? this.list.scrollAmount() : 0.0;
        Minecraft.getInstance().gui.setScreen(new OptimizedSettingsScreen(this.lastScreen, scroll));
    }

    @Override
    protected void init() {
        super.init();
        if (this.list != null) {
            this.list.setScrollAmount(this.initialScroll);
        }
    }

    @Override
    protected void addOptions() {
        if (this.list == null) {
            return;
        }
        this.list.addHeader(Lang.c("screen.strength"));
        this.list.addBig(CycleButton.builder((Preset preset) -> Component.literal(preset.title()), OptimizedConfig.preset())
                .withValues(Preset.values())
                .withTooltip(preset -> Tooltip.create(Component.literal(preset.tooltip())))
                .create(0, 0, 310, 20, Lang.c("screen.mode"), (button, preset) -> {
                    OptimizedConfig.setPreset(preset);
                    this.refresh();
                }));

        this.addShaderOptions();

        this.list.addHeader(Lang.c("screen.features"));
        for (Feature feature : Feature.values()) {
            CycleButton<Boolean> button = CycleButton.onOffBuilder(feature.enabled() && !ModCompat.isBlocked(feature))
                    .withTooltip(value -> Tooltip.create(featureTooltip(feature)))
                    .create(0, 0, 310, 20, featureLabel(feature), (b, value) -> {
                        OptimizedConfig.setFeature(feature, value);
                        this.refresh();
                    });
            button.active = !ModCompat.isBlocked(feature); // another mod provides it: shown, but cannot be switched on
            this.list.addBig(button);
            if (feature == Feature.LOD) {
                this.warned.add(button);
            }
        }

        this.list.addHeader(Lang.c("screen.lod"));
        Integer[] distances = java.util.Arrays.stream(OptimizedConfig.LOD_DISTANCES).boxed().toArray(Integer[]::new);
        CycleButton<Integer> distance = CycleButton.builder((Integer chunks) -> Lang.c("screen.lodChunks", chunks, chunks * 16), OptimizedConfig.lodDistance())
                .withValues(distances)
                .withTooltip(chunks -> Tooltip.create(Lang.c("screen.lodDistance.tooltip")))
                .create(0, 0, 310, 20, Lang.c("screen.lodDistance"), (button, chunks) -> OptimizedConfig.setLodDistance(chunks));
        this.list.addBig(distance);
        this.warned.add(distance);

        this.list.addHeader(Lang.c("screen.zoom"));
        this.list.addBig(CycleButton.onOffBuilder(OptimizedConfig.zoomSmoothCamera())
                .withTooltip(value -> Tooltip.create(Lang.c("screen.zoomSmooth.tooltip", Zoom.KEY.getTranslatedKeyMessage().getString())))
                .create(0, 0, 310, 20, Lang.c("screen.zoomSmooth"), (button, value) -> OptimizedConfig.setZoomSmoothCamera(value)));
    }

    /** One entry of the shader switch: {@code id} null for none. */
    private record ShaderChoice(@Nullable Identifier id, Component title, String description) {
        String tooltip() {
            String failed = id != null && ShaderPacks.hasFailed(id) ? "\n\n" + Lang.t("screen.shader.failed") : "";
            return description + failed + "\n\n" + Lang.t("screen.shader.note");
        }
    }

    /** Shader switch, then the buttons for the packs folder and for reading the packs again. */
    private void addShaderOptions() {
        this.list.addHeader(Lang.c("screen.shaders"));
        List<ShaderChoice> choices = shaderChoices();
        Identifier selected = OptimizedConfig.shader();
        ShaderChoice current = choices.stream().filter(choice -> java.util.Objects.equals(choice.id(), selected)).findFirst().orElse(null);
        if (current == null) { // selected, but no longer offered (pack removed or broken): shown until something else is picked
            current = new ShaderChoice(selected, Component.literal(String.valueOf(selected)), Lang.t("screen.shader.missing", selected));
            choices.add(current);
        }
        this.list.addBig(CycleButton.builder(ShaderChoice::title, current)
                .withValues(choices)
                .withTooltip(choice -> Tooltip.create(Component.literal(choice.tooltip())))
                .create(0, 0, 310, 20, Lang.c("screen.shader"), (button, choice) -> OptimizedConfig.setShader(choice.id())));

        Minecraft minecraft = Minecraft.getInstance();
        Button folder = Button.builder(Lang.c("screen.shaderFolder"), button -> Blaze3D.openPath(ShaderPacks.folder(minecraft.gameDirectory.toPath())))
                .tooltip(Tooltip.create(Component.literal(folderTooltip()))).width(150).build();
        Button reload = Button.builder(Lang.c("screen.shaderReload"), button -> minecraft.reloadResourcePacks().thenRun(() -> minecraft.execute(() -> {
            if (minecraft.gui.screen() == this) { // the player may have left the screen meanwhile
                this.refresh();
            }
        }))).width(150).build();
        this.list.addSmall(folder, reload);
    }

    /** Off, the built-in effects, then the effects of the packs. */
    private static List<ShaderChoice> shaderChoices() {
        List<ShaderChoice> choices = new ArrayList<>();
        choices.add(new ShaderChoice(null, Lang.c("shader.off"), Lang.t("shader.off.desc")));
        for (ShaderPacks.Effect effect : ShaderPacks.effects()) {
            String name = effect.id().getPath();
            choices.add(effect.pack() == null
                    ? new ShaderChoice(effect.id(), Lang.c("shader." + name), Lang.t("shader." + name + ".desc"))
                    : new ShaderChoice(effect.id(), Component.literal(effect.pack() + ": " + name), Lang.t("screen.shader.pack", effect.pack(), effect.id())));
        }
        return choices;
    }

    /** How to add packs, and which packs (or the folder itself) could not be used. */
    private static String folderTooltip() {
        StringBuilder text = new StringBuilder(Lang.t("screen.shaderFolder.tooltip"));
        for (ShaderPacks.Pack pack : ShaderPacks.packs()) {
            if (pack.error() != null) {
                text.append("\n\n").append(Lang.t("screen.shader.broken", pack.name(), pack.error()));
            }
        }
        return text.toString();
    }

    /** Draws the "!" badges left of the distant terrain buttons, with the warning as tooltip. */
    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractRenderState(graphics, mouseX, mouseY, a);
        if (this.list == null) {
            return;
        }
        for (AbstractWidget button : this.warned) {
            // only rows fully inside the list's visible area (rows outside keep their last drawn position)
            if (button.getY() < this.list.getY() || button.getBottom() > this.list.getBottom()) {
                continue;
            }
            int x = button.getX() - WARNING_SIZE - 6;
            int y = button.getY() + (button.getHeight() - WARNING_SIZE) / 2;
            graphics.fill(x, y, x + WARNING_SIZE, y + WARNING_SIZE, WARNING_COLOR);
            graphics.text(this.font, "!", x + (WARNING_SIZE - this.font.width("!")) / 2 + 1, y + 2, WARNING_TEXT_COLOR, false);
            if (mouseX >= x && mouseX < x + WARNING_SIZE && mouseY >= y && mouseY < y + WARNING_SIZE) {
                graphics.setTooltipForNextFrame(this.font, this.font.split(Lang.c("lod.warning"), 200), mouseX, mouseY);
            }
        }
    }

    private static Component featureLabel(Feature feature) {
        String label = feature.title();
        if (ModCompat.isBlocked(feature)) {
            label += Lang.t("screen.blocked", ModCompat.blockedBy(feature));
        } else if (OptimizedConfig.needsRestart(feature)) {
            label += Lang.t("screen.afterRestart");
        }
        return Component.literal(label);
    }

    private static Component featureTooltip(Feature feature) {
        StringBuilder text = new StringBuilder(feature.description());
        if (ModCompat.isBlocked(feature)) {
            text.append("\n\n").append(Lang.t("tooltip.blocked", ModCompat.blockedBy(feature)));
        }
        text.append("\n\n").append(Lang.t("tooltip.presets", presetsOf(feature)));
        text.append('\n').append(Lang.t(feature.visual() ? "tooltip.visual" : "tooltip.vanilla"));
        text.append('\n').append(Lang.t(feature.live() ? "tooltip.live" : "tooltip.restart"));
        if (OptimizedConfig.isOverridden(feature)) {
            text.append('\n').append(Lang.t("tooltip.overridden"));
        }
        return Component.literal(text.toString());
    }

    private static String presetsOf(Feature feature) {
        StringBuilder names = new StringBuilder();
        for (Preset preset : Preset.values()) {
            if (feature.includedIn(preset)) {
                if (!names.isEmpty()) {
                    names.append(", ");
                }
                names.append(preset.title());
            }
        }
        return names.toString();
    }
}
