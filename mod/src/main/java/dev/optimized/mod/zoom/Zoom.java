package dev.optimized.mod.zoom;

import com.mojang.blaze3d.platform.InputConstants;
import dev.optimized.mod.config.OptimizedConfig;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * Zoom while a key is held (C by default, changeable in Controls), as in OptiFine: the field of view shrinks four
 * times, mouse turning slows down by the same factor and, optionally, the smooth (cinematic) camera is used. The
 * mouse wheel changes the magnification while zooming; it starts again from {@link #DEFAULT_LEVEL} each time.
 * <p>
 * The magnification eases in and out over about a tenth of a second. Everything here runs on the render thread.
 */
public final class Zoom {
    public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("forza_optimizer", "main"));
    public static final KeyMapping KEY = new KeyMapping("key.forza_optimizer.zoom", InputConstants.KEY_C, CATEGORY);

    static final float DEFAULT_LEVEL = 4.0F;
    static final float MIN_LEVEL = 1.5F;
    static final float MAX_LEVEL = 50.0F;
    /** Each wheel step multiplies or divides the magnification by this. */
    static final float WHEEL_STEP = 1.25F;
    /** How fast the shown magnification follows the target, per second (exponential easing). */
    private static final float EASING_RATE = 20.0F;

    private static float target = DEFAULT_LEVEL;
    /** Wheel movement not yet turned into whole steps (touchpads and free-spinning wheels send fractions of a step). */
    private static double scrollRemainder;
    private static float shown = 1.0F;
    private static long lastFrameNanos;

    private Zoom() {
    }

    private static boolean held() {
        return KEY.isDown() && Minecraft.getInstance().gui.screen() == null;
    }

    /** The field of view for this frame: {@code fov} divided by the current magnification. */
    public static float apply(float fov) {
        long now = System.nanoTime();
        float seconds = lastFrameNanos == 0L ? 0.0F : Math.min((now - lastFrameNanos) / 1.0e9F, 0.25F);
        lastFrameNanos = now;
        boolean held = held();
        if (!held) {
            target = DEFAULT_LEVEL;
            scrollRemainder = 0.0;
        }
        float goal = held ? target : 1.0F;
        shown = goal + (shown - goal) * (float) Math.exp(-EASING_RATE * seconds);
        if (Math.abs(shown - goal) < 0.001F) {
            shown = goal;
        }
        return fov / shown;
    }

    /** Mouse turning is scaled by this, so the view moves across the screen at the usual speed when zoomed in. */
    public static double turnScale() {
        return 1.0 / shown;
    }

    /** Whether the smooth camera is used right now (zooming with that setting on). */
    public static boolean smoothCamera() {
        return held() && OptimizedConfig.zoomSmoothCamera();
    }

    /**
     * Called for mouse wheel input in game. While zooming, the wheel changes the magnification by one
     * {@link #WHEEL_STEP} per whole wheel step (fractions add up, as the game does for the hotbar) and returns true, so
     * the hotbar is left alone.
     */
    public static boolean onScroll(double amount) {
        if (!held()) {
            return false;
        }
        if (Math.signum(amount) != Math.signum(scrollRemainder)) {
            scrollRemainder = 0.0; // direction changed: start counting again
        }
        scrollRemainder += amount;
        int steps = (int) scrollRemainder;
        scrollRemainder -= steps;
        target = Mth.clamp(target * (float) Math.pow(WHEEL_STEP, steps), MIN_LEVEL, MAX_LEVEL);
        return true;
    }
}
