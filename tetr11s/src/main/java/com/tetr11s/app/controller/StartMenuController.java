package com.tetr11s.app.controller;

import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;

import com.tetr11s.app.ScreenManager;
import com.tetr11s.app.menu.MenuEntry;
import com.tetr11s.app.menu.MenuModel;
import com.tetr11s.settings.SettingsStore;

import javafx.animation.AnimationTimer;
import javafx.application.Platform;
import javafx.css.PseudoClass;
import javafx.fxml.FXML;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.effect.BlendMode;
import javafx.scene.effect.DropShadow;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;

/**
 * 시작화면 컨트롤러 (5계층 연출 통합 관리).
 *
 * Layer 1: 철판 + TETR11S 배경(미세 진동) + 우측 하단 '크기' 버튼(크기 펄스)
 * Layer 2: 이미지 + 텍스트 메뉴 버튼 (방향키 선택 시 홀드 이미지 + 네온 글로우)
 * Layer 3: 무지개색 오버레이 (BlendMode.OVERLAY, 투명도 13% ~ 35% 왕복)
 * Layer 4: 스티커 6종 (실행 시 랜덤 애니메이션 프리셋 부여)
 * Layer 5: 가장자리 글리치 누적 캔버스 (단일 Canvas 스탬핑으로 메모리 고정)
 */
public class StartMenuController {

    private static final PseudoClass SELECTED = PseudoClass.getPseudoClass("selected");

    private static final double SCREEN_W = ScreenManager.MENU_BASE_WIDTH;
    private static final double SCREEN_H = ScreenManager.MENU_BASE_HEIGHT;
    private static final double BTN_W = 212;
    private static final double BTN_H = 40;
    // 버튼 6개를 어슷하게 엇갈려 쌓기 위한 좌우 오프셋(px)과 미세 기울기(deg)
    private static final double[] BTN_STAGGER_X = {-18, 16, -14, 20, -16, 14};
    private static final double[] BTN_STAGGER_ROT = {-2.2, 1.8, -1.5, 2.3, -1.9, 1.4};

    // Layer 1 철판 미세 진동 주기 및 강도
    private static final double JITTER_INTERVAL_SEC = 0.042;
    private static final double JITTER_NORMAL_PX = 2.6;
    private static final double JITTER_BURST_PX = 4.6;

    // Layer 3 무지개 오버레이 투명도 범위 (13% ~ 35%)
    private static final double OVERLAY_MIN_OPACITY = 0.13;
    private static final double OVERLAY_MAX_OPACITY = 0.35;

    // Layer 5 글리치 누적 스탬핑 대기 시간(5초) 및 간격 (단일 Canvas에 덮어 그려 메모리 고정)
    private static final double GLITCH_START_DELAY_SEC = 5.0;
    private static final double GLITCH_STAMP_INTERVAL_SEC = 0.55;

    private static final String ASSET_BASE = "/com/tetr11s/assets/start/";
    private static final String LABEL_ASSET_BASE = ASSET_BASE + "labels/";

    private static final Image IMG_PLATE = loadImage(ASSET_BASE + "start_0.png");
    private static final Image IMG_BTN_NORMAL = loadImage(ASSET_BASE + "start_btn.png");
    private static final Image IMG_BTN_HOLD = loadImage(ASSET_BASE + "start_btn_hold.png");
    private static final Image IMG_RAINBOW = loadImage(ASSET_BASE + "start_over.png");
    private static final Image IMG_GLITCH = loadImage(ASSET_BASE + "start_glitch.png");
    private static final Image IMG_STICKER_CHAMP = loadImage(ASSET_BASE + "sticker_0.png");
    private static final Image IMG_STICKER_BULLET = loadImage(ASSET_BASE + "sticker_1.png");
    private static final Image IMG_STICKER_UD = loadImage(ASSET_BASE + "sticker_ud.png");
    private static final Image IMG_STICKER_ENTER = loadImage(ASSET_BASE + "sticker_enter.png");
    private static final Map<String, Image[]> BUTTON_LABEL_IMAGES = Map.of(
            "normal mode", loadLabelPair("btn_normal_mode"),
            "item mode",   loadLabelPair("btn_item_mode"),
            "2 players",   loadLabelPair("btn_2_players"),
            "settings",    loadLabelPair("btn_settings"),
            "score board", loadLabelPair("btn_score_board"),
            "QUIT",        loadLabelPair("btn_quit")
    );

