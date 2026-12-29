package tickcam;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.text.Text;

/** Saves frames by GAME time, so a 5 tickrate recording plays back like 20. */
public final class Recorder {
    public static long ticks;
    public static int fps = 60;
    private static Session active;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();

    public static boolean isRecording() {
        return active != null;
    }

    public static Path folder() {
        Path dir = FabricLoader.getInstance().getGameDir().resolve("tickcam");
        try {
            Files.createDirectories(dir);
        } catch (IOException ignored) {
        }
        return dir;
    }

    public static void toggle(MinecraftClient client) {
        if (active != null) {
            stop();
        } else if (client.world != null) {
            String name = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"));
            active = new Session(fps, folder().resolve(name + ".mp4"));
            LookFilter.reset();
            // A click instead of on-screen text, so nothing extra appears in the video.
            ClickableWidget.playClickSound(client.getSoundManager());
        }
    }

    private static void stop() {
        Session s = active;
        if (s == null) return;
        active = null;
        s.stopping = true;
        s.finishIfDone();
    }

    public static void shutdown() {
        Session s = active;
        if (s != null) {
            s.pending = 0;
            stop();
        }
        IO.shutdown();
        try {
            IO.awaitTermination(60, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void say(String message) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player != null) client.player.sendMessage(Text.literal(message), true);
    }

    public static void onFrame(MinecraftClient client) {
        Session s = active;
        if (s == null) return;
        if (client.world == null || s.error != null) {
            stop();
            return;
        }
        if (client.isPaused() || client.currentScreen instanceof TickCamScreen) {
            s.lastTime = -1;
            LookFilter.reset();
            return;
        }
        if (client.currentScreen != null) LookFilter.reset();
        double now = ticks + client.getRenderTickCounter().getTickProgress(false);
        if (s.lastTime >= 0) {
            double passed = Math.max(0, now - s.lastTime);
            s.gameTicks += passed;
            LookFilter.frame(passed);
        }
        s.lastTime = now;
        long due = (long) (s.gameTicks * s.fps / 20.0) + 1;
        int copies = (int) Math.min(due - s.frames, s.fps);
        if (copies <= 0) return;
        s.frames = due;
        s.pending++;
        ScreenshotRecorder.takeScreenshot(client.getFramebuffer(), image -> s.accept(image, copies));
    }

    private static final class Session {
        final int fps;
        final Path output;
        final Semaphore slots = new Semaphore(8);
        double lastTime = -1;
        double gameTicks;
        long frames;
        int pending, width, height;
        boolean stopping, closed;
        volatile String error;
        Process process;
        OutputStream pipe;

        Session(int fps, Path output) {
            this.fps = fps;
            this.output = output;
        }

        void accept(NativeImage image, int copies) {
            try (image) {
                if (closed) return;
                if (width == 0) {
                    width = image.getWidth();
                    height = image.getHeight();
                    IO.execute(this::open);
                }
                if (image.getWidth() != width || image.getHeight() != height) {
                    error = "Window size changed";
                } else {
                    int[] pixels = image.copyPixelsArgb();
                    slots.acquireUninterruptibly();
                    IO.execute(() -> write(pixels, copies));
                }
            }
            pending--;
            finishIfDone();
        }

        void open() {
            Path local = folder().resolve("ffmpeg.exe");
            ProcessBuilder builder = new ProcessBuilder(Files.exists(local) ? local.toString() : "ffmpeg",
                    "-y", "-f", "rawvideo", "-pix_fmt", "bgra", "-s", width + "x" + height,
                    "-r", String.valueOf(fps), "-i", "-", "-vf", "crop=trunc(iw/2)*2:trunc(ih/2)*2",
                    "-c:v", "libx264", "-preset", "veryfast", "-crf", "18", "-pix_fmt", "yuv420p",
                    output.toString());
            builder.redirectErrorStream(true);
            builder.redirectOutput(folder().resolve("ffmpeg.log").toFile());
            try {
                process = builder.start();
                pipe = process.getOutputStream();
            } catch (IOException e) {
                error = "FFmpeg not found";
            }
        }

        void write(int[] pixels, int copies) {
            try {
                if (pipe == null) return;
                ByteBuffer buffer = ByteBuffer.allocate(pixels.length * 4).order(ByteOrder.LITTLE_ENDIAN);
                buffer.asIntBuffer().put(pixels);
                for (int i = 0; i < copies; i++) pipe.write(buffer.array());
            } catch (IOException e) {
                error = "FFmpeg stopped, check tickcam/ffmpeg.log";
            } finally {
                slots.release();
            }
        }

        void finishIfDone() {
            if (!stopping || pending > 0 || closed) return;
            closed = true;
            IO.execute(() -> {
                try {
                    if (pipe != null) pipe.close();
                    if (process != null && process.waitFor() != 0 && error == null) {
                        error = "Export failed, check tickcam/ffmpeg.log";
                    }
                } catch (IOException e) {
                    error = "Export failed, check tickcam/ffmpeg.log";
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                String result = process == null && error == null ? "No frames were recorded"
                        : error != null ? "TickCam: " + error : "Video saved: " + output.getFileName();
                MinecraftClient.getInstance().execute(() -> say(result));
            });
        }
    }
}
