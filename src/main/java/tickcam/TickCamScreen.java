package tickcam;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Util;

public class TickCamScreen extends Screen {
    public TickCamScreen() {
        super(Text.literal("TickCam"));
    }

    @Override
    protected void init() {
        int x = width / 2 - 100;
        int y = height / 2 - 58;
        String main = Recorder.isRecording() ? "Stop and save MP4" : "Start recording";
        addDrawableChild(ButtonWidget.builder(Text.literal(main), button -> {
            Recorder.toggle(client);
            close();
        }).dimensions(x, y, 200, 20).build());
        addDrawableChild(ButtonWidget.builder(fpsLabel(), button -> {
            if (!Recorder.isRecording()) Recorder.fps = Recorder.fps == 60 ? 30 : 60;
            button.setMessage(fpsLabel());
        }).dimensions(x, y + 24, 200, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Open videos folder"),
                button -> Util.getOperatingSystem().open(Recorder.folder()))
                .dimensions(x, y + 48, 200, 20).build());
        addDrawableChild(ButtonWidget.builder(smoothLabel(), button -> {
            LookFilter.smoothing = (LookFilter.smoothing + 1) % 3;
            button.setMessage(smoothLabel());
        }).dimensions(x, y + 72, 200, 20).build());
        addDrawableChild(ButtonWidget.builder(matchLabel(), button -> {
            LookFilter.matchSensitivity = !LookFilter.matchSensitivity;
            button.setMessage(matchLabel());
        }).dimensions(x, y + 96, 200, 20).build());
    }

    private static Text smoothLabel() {
        return Text.literal("Camera smoothing: " + new String[] {"Off", "Light", "Medium"}[LookFilter.smoothing]);
    }

    private static Text matchLabel() {
        return Text.literal("Match my sensitivity: " + (LookFilter.matchSensitivity ? "ON" : "OFF"));
    }

    private static Text fpsLabel() {
        return Text.literal("Video FPS: " + Recorder.fps);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