    private ScreenManager screenManager;

    private final MenuModel menu = new MenuModel(List.of(
            new MenuEntry("normal mode", () -> screenManager.showGame(false)),
            new MenuEntry("item mode", () -> screenManager.showGame(true)),
            new MenuEntry("2 players", this::openMultimode),
            new MenuEntry("settings", this::openSettings),
            new MenuEntry("score board", this::openScoreboard),
            new MenuEntry("QUIT", this::exitGame)
    ));

    @FXML
    private StackPane root;

    @FXML
    private ImageView plateBgView;

    @FXML
    private Label sizeLabel;

    @FXML
    private Label messageLabel;

    @FXML
    private VBox menuBox;

    @FXML
    private ImageView rainbowOverlay;

    @FXML
    private Pane stickerLayer;

    @FXML
    private Canvas glitchCanvas;

    private final List<MenuButtonNode> buttonNodes = new ArrayList<>();
    private final List<AnimatedSticker> stickers = new ArrayList<>();
    private final Random random = new Random();

    private DropShadow neonGlow;
    private AnimationTimer animator;
    private long startNanos;
    private long lastFrameNanos;
    private double jitterAccumSec;
    private double glitchAccumSec;
    private int glitchStep;

    public void setScreenManager(ScreenManager screenManager) {
        this.screenManager = screenManager;
    }

    public void showMessage(String message) {
        messageLabel.setText(message == null ? "" : message);
    }

    /** 시작화면을 떠날 때 애니메이션 타이머를 즉시 정리한다. */
    public void stop() {
        if (animator != null) {
            animator.stop();
        }
    }

    @FXML
    private void initialize() {
        // 480x640 영역 밖으로 진동 배경·스티커가 삐져나오지 않도록 클리핑
        root.setClip(new Rectangle(SCREEN_W, SCREEN_H));

        // Layer 1: 철판 + TETR11S 배경 & '크기' 버튼
        if (IMG_PLATE != null) {
            plateBgView.setImage(IMG_PLATE);
        }

        // Layer 2: 이미지 + 텍스트 메뉴 버튼 생성
        neonGlow = new DropShadow();
        neonGlow.setColor(Color.rgb(0, 245, 255, 0.95));
        neonGlow.setRadius(22);
        neonGlow.setSpread(0.45);

        for (int i = 0; i < menu.entries().size(); i++) {
            int index = i;
            MenuEntry entry = menu.entries().get(i);
            MenuButtonNode node = createMenuButton(entry.label(), index);
            buttonNodes.add(node);
            menuBox.getChildren().add(node.container);
        }
        showSelection();

        // Layer 3: 무지개색 오버레이 (BlendMode.OVERLAY)
        if (IMG_RAINBOW != null) {
            rainbowOverlay.setImage(IMG_RAINBOW);
        }
        rainbowOverlay.setBlendMode(BlendMode.OVERLAY);
        rainbowOverlay.setOpacity(OVERLAY_MIN_OPACITY);

        // Layer 4: 스티커 생성 및 랜덤 애니메이션 프리셋 부여
        setupStickers();

        // Layer 5: 초기 가장자리 글리치 1회 스탬프
        stampGlitchLayer();

        // 통합 60FPS 애니메이션 루프 시작
        startAnimationLoop();

        // 포커스 확보 및 화면 이탈(window 분리) 시 자동 타이머 정리
        root.sceneProperty().addListener((observable, oldScene, newScene) -> {
            if (newScene != null) {
                root.requestFocus();
                newScene.windowProperty().addListener((obs, oldWin, newWin) -> {
                    if (newWin == null) {
                        stop();
                    }
                });
            } else {
                stop();
            }
        });
    }

