package tickcam;

import net.minecraft.client.MinecraftClient;

/** Changes ONLY mouse look while recording. Movement, jumping and animations stay vanilla. */
public final class LookFilter {
    public static int smoothing = 1; // 0 off, 1 light, 2 medium
    public static boolean matchSensitivity = true;
    private static final double[] SECONDS = {0, 0.035, 0.07}; // measured in video time
    private static double alpha = 1;
    private static double pendingX, pendingY;

    static void frame(double ticksPassed) {
        alpha = smoothing == 0 ? 1 : 1 - Math.exp(-(ticksPassed / 20.0) / SECONDS[smoothing]);
    }

    static void reset() {
        pendingX = 0;
        pendingY = 0;
    }

    private static boolean applies(Object entity) {
        MinecraftClient client = MinecraftClient.getInstance();
        return Recorder.isRecording() && client.world != null && entity == client.player && client.currentScreen == null;
    }

    // At tickrate 5 the video runs 4x faster than you played, so turn 4x less.
    private static double scale() {
        if (!matchSensitivity) return 1;
        return Math.min(1.0, MinecraftClient.getInstance().world.getTickManager().getTickRate() / 20.0);
    }

    public static double x(Object entity, double delta) {
        if (!applies(entity)) return delta;
        pendingX += delta * scale();
        double out = pendingX * alpha;
        pendingX -= out;
        return out;
    }

    public static double y(Object entity, double delta) {
        if (!applies(entity)) return delta;
        pendingY += delta * scale();
        double out = pendingY * alpha;
        pendingY -= out;
        return out;
    }
}
