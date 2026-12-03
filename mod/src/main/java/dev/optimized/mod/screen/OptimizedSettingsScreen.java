package dev.optimized.mod.screen;

import dev.optimized.mod.compat.ModCompat;
import dev.optimized.mod.config.Feature;
import dev.optimized.mod.config.OptimizedConfig;
import dev.optimized.mod.config.Preset;
import dev.optimized.mod.lang.Lang;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.Component;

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