    private MenuButtonNode createMenuButton(String text, int index) {
        ImageView bgView = new ImageView(IMG_BTN_NORMAL);
        bgView.setFitWidth(BTN_W);
        bgView.setFitHeight(BTN_H);
        bgView.setPreserveRatio(false);
        bgView.setSmooth(false);

        Label label = new Label(text);
        label.getStyleClass().add("start-menu-btn-label");
        Image[] pair = BUTTON_LABEL_IMAGES.get(text);
        ImageView textImageView = null;
        if (pair != null && pair[0] != null) {
            textImageView = new ImageView(pair[0]);
            textImageView.setFitWidth(BTN_W);
            textImageView.setFitHeight(BTN_H);
            textImageView.setPreserveRatio(true);
            textImageView.setSmooth(true);
            label.setGraphic(textImageView);
            label.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        }

        StackPane container = new StackPane(bgView, label);
        container.getStyleClass().add("start-menu-btn");
        container.setPrefSize(BTN_W, BTN_H);
        container.setMinSize(BTN_W, BTN_H);
        container.setMaxSize(BTN_W, BTN_H);
        container.setTranslateX(BTN_STAGGER_X[index % BTN_STAGGER_X.length]);
        container.setRotate(BTN_STAGGER_ROT[index % BTN_STAGGER_ROT.length]);
        container.setOnMouseEntered(event -> selectIndex(index));
        container.setOnMouseClicked(event -> {
            selectIndex(index);
            menu.activate();
        });
        return new MenuButtonNode(container, bgView, label, textImageView,
                pair != null ? pair[0] : null, pair != null ? pair[1] : null);
    }

    private void selectIndex(int index) {
        while (menu.selectedIndex() != index) {
            menu.moveDown();
        }
        showSelection();
    }

    @FXML
    private void onKeyPressed(KeyEvent event) {
        switch (event.getCode()) {
            case UP -> {
                menu.moveUp();
                showSelection();
            }
            case DOWN -> {
                menu.moveDown();
                showSelection();
            }
            case ENTER -> menu.activate();
            default -> {
                return;
            }
        }
        event.consume();
    }

    private void showSelection() {
        int selected = menu.selectedIndex();
        for (int i = 0; i < buttonNodes.size(); i++) {
            MenuButtonNode node = buttonNodes.get(i);
            boolean isSelected = (i == selected);
            node.container.pseudoClassStateChanged(SELECTED, isSelected);
            node.bgView.setImage(isSelected && IMG_BTN_HOLD != null ? IMG_BTN_HOLD : IMG_BTN_NORMAL);
            if (node.textView != null) {
                node.textView.setImage(isSelected && node.selectedTextImage != null
                        ? node.selectedTextImage : node.normalTextImage);
            }
            node.container.setEffect(isSelected ? neonGlow : null);
            node.container.setScaleX(isSelected ? 1.04 : 1.0);
            node.container.setScaleY(isSelected ? 1.04 : 1.0);
        }
        messageLabel.setText("");
    }

    private void setupStickers() {
        List<StickerSpec> specs = List.of(
                new StickerSpec(IMG_STICKER_CHAMP, 178, 28, 18, 40),
                new StickerSpec(IMG_STICKER_UD, 74, 74, 126, 160),
                new StickerSpec(IMG_STICKER_ENTER, 84, 84, 198, 168),
                new StickerSpec(IMG_STICKER_BULLET, 76, 76, 22, 206),
                new StickerSpec(IMG_STICKER_BULLET, 74, 74, 368, 250),
                new StickerSpec(IMG_STICKER_BULLET, 70, 70, 326, 476)
        );

        // 실행할 때마다 프리셋 순서를 섞어 스티커마다 다양한 랜덤 움직임을 부여한다
        List<StickerPreset> presetPool = new ArrayList<>(List.of(StickerPreset.values()));
        Collections.shuffle(presetPool, random);

        for (int i = 0; i < specs.size(); i++) {
            StickerSpec spec = specs.get(i);
            if (spec.image == null) {
                continue;
            }
            ImageView view = new ImageView(spec.image);
            view.setFitWidth(spec.width);
            view.setFitHeight(spec.height);
            view.setPreserveRatio(true);
            view.setMouseTransparent(true);

            StickerPreset preset = presetPool.get(i % presetPool.size());
            AnimatedSticker sticker = new AnimatedSticker(view, spec, preset, random);
            sticker.applyTransform();
            stickers.add(sticker);
            stickerLayer.getChildren().add(view);
        }
    }

