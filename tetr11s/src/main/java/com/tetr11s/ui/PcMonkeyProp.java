package com.tetr11s.ui;

import java.net.URL;

import javafx.animation.AnimationTimer;
import javafx.geometry.Pos;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;

/**
 * 구석에서 회전하는 레트로 황금 PC(pc_0~pc_8)와 그 앞에서 2프레임 각도 반복으로
 * 뚝딱거리는 원숭이(monkey.png) 장식 컴포넌트.
 *
 * AI가 조종하는 보드에서는 showMonkey=false로 원숭이를 제외한다.
 */
public class PcMonkeyProp extends StackPane {

    private static final String ASSET_BASE = "/com/tetr11s/assets/";
    private static final int PC_FRAME_COUNT = 9;
    private static final long PC_FRAME_MS = 115L;
    private static final long MONKEY_FRAME_MS = 220L;

    private static final double MONKEY_ANGLE_FRAME_0 = -10.0;
    private static final double MONKEY_ANGLE_FRAME_1 = 11.0;

    private static final Image[] PC_FRAMES = loadPcFrames();
    private static final Image MONKEY_IMAGE = loadImage(ASSET_BASE + "monkey.png");

    private final ImageView pcView;
    private final ImageView monkeyView;
    private final double baseMonkeyY;

    private int pcFrameIndex;
    private int monkeyFrameIndex;
    private long pcAccumMs;
    private long monkeyAccumMs;
    private long lastNanos;
    private AnimationTimer timer;

    public PcMonkeyProp(double size, boolean showMonkey, boolean mirrorHorizontal) {
        this.pcView = new ImageView(PC_FRAMES[0]);
        pcView.setFitWidth(size);
        pcView.setFitHeight(size);
        pcView.setPreserveRatio(true);
        pcView.setSmooth(true);
        pcView.setMouseTransparent(true);

        this.monkeyView = new ImageView(MONKEY_IMAGE);
        double monkeySize = size * 0.72;
        monkeyView.setFitWidth(monkeySize);
        monkeyView.setFitHeight(monkeySize);
        monkeyView.setPreserveRatio(true);
        monkeyView.setSmooth(true);
        monkeyView.setMouseTransparent(true);

        this.baseMonkeyY = size * 0.22;
        monkeyView.setTranslateX(-size * 0.08);
        monkeyView.setTranslateY(baseMonkeyY);
        monkeyView.setRotate(MONKEY_ANGLE_FRAME_0);

        setAlignment(Pos.CENTER);
        setPrefSize(size, size * 1.15);
        setMinSize(size, size * 1.15);
        setMaxSize(size, size * 1.15);
        setMouseTransparent(true);
        if (mirrorHorizontal) {
            setScaleX(-1);
        }

        getChildren().addAll(pcView, monkeyView);
        setMonkeyVisible(showMonkey);
        bindLifecycle();
    }

    /** AI가 보드를 잡고 있는 플레이어 제목인지 판별한다. */
    public static boolean isAiTitle(String title) {
        if (title == null) {
            return false;
        }
        String trimmed = title.trim().toUpperCase();
        return trimmed.equals("AI")
                || trimmed.startsWith("AI ")
                || trimmed.startsWith("AI(")
                || trimmed.startsWith("AI-")
                || trimmed.startsWith("AI_");
    }

    public void setMonkeyVisible(boolean visible) {
        monkeyView.setVisible(visible);
        monkeyView.setManaged(visible);
    }

    public boolean isMonkeyVisible() {
        return monkeyView.isVisible();
    }

    public int currentPcFrame() {
        return pcFrameIndex;
    }

    public int currentMonkeyFrame() {
        return monkeyFrameIndex;
    }

    public double currentMonkeyAngle() {
        return monkeyView.getRotate();
    }

    /** 경과 시간(ms)만큼 PC 회전 프레임과 원숭이 2프레임 각도를 진행한다. */
    public void advance(long elapsedMs) {
        if (elapsedMs <= 0) {
            return;
        }
        pcAccumMs += elapsedMs;
        if (pcAccumMs >= PC_FRAME_MS) {
            long steps = pcAccumMs / PC_FRAME_MS;
            pcAccumMs %= PC_FRAME_MS;
            pcFrameIndex = (int) ((pcFrameIndex + steps) % PC_FRAME_COUNT);
            if (PC_FRAMES[pcFrameIndex] != null) {
                pcView.setImage(PC_FRAMES[pcFrameIndex]);
            }
        }

        if (monkeyView.isVisible()) {
            monkeyAccumMs += elapsedMs;
            if (monkeyAccumMs >= MONKEY_FRAME_MS) {
                long toggles = monkeyAccumMs / MONKEY_FRAME_MS;
                monkeyAccumMs %= MONKEY_FRAME_MS;
                if ((toggles & 1L) != 0L) {
                    monkeyFrameIndex ^= 1;
                    applyMonkeyPose();
                }
            }
        }
    }

    private void applyMonkeyPose() {
        if (monkeyFrameIndex == 0) {
            monkeyView.setRotate(MONKEY_ANGLE_FRAME_0);
            monkeyView.setTranslateY(baseMonkeyY - 2.0);
        } else {
            monkeyView.setRotate(MONKEY_ANGLE_FRAME_1);
            monkeyView.setTranslateY(baseMonkeyY + 3.0);
        }
    }

    public void start() {
        if (timer == null) {
            timer = new AnimationTimer() {
                @Override
                public void handle(long now) {
                    if (lastNanos == 0L) {
                        lastNanos = now;
                        return;
                    }
                    long elapsedMs = Math.min(200L, (now - lastNanos) / 1_000_000L);
                    lastNanos = now;
                    advance(elapsedMs);
                }
            };
        }
        lastNanos = 0L;
        timer.start();
    }

    public void stop() {
        if (timer != null) {
            timer.stop();
        }
    }

    private void bindLifecycle() {
        sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (newScene != null) {
                start();
                attachWindowLifecycle(newScene.getWindow());
                newScene.windowProperty().addListener((wObs, oldWin, newWin) -> {
                    if (newWin == null) {
                        stop();
                    } else {
                        attachWindowLifecycle(newWin);
                    }
                });
            } else {
                stop();
            }
        });
    }

    private void attachWindowLifecycle(javafx.stage.Window window) {
        if (window == null) {
            return;
        }
        window.showingProperty().addListener((sObs, wasShowing, isShowing) -> {
            if (!isShowing) {
                stop();
            }
        });
    }

    private static Image[] loadPcFrames() {
        Image[] frames = new Image[PC_FRAME_COUNT];
        for (int i = 0; i < PC_FRAME_COUNT; i++) {
            frames[i] = loadImage(ASSET_BASE + "pc_" + i + ".png");
        }
        return frames;
    }

    private static Image loadImage(String resourcePath) {
        URL url = PcMonkeyProp.class.getResource(resourcePath);
        return url == null ? null : new Image(url.toExternalForm());
    }
}