    private void startAnimationLoop() {
        startNanos = 0L;
        lastFrameNanos = 0L;
        jitterAccumSec = 0.0;
        glitchAccumSec = 0.0;

        animator = new AnimationTimer() {
            @Override
            public void handle(long now) {
                if (startNanos == 0L) {
                    startNanos = now;
                    lastFrameNanos = now;
                    return;
                }
                double elapsedSec = (now - startNanos) / 1_000_000_000.0;
                double dt = Math.min(0.05, Math.max(0.0, (now - lastFrameNanos) / 1_000_000_000.0));
                lastFrameNanos = now;

                updatePlateJitter(dt);
                updateSizePulse(elapsedSec);
                updateSelectedNeon(elapsedSec);
                updateRainbowOverlay(elapsedSec);
                updateStickers(elapsedSec, dt);
                updateGlitchAccumulation(elapsedSec, dt);
            }
        };
        animator.start();
    }

    /** Layer 1: 철판 + 타이틀 이미지 미세 기계 진동 ("드드드") */
    private void updatePlateJitter(double dt) {
        jitterAccumSec += dt;
        if (jitterAccumSec < JITTER_INTERVAL_SEC) {
            return;
        }
        jitterAccumSec = 0.0;
        boolean burst = random.nextDouble() < 0.18;
        double amp = burst ? JITTER_BURST_PX : JITTER_NORMAL_PX;
        plateBgView.setTranslateX((random.nextDouble() * 2.0 - 1.0) * amp);
        plateBgView.setTranslateY((random.nextDouble() * 2.0 - 1.0) * amp);
        plateBgView.setRotate((random.nextDouble() * 2.0 - 1.0) * (burst ? 0.45 : 0.18));
    }

    /** Layer 1: 우측 하단 '크기' 버튼이 작아졌다 커졌다 반복 */
    private void updateSizePulse(double elapsedSec) {
        double scale = 1.03 + 0.19 * Math.sin(elapsedSec * 3.1);
        sizeLabel.setScaleX(scale);
        sizeLabel.setScaleY(scale);
    }

    /** Layer 2: 선택된 버튼 1개에만 네온 발광 맥동 적용 */
    private void updateSelectedNeon(double elapsedSec) {
        double wave = 0.5 + 0.5 * Math.sin(elapsedSec * 5.2);
        neonGlow.setRadius(16.0 + 12.0 * wave);
        neonGlow.setColor(Color.rgb(
                (int) Math.round(255 * wave),
                (int) Math.round(245 * (1.0 - wave * 0.72)),
                255,
                0.95));
    }

    /** Layer 3: 무지개색 오버레이 투명도 13% ~ 35% 왕복 */
    private void updateRainbowOverlay(double elapsedSec) {
        double ratio = 0.5 + 0.5 * Math.sin(elapsedSec * 1.15);
        double opacity = OVERLAY_MIN_OPACITY + (OVERLAY_MAX_OPACITY - OVERLAY_MIN_OPACITY) * ratio;
        rainbowOverlay.setOpacity(opacity);
    }

    /** Layer 4: 랜덤 프리셋이 부여된 스티커 업데이트 */
    private void updateStickers(double elapsedSec, double dt) {
        for (AnimatedSticker sticker : stickers) {
            sticker.update(elapsedSec, dt);
        }
    }

    /** Layer 5: 5초 뒤부터 단일 Canvas에 가장자리 글리치를 점차 안쪽으로 무한 겹쳐 쌓기 */
    private void updateGlitchAccumulation(double elapsedSec, double dt) {
        if (elapsedSec < GLITCH_START_DELAY_SEC) {
            return;
        }
        glitchAccumSec += dt;
        if (glitchAccumSec < GLITCH_STAMP_INTERVAL_SEC) {
            return;
        }
        glitchAccumSec = 0.0;
        stampGlitchLayer();
    }

    private void stampGlitchLayer() {
        if (IMG_GLITCH == null || glitchCanvas == null) {
            return;
        }
        GraphicsContext gc = glitchCanvas.getGraphicsContext2D();
        int step = glitchStep++;

        // step이 커질수록 가장자리에서 중앙으로 점차 겹쳐 들어오도록 인셋과 스케일을 변화시킨다
        double progress = Math.min(1.0, step / 90.0);
        double maxInsetX = SCREEN_W * 0.36 * progress;
        double maxInsetY = SCREEN_H * 0.36 * progress;
        double insetX = step == 0 ? 0.0 : random.nextDouble() * maxInsetX;
        double insetY = step == 0 ? 0.0 : random.nextDouble() * maxInsetY;

        double drawW = Math.max(SCREEN_W * 0.28, SCREEN_W - insetX * 2.0);
        double drawH = Math.max(SCREEN_H * 0.28, SCREEN_H - insetY * 2.0);
        double offsetX = step == 0 ? 0.0 : (random.nextDouble() * 2.0 - 1.0) * (10.0 + progress * 45.0);
        double offsetY = step == 0 ? 0.0 : (random.nextDouble() * 2.0 - 1.0) * (10.0 + progress * 60.0);

        boolean flipX = step > 0 && random.nextBoolean();
        boolean flipY = step > 0 && random.nextBoolean();

        gc.save();
        gc.setGlobalAlpha(step == 0 ? 0.92 : 0.72);
        gc.translate(SCREEN_W / 2.0 + offsetX, SCREEN_H / 2.0 + offsetY);
        gc.scale(flipX ? -1.0 : 1.0, flipY ? -1.0 : 1.0);
        gc.drawImage(IMG_GLITCH, -drawW / 2.0, -drawH / 2.0, drawW, drawH);
        gc.restore();
    }

    private void openSettings() {
        stop();
        screenManager.showSettings();
    }

    private void openMultimode() {
        stop();
        try {
            screenManager.showMultimode();
        } catch (IOException e) {
            throw new RuntimeException("대전 모드 화면을 열 수 없습니다.", e);
        }
    }

    private void openScoreboard() {
        stop();
        try {
            screenManager.showScoreboard();
        } catch (IOException e) {
            throw new RuntimeException("스코어보드 화면을 열 수 없습니다.", e);
        }
    }

    private void exitGame() {
        stop();
        Platform.exit();
    }

    @FXML
    private void cycleSize() {
        double current = SettingsStore.loadScale();
        double next = current == 0.75 ? 1.0 : current == 1.0 ? 1.25 : 0.75;
        SettingsStore.saveScale(next);
        String res = ScreenManager.getResolutionText(next);
        stop();
        screenManager.refreshStartMenu("크기: " + res + " (" + next + "배)");
    }

    private static Image[] loadLabelPair(String baseName) {
        return new Image[] {
                loadImage(LABEL_ASSET_BASE + baseName + ".png"),
                loadImage(LABEL_ASSET_BASE + baseName + "_sel.png")
        };
    }

    private static Image loadImage(String resourcePath) {
        URL url = StartMenuController.class.getResource(resourcePath);
        if (url == null) {
            return null;
        }
        return new Image(url.toExternalForm());
    }

    private record MenuButtonNode(StackPane container, ImageView bgView, Label label,
                                  ImageView textView, Image normalTextImage, Image selectedTextImage) {
    }

    private record StickerSpec(Image image, double width, double height, double startX, double startY) {
    }

    /** 스티커 랜덤 애니메이션 프리셋 */
    private enum StickerPreset {
        SCREENSAVER_BOUNCE,
        ERRATIC_SPIN,
        WEIRD_SCALE,
        BOUNCE_AND_SPIN,
        ORBIT_PULSE,
        DRIFT_SURGE
    }

    private static final class AnimatedSticker {
        private final ImageView view;
        private final double width;
        private final double height;
        private final StickerPreset preset;

        private final double anchorX;
        private final double anchorY;
        private final double phase;
        private final double freqA;
        private final double freqB;
        private final double baseSpin;
        private final double orbitRadiusX;
        private final double orbitRadiusY;

        private double x;
        private double y;
        private double vx;
        private double vy;
        private double angle;
        private double scaleX = 1.0;
        private double scaleY = 1.0;

        AnimatedSticker(ImageView view, StickerSpec spec, StickerPreset preset, Random random) {
            this.view = view;
            this.width = spec.width;
            this.height = spec.height;
            this.preset = preset;
            this.anchorX = spec.startX;
            this.anchorY = spec.startY;
            this.x = spec.startX;
            this.y = spec.startY;
            this.phase = random.nextDouble() * Math.PI * 2.0;
            this.freqA = 1.1 + random.nextDouble() * 2.4;
            this.freqB = 0.7 + random.nextDouble() * 1.9;
            this.baseSpin = (random.nextBoolean() ? 1.0 : -1.0) * (45.0 + random.nextDouble() * 110.0);
            this.orbitRadiusX = 36.0 + random.nextDouble() * 68.0;
            this.orbitRadiusY = 32.0 + random.nextDouble() * 82.0;
            this.angle = (random.nextDouble() * 2.0 - 1.0) * 28.0;

            double speed = 58.0 + random.nextDouble() * 82.0;
            double dir = random.nextDouble() * Math.PI * 2.0;
            this.vx = Math.cos(dir) * speed;
            this.vy = Math.sin(dir) * speed;
        }

        void update(double t, double dt) {
            switch (preset) {
                case SCREENSAVER_BOUNCE -> {
                    stepBounce(dt);
                    angle += Math.sin(t * freqA + phase) * 18.0 * dt;
                }
                case ERRATIC_SPIN -> {
                    // 느리다 갑자기 확 돌고 반대로 꺾이는 불규칙 회전
                    double surge = Math.sin(t * freqA + phase) * Math.cos(t * freqB * 1.7);
                    angle += (baseSpin * 0.4 + baseSpin * 2.6 * surge) * dt;
                    x = clampX(anchorX + Math.sin(t * freqB + phase) * 26.0);
                    y = clampY(anchorY + Math.cos(t * freqA * 0.7 + phase) * 22.0);
                }
                case WEIRD_SCALE -> {
                    // 비대칭 찌그러짐 + 과장된 확대/축소
                    scaleX = 1.0 + 0.42 * Math.sin(t * freqA * 1.6 + phase);
                    scaleY = 1.0 + 0.42 * Math.cos(t * freqB * 1.9 + phase);
                    angle = Math.sin(t * freqB + phase) * 24.0;
                }
                case BOUNCE_AND_SPIN -> {
                    stepBounce(dt);
                    double surge = 0.5 + 1.8 * Math.abs(Math.sin(t * freqA + phase));
                    angle += baseSpin * surge * dt;
                    double pulse = 0.95 + 0.22 * Math.sin(t * freqB * 2.0 + phase);
                    scaleX = pulse;
                    scaleY = pulse;
                }
                case ORBIT_PULSE -> {
                    x = clampX(anchorX + Math.sin(t * freqA * 0.75 + phase) * orbitRadiusX);
                    y = clampY(anchorY + Math.sin(t * freqB * 1.35 + phase) * orbitRadiusY);
                    double pulse = 0.68 + 0.55 * (0.5 + 0.5 * Math.sin(t * freqA * 2.2 + phase));
                    scaleX = pulse;
                    scaleY = pulse;
                    angle += Math.sin(t * freqB + phase) * 75.0 * dt;
                }
                case DRIFT_SURGE -> {
                    double boost = 0.35 + 2.1 * Math.pow(0.5 + 0.5 * Math.sin(t * freqA * 1.3 + phase), 3);
                    stepBounce(dt * boost);
                    scaleX = 0.8 + 0.35 * Math.sin(t * freqB * 2.3 + phase);
                    scaleY = 0.8 + 0.35 * Math.sin(t * freqB * 2.3 + phase + 0.8);
                    angle += baseSpin * 0.55 * boost * dt;
                }
            }
            applyTransform();
        }

        private void stepBounce(double dt) {
            x += vx * dt;
            y += vy * dt;
            double maxX = Math.max(0.0, SCREEN_W - width);
            double maxY = Math.max(0.0, SCREEN_H - height);
            if (x < 0.0) {
                x = 0.0;
                vx = Math.abs(vx);
            } else if (x > maxX) {
                x = maxX;
                vx = -Math.abs(vx);
            }
            if (y < 0.0) {
                y = 0.0;
                vy = Math.abs(vy);
            } else if (y > maxY) {
                y = maxY;
                vy = -Math.abs(vy);
            }
        }

        private double clampX(double value) {
            return Math.max(0.0, Math.min(Math.max(0.0, SCREEN_W - width), value));
        }

        private double clampY(double value) {
            return Math.max(0.0, Math.min(Math.max(0.0, SCREEN_H - height), value));
        }

        void applyTransform() {
            view.setLayoutX(x);
            view.setLayoutY(y);
            view.setRotate(angle);
            view.setScaleX(scaleX);
            view.setScaleY(scaleY);
        }
    }
}
