package com.tetr11s.settings;

import java.net.URL;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.function.Consumer;

import com.tetr11s.app.ScreenManager;
import com.tetr11s.audio.BgmManager;
import com.tetr11s.audio.BgmTrack;
import com.tetr11s.game.Difficulty;
import com.tetr11s.game.controller.BattleKeyBindings;
import com.tetr11s.game.controller.GameAction;
import com.tetr11s.game.controller.PlayerInput;
import com.tetr11s.game.tetromino.Cell;
import com.tetr11s.game.tetromino.Tetromino;
import com.tetr11s.score.ScoreStore;
import com.tetr11s.ui.UiSkin;

import javafx.animation.AnimationTimer;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.css.PseudoClass;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Control;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.ToggleButton;
import javafx.scene.effect.BlendMode;
import javafx.scene.effect.DisplacementMap;
import javafx.scene.effect.FloatMap;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.media.AudioEqualizer;
import javafx.scene.media.EqualizerBand;
import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;

/**
 * 설정 화면 (기준 크기 740x660).
 *
 * 진입 시 철판 셔터가 닫힌 상태에서 긁히며 올라가는 연출과 효과음(2초부터 재생)을 거쳐
 * CRT 녹색 터미널 설정창이 드러난다.
 * 왼쪽 5개 탭(디스플레이 · 게임 · 키 설정 · 기타 · 크레딧) 중 선택된 탭의 설정만 표시하며,
 * 방향키(상/하/좌/우)·Enter·Esc 및 마우스 조작을 모두 지원한다.
 */
public class SettingsView extends StackPane {

    public static final double BASE_WIDTH = 740;
    public static final double BASE_HEIGHT = 660;

    // set_crt.png(1480x1320 -> 740x660) 패턴 기준 안전 화면 영역
    private static final double TOP_SCREEN_X = 64;
    private static final double TOP_SCREEN_Y = 24;
    private static final double TOP_SCREEN_W = 618;
    private static final double TOP_SCREEN_H = 74;

    private static final double BOT_SCREEN_X = 64;
    private static final double BOT_SCREEN_Y = 194;
    private static final double BOT_SCREEN_W = 612;
    private static final double BOT_SCREEN_H = 434;

    private static final double SAMPLE_CELL_SIZE = 14;
    private static final double TAB_COLUMN_WIDTH = 104;

    private static final String[] TAB_NAMES = {"디스플레이", "게임", "키 설정", "기타", "크레딧"};

    private static final String ASSET_SET_BASE = "/com/tetr11s/assets/set/";
    private static final String SHUTTER_SFX_RESOURCE =
            "/com/tetr11s/assets/sounds/freesound_community-closing-metal-door-44280.mp3";

    private static final Image IMG_CRT = loadImage(ASSET_SET_BASE + "set_crt.png");
    private static final Image IMG_MON = loadImage(ASSET_SET_BASE + "set_mon.png");
    private static final Image IMG_SHUTTER = loadImage(ASSET_SET_BASE + "set_shutter.png");

    // 아주 약한 CRT 어안렌즈 굴곡 계수
    private static final double FISHEYE_STRENGTH = 0.008;
    private static final double TICKER_SPEED_PX_PER_SEC = 38.0;
    private static final String TICKER_TEXT =
            "블럭을 클릭 후 좌우 드래그: 색조   ·   상하 드래그: 명도   ·   휠 스크롤: 채도          ";

    private static final PseudoClass HELD = PseudoClass.getPseudoClass("held");
    private static final PseudoClass ACTIVE_TAB = PseudoClass.getPseudoClass("active-tab");
    private static final PseudoClass ACTIVE_CHOICE = PseudoClass.getPseudoClass("active-choice");

    private final DefaultPalette palette;
    private final KeyBindings bindings;
    private final BattleKeyBindings battleBindings;
    private final Runnable onBack;
    private final Consumer<Double> onScaleChanged;

    private final Canvas samples = new Canvas(TOP_SCREEN_W, TOP_SCREEN_H);
    private final List<Button> tabButtons = new ArrayList<>();
    private final List<Node> tabPanels = new ArrayList<>();
    private final List<List<List<Control>>> tabFocusRows = new ArrayList<>();

    private final Map<GameAction, Button> keyButtons = new EnumMap<>(GameAction.class);
    private final Map<GameAction, Button> p1BattleButtons = new EnumMap<>(GameAction.class);
    private final Map<GameAction, Button> p2BattleButtons = new EnumMap<>(GameAction.class);
    private final Map<GameAction, String> actionLabels = Map.of(
            GameAction.MOVE_LEFT, "← 왼쪽 이동",
            GameAction.MOVE_RIGHT, "→ 오른쪽 이동",
            GameAction.SOFT_DROP, "↓ 소프트드롭",
            GameAction.HARD_DROP, "하드드롭",
            GameAction.ROTATE_CW, "시계 회전",
            GameAction.HOLD, "홀드",
            GameAction.PAUSE, "일시정지",
            GameAction.QUIT, "종료");

    private StackPane screenStack;
    private StackPane tabContentHost;
    private ScrollPane keyScrollPane;
    private ImageView shutterView;

    // UI 동기화용 컨트롤 참조
    private CheckBox colorblindCheck;
    private ComboBox<String> colorPresetCombo;
    private Button scaleSmallBtn;
    private Button scaleNormalBtn;
    private Button scaleLargeBtn;
    private Button diffEasyBtn;
    private Button diffNormalBtn;
    private Button diffHardBtn;
    private CheckBox bugModeCheck;
    private ComboBox<String> keyPresetCombo;
    private CheckBox keyResetConfirmCheck;
    private CheckBox scoreResetConfirmCheck;
    private CheckBox allResetConfirmCheck;
    private Slider volumeSlider;
    private Label volumeValueLabel;
    private ToggleButton muteToggle;
    private Button bgmTetrisBtn;
    private Button bgmYellowForestBtn;
    private Label footerStatusLabel;
    private Button backButton;

    // 키보드 / 마우스 통합 포커스 상태
    private int activeTab = 0;
    private boolean inTabList = true;
    private int focusRow = 0;
    private int focusCol = 0;
    private Node hoveredNode;

    // 키 캡처 상태
    private GameAction capturingAction;
    private PlayerInput capturingBattleInput;
    private boolean suppressNextKeyRelease;
    private boolean syncingUi;

    // 블록 미리보기 드래그 상태
    private int selectedIndex = -1;
    private double lastX;
    private double lastY;

    // 연출 리소스 (뉴스 속보 티커, 셔터 타임라인, 효과음 플레이어)
    private AnimationTimer tickerTimer;
    private Timeline shutterTimeline;
    private MediaPlayer shutterPlayer;
    private boolean stopped;

    public SettingsView(DefaultPalette palette, KeyBindings bindings, Runnable onBack) {
        this(palette, bindings, new BattleKeyBindings(), onBack, ignored -> { }, true);
    }

    public SettingsView(DefaultPalette palette, KeyBindings bindings, Runnable onBack,
                        Consumer<Double> onScaleChanged) {
        this(palette, bindings, new BattleKeyBindings(), onBack, onScaleChanged, true);
    }

    public SettingsView(DefaultPalette palette, KeyBindings bindings, BattleKeyBindings battleBindings,
                        Runnable onBack, Consumer<Double> onScaleChanged) {
        this(palette, bindings, battleBindings, onBack, onScaleChanged, true);
    }

    public SettingsView(DefaultPalette palette, KeyBindings bindings, BattleKeyBindings battleBindings,
                        Runnable onBack, Consumer<Double> onScaleChanged, boolean playShutter) {
        this.palette = Objects.requireNonNull(palette, "palette");
        this.bindings = Objects.requireNonNull(bindings, "bindings");
        this.battleBindings = Objects.requireNonNull(battleBindings, "battleBindings");
        this.onBack = Objects.requireNonNull(onBack, "onBack");
        this.onScaleChanged = onScaleChanged;

        getStylesheets().add(getClass().getResource("/com/tetr11s/css/settings.css").toExternalForm());
        getStyleClass().add("settings-view");
        setStyle("-fx-font-family: 'Gulim', 'Dotum', 'Malgun Gothic';");

        setPrefSize(BASE_WIDTH, BASE_HEIGHT);
        setMinSize(BASE_WIDTH, BASE_HEIGHT);
        setMaxSize(BASE_WIDTH, BASE_HEIGHT);
        setClip(new Rectangle(BASE_WIDTH, BASE_HEIGHT));
        setFocusTraversable(true);

        buildSceneLayers(playShutter);

        // 1) 키 입력 캡처 최우선 필터 (키 변경 대기 중일 때 모든 키 가로채기)
        addEventFilter(KeyEvent.KEY_PRESSED, this::handleCapturingKeyPressed);
        addEventFilter(KeyEvent.KEY_RELEASED, this::handleCapturingKeyReleased);
        // 2) 방향키 / Enter / Esc 터미널 네비게이션
        addEventFilter(KeyEvent.KEY_PRESSED, this::handleTerminalNavigation);

        switchTab(0, true);
        refreshUi();

        if (playShutter) {
            startShutterOpenSequence();
        }
    }

    private void buildSceneLayers(boolean playShutter) {
        // 1. 기본 배경 + CRT 내부 UI 레이어
        Pane uiLayer = new Pane();
        uiLayer.getStyleClass().add("crt-ui-layer");
        uiLayer.setPrefSize(BASE_WIDTH, BASE_HEIGHT);
        uiLayer.setMinSize(BASE_WIDTH, BASE_HEIGHT);
        uiLayer.setMaxSize(BASE_WIDTH, BASE_HEIGHT);

        StackPane topSlot = createTopPreviewSlot();
        topSlot.setLayoutX(TOP_SCREEN_X);
        topSlot.setLayoutY(TOP_SCREEN_Y);

        BorderPane bottomTerminal = createBottomTerminal();
        bottomTerminal.setLayoutX(BOT_SCREEN_X);
        bottomTerminal.setLayoutY(BOT_SCREEN_Y);

        uiLayer.getChildren().addAll(topSlot, bottomTerminal);

        // 2. CRT 도트/스캔라인 + 모니터 유리 발광닷지 + 오버레이 합성 스택
        screenStack = new StackPane();
        screenStack.setPrefSize(BASE_WIDTH, BASE_HEIGHT);
        screenStack.setMinSize(BASE_WIDTH, BASE_HEIGHT);
        screenStack.setMaxSize(BASE_WIDTH, BASE_HEIGHT);
        screenStack.getChildren().add(uiLayer);

        if (IMG_CRT != null) {
            // 클립스튜디오 선명한 라이트(7%)와 유사한 미세 CRT 도트/스캔라인 질감
            ImageView crtView = createOverlayImageView(IMG_CRT, BlendMode.HARD_LIGHT, 0.12);
            screenStack.getChildren().add(crtView);
        }
        if (IMG_MON != null) {
            // 클립스튜디오 발광 닷지 100% -> 오버레이 100% 차례로 합성
            ImageView monDodge = createOverlayImageView(IMG_MON, BlendMode.COLOR_DODGE, 1.0);
            ImageView monOverlay = createOverlayImageView(IMG_MON, BlendMode.OVERLAY, 1.0);
            screenStack.getChildren().addAll(monDodge, monOverlay);
        }

        getChildren().add(screenStack);

        // 3. 최상단 철판 셔터 레이어
        if (IMG_SHUTTER != null) {
            shutterView = new ImageView(IMG_SHUTTER);
            shutterView.setFitWidth(BASE_WIDTH);
            shutterView.setFitHeight(BASE_HEIGHT);
            shutterView.setPreserveRatio(false);
            shutterView.setVisible(playShutter);
            shutterView.setMouseTransparent(!playShutter);
            getChildren().add(shutterView);
        }
    }

    private static ImageView createOverlayImageView(Image image, BlendMode mode, double opacity) {
        ImageView view = new ImageView(image);
        view.setFitWidth(BASE_WIDTH);
        view.setFitHeight(BASE_HEIGHT);
        view.setPreserveRatio(false);
        view.setMouseTransparent(true);
        view.setBlendMode(mode);
        view.setOpacity(opacity);
        return view;
    }

    // 상단 CRT 슬롯: 테트로미노 7종 미리보기 (영역 밖으로 절대 빠져나가지 않도록 클리핑)
    private StackPane createTopPreviewSlot() {
        samples.getStyleClass().add("tetromino-preview");
        samples.setOnMousePressed(this::selectSample);
        samples.setOnMouseDragged(this::adjustSelectedColor);
        samples.setOnScroll(event -> {
            if (selectedIndex < 0) {
                return;
            }
            Tetromino type = Tetromino.values()[selectedIndex];
            Color color = palette.getColor(type);
            double saturation = clamp(color.getSaturation() + event.getDeltaY() / 500.0);
            palette.setColor(type, Color.hsb(color.getHue(), saturation, color.getBrightness()));
            refreshUi();
        });

        StackPane slot = new StackPane(samples);
        slot.setPrefSize(TOP_SCREEN_W, TOP_SCREEN_H);
        slot.setMinSize(TOP_SCREEN_W, TOP_SCREEN_H);
        slot.setMaxSize(TOP_SCREEN_W, TOP_SCREEN_H);

        Rectangle clip = new Rectangle(TOP_SCREEN_W, TOP_SCREEN_H);
        clip.setArcWidth(14);
        clip.setArcHeight(14);
        slot.setClip(clip);
        return slot;
    }

    // 하단 CRT 터미널 전체 (왼쪽 5탭 + 오른쪽 선택 탭 내용 + 하단 뉴스속보 티커 + 안내문구/돌아가기)
    private BorderPane createBottomTerminal() {
        BorderPane terminal = new BorderPane();
        terminal.getStyleClass().add("crt-terminal");
        terminal.setPrefSize(BOT_SCREEN_W, BOT_SCREEN_H);
        terminal.setMinSize(BOT_SCREEN_W, BOT_SCREEN_H);
        terminal.setMaxSize(BOT_SCREEN_W, BOT_SCREEN_H);
        terminal.setPadding(new Insets(14, 16, 10, 16));

        Rectangle clip = new Rectangle(BOT_SCREEN_W, BOT_SCREEN_H);
        clip.setArcWidth(22);
        clip.setArcHeight(22);
        terminal.setClip(clip);

        // 아주 약한 어안렌즈(배럴 굴곡) 적용
        terminal.setEffect(createSubtleFisheyeEffect(BOT_SCREEN_W, BOT_SCREEN_H));

        terminal.setCenter(createMainArea());
        terminal.setBottom(createBottomBar());
        return terminal;
    }

    private static DisplacementMap createSubtleFisheyeEffect(double width, double height) {
        int mapW = Math.max(64, (int) Math.round(width / 4.0));
        int mapH = Math.max(48, (int) Math.round(height / 4.0));
        FloatMap floatMap = new FloatMap(mapW, mapH);
        for (int y = 0; y < mapH; y++) {
            double ny = (y / (mapH - 1.0)) * 2.0 - 1.0;
            for (int x = 0; x < mapW; x++) {
                double nx = (x / (mapW - 1.0)) * 2.0 - 1.0;
                double r2 = nx * nx + ny * ny;
                // 미세한 CRT 브라운관 볼록 굴곡 (가장자리 기준 약 3~4px)
                double dx = (nx * FISHEYE_STRENGTH * r2) * 0.5;
                double dy = (ny * FISHEYE_STRENGTH * r2) * 0.5;
                floatMap.setSamples(x, y, (float) dx, (float) dy);
            }
        }
        DisplacementMap map = new DisplacementMap(floatMap);
        map.setScaleX(1.0);
        map.setScaleY(1.0);
        map.setWrap(false);
        return map;
    }

    private HBox createMainArea() {
        VBox tabColumn = new VBox(2);
        tabColumn.getStyleClass().add("settings-tabs");
        tabColumn.setAlignment(Pos.TOP_CENTER);
        tabColumn.setMinWidth(TAB_COLUMN_WIDTH);
        tabColumn.setPrefWidth(TAB_COLUMN_WIDTH);
        tabColumn.setMaxWidth(TAB_COLUMN_WIDTH);

        for (int i = 0; i < TAB_NAMES.length; i++) {
            int tabIndex = i;
            Button tab = new Button(TAB_NAMES[i]);
            tab.getStyleClass().add("settings-tab");
            tab.setFocusTraversable(false);
            tab.setMaxWidth(Double.MAX_VALUE);
            tab.setOnAction(event -> {
                switchTab(tabIndex, true);
                requestFocus();
            });
            attachHoverHighlight(tab);
            tabButtons.add(tab);
            tabColumn.getChildren().add(tab);

            if (i < TAB_NAMES.length - 1) {
                Label divider = new Label("---");
                divider.getStyleClass().add("tab-divider");
                tabColumn.getChildren().add(divider);
            }
        }

        // 각 탭 패널 및 해당 탭의 키보드 포커스 행 목록 구성
        tabPanels.clear();
        tabFocusRows.clear();

        List<List<Control>> displayRows = new ArrayList<>();
        tabPanels.add(createDisplayTab(displayRows));
        tabFocusRows.add(displayRows);

        List<List<Control>> gameRows = new ArrayList<>();
        tabPanels.add(createGameTab(gameRows));
        tabFocusRows.add(gameRows);

        List<List<Control>> keyRows = new ArrayList<>();
        tabPanels.add(createKeyTab(keyRows));
        tabFocusRows.add(keyRows);

        List<List<Control>> otherRows = new ArrayList<>();
        tabPanels.add(createOtherTab(otherRows));
        tabFocusRows.add(otherRows);

        List<List<Control>> creditRows = new ArrayList<>();
        tabPanels.add(createCreditsTab());
        tabFocusRows.add(creditRows);

        tabContentHost = new StackPane();
        tabContentHost.getStyleClass().add("tab-content-host");
        tabContentHost.setAlignment(Pos.TOP_LEFT);
        tabContentHost.setMinWidth(0);
        tabContentHost.setMinHeight(0);
        HBox.setHgrow(tabContentHost, Priority.ALWAYS);

        HBox area = new HBox(16, tabColumn, tabContentHost);
        area.getStyleClass().add("settings-main");
        area.setAlignment(Pos.TOP_LEFT);
        return area;
    }

    // 1. 디스플레이 탭
    private VBox createDisplayTab(List<List<Control>> rows) {
        VBox panel = tabPanel();

        colorblindCheck = terminalCheckBox("## 블럭 설정색상 커스텀 사용");
        colorblindCheck.setSelected(palette.isColorblindMode());
        colorblindCheck.setOnAction(event -> {
            if (syncingUi) {
                return;
            }
            palette.setColorblindMode(colorblindCheck.isSelected());
            refreshUi();
            setFooterStatus(colorblindCheck.isSelected() ? "커스텀 블록 색상을 사용합니다." : "기본 표준 색상을 사용합니다.");
        });
        registerControl(colorblindCheck, 0, rows.size(), 0);
        rows.add(List.of(colorblindCheck));
        panel.getChildren().add(colorblindCheck);

        // 색맹 / 컬러 프리셋
        VBox presetBlock = new VBox(6);
        presetBlock.getChildren().add(headingLabel("## 색맹 / 컬러 프리셋"));

        colorPresetCombo = presetCombo(false);
        colorPresetCombo.setOnAction(event -> {
            if (syncingUi) {
                return;
            }
            if ("추가".equals(colorPresetCombo.getValue())) {
                colorPresetCombo.getItems().remove("추가");
                colorPresetCombo.setValue("새 프리셋");
                colorPresetCombo.getEditor().selectAll();
                return;
            }
            String selected = currentComboText(colorPresetCombo);
            if (colorblindPreset(selected) != null) {
                loadColorPreset(selected);
            }
        });
        Button loadBtn = terminalButton("불러오기");
        Button overwriteBtn = terminalButton("덮어쓰기");
        loadBtn.setOnAction(event -> loadColorPreset(currentComboText(colorPresetCombo)));
        overwriteBtn.setOnAction(event -> {
            String target = currentComboText(colorPresetCombo);
            if (saveColorPreset(target)) {
                String normalized = normalizePresetName(target);
                addPresetItem(colorPresetCombo, normalized);
                loadColorPreset(normalized);
            }
        });
        int presetRowIdx = rows.size();
        registerControl(colorPresetCombo, 0, presetRowIdx, 0);
        registerControl(loadBtn, 0, presetRowIdx, 1);
        registerControl(overwriteBtn, 0, presetRowIdx, 2);
        rows.add(List.of(colorPresetCombo, loadBtn, overwriteBtn));

        HBox presetRow = new HBox(10, colorPresetCombo, loadBtn, overwriteBtn);
        presetRow.setAlignment(Pos.CENTER_LEFT);
        presetBlock.getChildren().add(presetRow);
        panel.getChildren().add(presetBlock);

        // 화면 해상도 (버튼화: 작게 * 보통 * 크게)
        VBox scaleBlock = new VBox(6);
        scaleBlock.getChildren().add(headingLabel("## 화면 해상도"));

        scaleSmallBtn = choiceButton("작게", () -> applyScaleChoice(0.75, "작게"));
        scaleNormalBtn = choiceButton("보통", () -> applyScaleChoice(1.0, "보통"));
        scaleLargeBtn = choiceButton("크게", () -> applyScaleChoice(1.25, "크게"));

        int scaleRowIdx = rows.size();
        registerControl(scaleSmallBtn, 0, scaleRowIdx, 0);
        registerControl(scaleNormalBtn, 0, scaleRowIdx, 1);
        registerControl(scaleLargeBtn, 0, scaleRowIdx, 2);
        rows.add(List.of(scaleSmallBtn, scaleNormalBtn, scaleLargeBtn));

        HBox scaleRow = new HBox(8, scaleSmallBtn, starSeparator(), scaleNormalBtn, starSeparator(), scaleLargeBtn);
        scaleRow.setAlignment(Pos.CENTER_LEFT);
        scaleBlock.getChildren().add(scaleRow);
        panel.getChildren().add(scaleBlock);

        return panel;
    }

    // 2. 게임 탭
    private VBox createGameTab(List<List<Control>> rows) {
        VBox panel = tabPanel();

        VBox diffBlock = new VBox(6);
        diffBlock.getChildren().add(headingLabel("## 난이도"));

        diffEasyBtn = choiceButton("EASY", () -> applyDifficultyChoice(Difficulty.EASY));
        diffNormalBtn = choiceButton("NORMAL", () -> applyDifficultyChoice(Difficulty.NORMAL));
        diffHardBtn = choiceButton("HARD", () -> applyDifficultyChoice(Difficulty.HARD));

        int diffRowIdx = rows.size();
        registerControl(diffEasyBtn, 1, diffRowIdx, 0);
        registerControl(diffNormalBtn, 1, diffRowIdx, 1);
        registerControl(diffHardBtn, 1, diffRowIdx, 2);
        rows.add(List.of(diffEasyBtn, diffNormalBtn, diffHardBtn));

        HBox diffRow = new HBox(8, diffEasyBtn, starSeparator(), diffNormalBtn, starSeparator(), diffHardBtn);
        diffRow.setAlignment(Pos.CENTER_LEFT);
        diffBlock.getChildren().add(diffRow);
        panel.getChildren().add(diffBlock);

        // 릴리즈 빌드에서는 테스트용 "템전 버그판" 토글을 숨긴다 (다시 쓰려면 아래 주석을 풀고 ScreenManager.showGame도 같이 되돌린다)
        // VBox bugBlock = new VBox(4);
        // bugModeCheck = terminalCheckBox("## 템전 버그판");
        // bugModeCheck.setSelected(SettingsStore.loadItemBugMode());
        // bugModeCheck.setOnAction(event -> {
        //     if (syncingUi) {
        //         return;
        //     }
        //     SettingsStore.saveItemBugMode(bugModeCheck.isSelected());
        //     refreshUi();
        //     setFooterStatus(bugModeCheck.isSelected() ? "아이템 버그판 모드를 켰습니다." : "아이템 버그판 모드를 껐습니다.");
        // });
        // registerControl(bugModeCheck, 1, rows.size(), 0);
        // rows.add(List.of(bugModeCheck));
        //
        // Label bugHint = new Label("  (4회 고정 후 다음 블록 아이템 등장 · 테스트용)");
        // bugHint.getStyleClass().add("terminal-hint");
        // bugBlock.getChildren().addAll(bugModeCheck, bugHint);
        // panel.getChildren().add(bugBlock);

        return panel;
    }

    // 3. 키 설정 탭 (싱글 + 로컬 2인 대전, 영역 이탈 방지를 위해 투명 스크롤 컨테이너 사용)
    private ScrollPane createKeyTab(List<List<Control>> rows) {
        VBox content = new VBox(8);
        content.getStyleClass().add("key-tab-content");
        content.setFillWidth(true);

        // ----- 싱글 플레이 키 설정 -----
        content.getChildren().add(sectionDivider("----싱글 플레이 키 설정----"));

        Label presetLabel = headingLabel("## 키 프리셋");
        keyPresetCombo = presetCombo(true);
        keyPresetCombo.setMinWidth(116);
        keyPresetCombo.setPrefWidth(128);
        Button loadBtn = terminalButton("불러오기");
        Button overwriteBtn = terminalButton("덮어쓰기");
        loadBtn.setOnAction(event -> loadKeyPreset(currentComboText(keyPresetCombo)));
        overwriteBtn.setOnAction(event -> {
            String target = currentComboText(keyPresetCombo);
            if (saveKeyPreset(target)) {
                String normalized = normalizePresetName(target);
                addPresetItem(keyPresetCombo, normalized);
                refreshUi();
            }
        });
        int presetRowIdx = rows.size();
        registerControl(keyPresetCombo, 2, presetRowIdx, 0);
        registerControl(loadBtn, 2, presetRowIdx, 1);
        registerControl(overwriteBtn, 2, presetRowIdx, 2);
        rows.add(List.of(keyPresetCombo, loadBtn, overwriteBtn));

        HBox presetRow = new HBox(8, presetLabel, keyPresetCombo, loadBtn, overwriteBtn);
        presetRow.setAlignment(Pos.CENTER_LEFT);
        content.getChildren().add(presetRow);

        for (GameAction action : GameAction.values()) {
            Label label = new Label(actionLabels.get(action));
            label.getStyleClass().add("key-action-label");
            Button keyBtn = singleKeyButton(action);
            registerControl(keyBtn, 2, rows.size(), 0);
            rows.add(List.of(keyBtn));

            HBox row = new HBox(10, label, keyBtn);
            row.getStyleClass().add("key-setting-row");
            row.setAlignment(Pos.CENTER_LEFT);
            content.getChildren().add(row);
        }

        keyResetConfirmCheck = terminalCheckBox("프리셋 포함 삭제 확인");
        Button resetSingle = terminalButton("싱글 키 초기화");
        resetSingle.setOnAction(event -> {
            if (!keyResetConfirmCheck.isSelected()) {
                setFooterStatus("초기화 확인 체크박스를 먼저 선택하세요.");
                showMessage("싱글 키 초기화", "초기화 체크박스를 먼저 선택하세요.");
                return;
            }
            clearCaptureState();
            bindings.resetToDefault();
            bindings.saveActive();
            bindings.deletePresets();
            keyResetConfirmCheck.setSelected(false);
            keyPresetCombo.setValue(null);
            refreshUi();
            setFooterStatus("싱글 키와 키 프리셋을 기본값으로 초기화했습니다.");
            showMessage("싱글 키 초기화", "싱글 키와 키 프리셋을 초기화했습니다.");
        });
        int singleResetIdx = rows.size();
        registerControl(keyResetConfirmCheck, 2, singleResetIdx, 0);
        registerControl(resetSingle, 2, singleResetIdx, 1);
        rows.add(List.of(keyResetConfirmCheck, resetSingle));

        HBox singleResetRow = new HBox(12, keyResetConfirmCheck, resetSingle);
        singleResetRow.setAlignment(Pos.CENTER_LEFT);
        singleResetRow.setPadding(new Insets(4, 0, 6, 0));
        content.getChildren().add(singleResetRow);

        // ----- 로컬 2인 대전 키 설정 -----
        content.getChildren().add(sectionDivider("----로컬 대전 키 설정----"));

        Label actionHead = new Label("동작");
        actionHead.getStyleClass().add("key-action-label");
        Label p1Head = new Label("PLAYER 1");
        p1Head.getStyleClass().add("battle-column-header");
        p1Head.setMinWidth(104);
        p1Head.setPrefWidth(104);
        Label p2Head = new Label("PLAYER 2");
        p2Head.getStyleClass().add("battle-column-header");
        p2Head.setMinWidth(104);
        p2Head.setPrefWidth(104);

        HBox headerRow = new HBox(10, actionHead, p1Head, p2Head);
        headerRow.setAlignment(Pos.CENTER_LEFT);
        content.getChildren().add(headerRow);

        for (GameAction action : BattleKeyBindings.BATTLE_ACTIONS) {
            Label label = new Label(actionLabels.get(action));
            label.getStyleClass().add("key-action-label");

            Button p1Btn = battleKeyButton(1, action);
            Button p2Btn = battleKeyButton(2, action);
            int rowIdx = rows.size();
            registerControl(p1Btn, 2, rowIdx, 0);
            registerControl(p2Btn, 2, rowIdx, 1);
            rows.add(List.of(p1Btn, p2Btn));

            HBox row = new HBox(10, label, p1Btn, p2Btn);
            row.getStyleClass().add("key-setting-row");
            row.setAlignment(Pos.CENTER_LEFT);
            content.getChildren().add(row);
        }

        Label battleHint = new Label("기본: P1(WASD+Space) · P2(방향키+Enter)");
        battleHint.getStyleClass().add("terminal-hint");
        Button resetBattle = terminalButton("대전 키 초기화");
        resetBattle.setOnAction(event -> {
            clearCaptureState();
            battleBindings.resetToDefault();
            battleBindings.saveActive();
            refreshUi();
            setFooterStatus("로컬 대전 키(P1/P2)를 기본값으로 초기화했습니다.");
        });
        registerControl(resetBattle, 2, rows.size(), 0);
        rows.add(List.of(resetBattle));

        HBox battleResetRow = new HBox(10, battleHint, resetBattle);
        battleResetRow.setAlignment(Pos.CENTER_LEFT);
        battleResetRow.setPadding(new Insets(4, 0, 8, 0));
        content.getChildren().add(battleResetRow);

        keyScrollPane = new ScrollPane(content);
        keyScrollPane.getStyleClass().add("terminal-scroll");
        keyScrollPane.setFitToWidth(true);
        keyScrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        keyScrollPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        keyScrollPane.setFocusTraversable(false);
        keyScrollPane.setMaxHeight(332);
        keyScrollPane.setPrefHeight(332);
        return keyScrollPane;
    }

    // 4. 기타 탭 (소리 / 음악 / 기록 초기화 / 전체 초기화)
    private VBox createOtherTab(List<List<Control>> rows) {
        VBox panel = tabPanel();
        panel.setSpacing(14);

        // 소리
        VBox soundBlock = new VBox(6);
        soundBlock.getChildren().add(headingLabel("## 소리"));

        volumeSlider = new Slider(0, 100, SettingsStore.loadBgmVolume() * 100.0);
        volumeSlider.getStyleClass().add("terminal-slider");
        volumeSlider.setFocusTraversable(false);
        volumeSlider.setPrefWidth(210);
        volumeSlider.setMaxWidth(210);

        volumeValueLabel = new Label();
        volumeValueLabel.getStyleClass().add("volume-value-label");

        volumeSlider.valueProperty().addListener((obs, oldVal, newVal) -> {
            if (syncingUi) {
                return;
            }
            double ratio = newVal.doubleValue() / 100.0;
            updateVolumeLabel(ratio);
            if (volumeSlider.isValueChanging()) {
                BgmManager.previewVolume(ratio);
            } else {
                BgmManager.setVolume(ratio);
                setFooterStatus("배경음악 크기를 " + Math.round(newVal.doubleValue()) + "%로 저장했습니다.");
            }
        });
        volumeSlider.valueChangingProperty().addListener((obs, wasChanging, isChanging) -> {
            if (!syncingUi && wasChanging && !isChanging) {
                double ratio = volumeSlider.getValue() / 100.0;
                BgmManager.setVolume(ratio);
                setFooterStatus("배경음악 크기를 " + Math.round(volumeSlider.getValue()) + "%로 저장했습니다.");
            }
        });

        muteToggle = new ToggleButton();
        muteToggle.getStyleClass().add("terminal-button");
        muteToggle.setFocusTraversable(false);
        muteToggle.setMinWidth(Region.USE_PREF_SIZE);
        muteToggle.setOnAction(event -> {
            if (syncingUi) {
                return;
            }
            boolean muted = muteToggle.isSelected();
            BgmManager.setMuted(muted);
            updateMuteVisual(muted);
            setFooterStatus(muted ? "배경음악을 음소거했습니다." : "배경음악 음소거를 해제했습니다.");
        });

        int soundRowIdx = rows.size();
        registerControl(volumeSlider, 3, soundRowIdx, 0);
        registerControl(muteToggle, 3, soundRowIdx, 1);
        rows.add(List.of(volumeSlider, muteToggle));

        HBox soundRow = new HBox(10, volumeSlider, volumeValueLabel, muteToggle);
        soundRow.setAlignment(Pos.CENTER_LEFT);
        soundBlock.getChildren().add(soundRow);
        panel.getChildren().add(soundBlock);

        // 음악 선택 (EASY * NORMAL * HARD 형식과 동일)
        VBox bgmTrackBlock = new VBox(6);
        bgmTrackBlock.getChildren().add(headingLabel("## 음악"));

        bgmTetrisBtn = choiceButton(BgmTrack.TETRIS.displayName(),
                () -> applyBgmTrackChoice(BgmTrack.TETRIS));
        bgmYellowForestBtn = choiceButton(BgmTrack.YELLOW_FOREST.displayName(),
                () -> applyBgmTrackChoice(BgmTrack.YELLOW_FOREST));

        int trackRowIdx = rows.size();
        registerControl(bgmTetrisBtn, 3, trackRowIdx, 0);
        registerControl(bgmYellowForestBtn, 3, trackRowIdx, 1);
        rows.add(List.of(bgmTetrisBtn, bgmYellowForestBtn));

        HBox trackRow = new HBox(8, bgmTetrisBtn, starSeparator(), bgmYellowForestBtn);
        trackRow.setAlignment(Pos.CENTER_LEFT);
        bgmTrackBlock.getChildren().add(trackRow);
        panel.getChildren().add(bgmTrackBlock);

        // 기록 초기화
        VBox scoreResetBlock = new VBox(6);
        scoreResetBlock.getChildren().add(headingLabel("## 기록 초기화"));

        scoreResetConfirmCheck = terminalCheckBox("모든 난이도 기록 삭제 확인");
        Button resetScores = terminalButton("기록 초기화");
        resetScores.setOnAction(event -> {
            if (!scoreResetConfirmCheck.isSelected()) {
                setFooterStatus("기록 삭제 확인 체크박스를 먼저 선택하세요.");
                showMessage("기록 초기화", "기록 삭제 확인 체크박스를 먼저 선택하세요.");
                return;
            }
            try {
                new ScoreStore(false).delete();
                new ScoreStore(true).delete();
            } catch (IllegalStateException e) {
                showMessage("기록 초기화 실패", e.getMessage());
                return;
            }
            scoreResetConfirmCheck.setSelected(false);
            setFooterStatus("모든 난이도의 스코어보드 기록을 초기화했습니다.");
            showMessage("기록 초기화", "일반 및 아이템 모드의 스코어보드 기록을 모두 초기화했습니다.");
        });
        int scoreRowIdx = rows.size();
        registerControl(scoreResetConfirmCheck, 3, scoreRowIdx, 0);
        registerControl(resetScores, 3, scoreRowIdx, 1);
        rows.add(List.of(scoreResetConfirmCheck, resetScores));

        HBox scoreRow = new HBox(12, scoreResetConfirmCheck, resetScores);
        scoreRow.setAlignment(Pos.CENTER_LEFT);
        scoreResetBlock.getChildren().add(scoreRow);
        panel.getChildren().add(scoreResetBlock);

        // 전체 초기화
        VBox allResetBlock = new VBox(6);
        allResetBlock.getChildren().add(headingLabel("## 전체 초기화"));

        allResetConfirmCheck = terminalCheckBox("설정·키·팔레트·기록 초기화 확인");
        Button resetAll = terminalButton("전체 초기화");
        resetAll.setOnAction(event -> {
            if (!allResetConfirmCheck.isSelected()) {
                setFooterStatus("전체 초기화 확인 체크박스를 먼저 선택하세요.");
                showMessage("전체 초기화", "전체 초기화 체크박스를 먼저 선택하세요.");
                return;
            }
            clearCaptureState();
            SettingsStore.delete();
            BgmManager.syncFromStore();
            palette.resetAll();
            bindings.resetToDefault();
            bindings.saveActive();
            battleBindings.resetToDefault();
            battleBindings.saveActive();
            try {
                new ScoreStore(false).delete();
                new ScoreStore(true).delete();
            } catch (IllegalStateException e) {
                showMessage("전체 초기화 실패", e.getMessage());
                return;
            }
            allResetConfirmCheck.setSelected(false);
            keyResetConfirmCheck.setSelected(false);
            scoreResetConfirmCheck.setSelected(false);
            colorPresetCombo.setValue(null);
            keyPresetCombo.setValue(null);
            refreshUi();
            setFooterStatus("모든 설정과 기록을 기본값으로 초기화했습니다.");
            showMessage("전체 초기화", "설정, 프리셋, 키, 팔레트, 스코어보드를 모두 초기화했습니다.");
            if (onScaleChanged != null) {
                onScaleChanged.accept(1.0);
            }
        });
        int allRowIdx = rows.size();
        registerControl(allResetConfirmCheck, 3, allRowIdx, 0);
        registerControl(resetAll, 3, allRowIdx, 1);
        rows.add(List.of(allResetConfirmCheck, resetAll));

        HBox allRow = new HBox(12, allResetConfirmCheck, resetAll);
        allRow.setAlignment(Pos.CENTER_LEFT);
        allResetBlock.getChildren().add(allRow);
        panel.getChildren().add(allResetBlock);

        return panel;
    }

    // 5. 크레딧 탭
    private VBox createCreditsTab() {
        VBox box = new VBox(14);
        box.getStyleClass().add("credits-tab");
        box.setAlignment(Pos.TOP_CENTER);
        box.setPadding(new Insets(10, 12, 0, 12));
        box.setMaxWidth(Double.MAX_VALUE);

        VBox devGroup = new VBox(4,
                creditHeading("----개발----"),
                creditLine("gariyong"),
                creditLine("leftBase     YEYE35"));
        devGroup.setAlignment(Pos.CENTER);

        VBox designGroup = new VBox(4,
                creditHeading("----디자인----"),
                creditLine("leftBase"));
        designGroup.setAlignment(Pos.CENTER);

        VBox musicGroup = new VBox(4,
                creditHeading("----음악----"),
                creditLine("Patrick de Arteaga"),
                creditLine("talmoer"));
        musicGroup.setAlignment(Pos.CENTER);

        box.getChildren().addAll(devGroup, designGroup, musicGroup);
        return box;
    }

    private VBox createBottomBar() {
        Pane tickerPane = createNewsTicker();

        footerStatusLabel = new Label("모든 설정 변경 사항은 자동으로 저장됩니다.");
        footerStatusLabel.getStyleClass().add("footer-status");
        footerStatusLabel.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(footerStatusLabel, Priority.ALWAYS);

        backButton = terminalButton("돌아가기");
        backButton.getStyleClass().add("back-button");
        backButton.setOnAction(event -> {
            stop();
            onBack.run();
        });
        attachHoverHighlight(backButton);
        backButton.addEventFilter(MouseEvent.MOUSE_PRESSED, event -> {
            inTabList = false;
            focusRow = tabFocusRows.get(activeTab).size();
            focusCol = 0;
            updateFocusHighlights();
        });

        HBox footerRow = new HBox(12, footerStatusLabel, backButton);
        footerRow.setAlignment(Pos.CENTER_LEFT);

        VBox bottom = new VBox(4, tickerPane, footerRow);
        bottom.setPadding(new Insets(6, 0, 0, 0));
        return bottom;
    }

    // 안내문구·돌아가기 윗라인의 뉴스 속보식 왼쪽 흐름 안내 바
    private Pane createNewsTicker() {
        double tickerWidth = BOT_SCREEN_W - 32;
        double tickerHeight = 20;

        Pane tickerPane = new Pane();
        tickerPane.getStyleClass().add("news-ticker-bar");
        tickerPane.setPrefSize(tickerWidth, tickerHeight);
        tickerPane.setMinSize(tickerWidth, tickerHeight);
        tickerPane.setMaxSize(tickerWidth, tickerHeight);
        tickerPane.setClip(new Rectangle(tickerWidth, tickerHeight));

        Label labelA = new Label(TICKER_TEXT);
        labelA.getStyleClass().add("news-ticker-label");
        labelA.setLayoutY(1);

        Label labelB = new Label(TICKER_TEXT);
        labelB.getStyleClass().add("news-ticker-label");
        labelB.setLayoutY(1);

        tickerPane.getChildren().addAll(labelA, labelB);

        final double[] offset = {0.0};
        final long[] lastNanos = {0L};
        tickerTimer = new AnimationTimer() {
            @Override
            public void handle(long now) {
                if (stopped) {
                    return;
                }
                double textWidth = labelA.getLayoutBounds().getWidth();
                if (textWidth <= 1.0) {
                    textWidth = 540.0;
                }
                if (lastNanos[0] == 0L) {
                    lastNanos[0] = now;
                    labelA.setLayoutX(0);
                    labelB.setLayoutX(textWidth);
                    return;
                }
                double dt = Math.min((now - lastNanos[0]) / 1_000_000_000.0, 0.05);
                lastNanos[0] = now;
                offset[0] = (offset[0] + TICKER_SPEED_PX_PER_SEC * dt) % textWidth;
                labelA.setLayoutX(-offset[0]);
                labelB.setLayoutX(textWidth - offset[0]);
            }
        };
        tickerTimer.start();
        return tickerPane;
    }

    // 셔터 오픈 애니메이션 + 효과음(6초 파일의 2초 지점부터 재생, 철문 1초 추가 유지 후 오픈)
    private void startShutterOpenSequence() {
        playShutterSoundFromTwoSeconds();

        if (shutterView == null) {
            return;
        }
        shutterView.setVisible(true);
        shutterView.setMouseTransparent(false);
        shutterView.setTranslateX(0);
        shutterView.setTranslateY(0);

        Interpolator heavySlide = Interpolator.SPLINE(0.32, 0.04, 0.22, 1.0);
        shutterTimeline = new Timeline(
                new KeyFrame(Duration.ZERO,
                        new KeyValue(shutterView.translateYProperty(), 0),
                        new KeyValue(shutterView.translateXProperty(), 0),
                        new KeyValue(screenStack.translateYProperty(), 0)),
                // 설정 진입 시 철문이 닫힌 상태를 1초 더 유지
                new KeyFrame(Duration.millis(1000),
                        new KeyValue(shutterView.translateYProperty(), 0),
                        new KeyValue(shutterView.translateXProperty(), 0),
                        new KeyValue(screenStack.translateYProperty(), 0)),
                new KeyFrame(Duration.millis(1110),
                        new KeyValue(shutterView.translateYProperty(), -4),
                        new KeyValue(shutterView.translateXProperty(), -1.2)),
                new KeyFrame(Duration.millis(1260),
                        new KeyValue(shutterView.translateXProperty(), 1.4)),
                new KeyFrame(Duration.millis(1430),
                        new KeyValue(shutterView.translateXProperty(), -1.1)),
                new KeyFrame(Duration.millis(1620),
                        new KeyValue(shutterView.translateXProperty(), 1.0)),
                new KeyFrame(Duration.millis(1820),
                        new KeyValue(shutterView.translateYProperty(), -BASE_HEIGHT, heavySlide),
                        new KeyValue(shutterView.translateXProperty(), 0),
                        new KeyValue(screenStack.translateYProperty(), 0)),
                // 셔터가 끝까지 올라가며 '텅' 걸리는 미세 반동
                new KeyFrame(Duration.millis(1870),
                        new KeyValue(screenStack.translateYProperty(), 2.8, Interpolator.EASE_OUT)),
                new KeyFrame(Duration.millis(1960),
                        new KeyValue(screenStack.translateYProperty(), 0, Interpolator.EASE_IN))
        );
        shutterTimeline.setOnFinished(event -> {
            if (shutterView != null) {
                shutterView.setVisible(false);
                shutterView.setMouseTransparent(true);
            }
            screenStack.setTranslateY(0);
        });
        shutterTimeline.play();
    }

    private void playShutterSoundFromTwoSeconds() {
        if (BgmManager.isMuted()) {
            return;
        }
        URL url = getClass().getResource(SHUTTER_SFX_RESOURCE);
        if (url == null) {
            return;
        }
        try {
            Media media = new Media(url.toExternalForm());
            MediaPlayer created = new MediaPlayer(media);
            Duration startAt = Duration.seconds(2.0);
            created.setStartTime(startAt);
            // 기존 대비 3배 증폭: MediaPlayer 볼륨 상한(1.0) + 이퀄라이저 전 대역 게인 부스트(+9.54dB ≈ 3x)
            double boosted = Math.max(0.25, BgmManager.getVolume()) * 3.0;
            created.setVolume(Math.min(1.0, boosted));
            double gainDb = Math.min(EqualizerBand.MAX_GAIN, 9.54);
            applyShutterGain(created, gainDb);
            created.setOnReady(() -> {
                if (stopped) {
                    disposeShutterAudio();
                    return;
                }
                applyShutterGain(created, gainDb);
                created.seek(startAt);
                created.play();
            });
            created.setOnEndOfMedia(this::disposeShutterAudio);
            created.setOnError(this::disposeShutterAudio);
            shutterPlayer = created;
        } catch (RuntimeException ignored) {
            // 오디오 장치가 없는 환경에서도 설정 화면은 정상 표시한다.
        }
    }

    private static void applyShutterGain(MediaPlayer player, double gainDb) {
        AudioEqualizer equalizer = player.getAudioEqualizer();
        if (equalizer == null) {
            return;
        }
        equalizer.setEnabled(true);
        for (EqualizerBand band : equalizer.getBands()) {
            band.setGain(gainDb);
        }
    }

    private void disposeShutterAudio() {
        if (shutterPlayer != null) {
            try {
                shutterPlayer.stop();
                shutterPlayer.dispose();
            } catch (RuntimeException ignored) {
            }
            shutterPlayer = null;
        }
    }

    /** 설정 화면을 벗어날 때 타이머·셔터 연출·효과음을 정리한다. */
    public void stop() {
        stopped = true;
        if (tickerTimer != null) {
            tickerTimer.stop();
            tickerTimer = null;
        }
        if (shutterTimeline != null) {
            shutterTimeline.stop();
            shutterTimeline = null;
        }
        disposeShutterAudio();
    }

    // ----- 탭 전환 및 키보드/마우스 통합 포커스 제어 -----

    private void switchTab(int index, boolean focusTabColumn) {
        int clamped = Math.floorMod(index, TAB_NAMES.length);
        activeTab = clamped;
        inTabList = focusTabColumn;
        focusRow = 0;
        focusCol = 0;
        tabContentHost.getChildren().setAll(tabPanels.get(activeTab));
        if (activeTab == 2 && keyScrollPane != null) {
            keyScrollPane.setVvalue(0);
        }
        updateFocusHighlights();
    }

    private int totalRowsInActiveTab() {
        // 탭 내부 컨트롤 행 + 최하단 '돌아가기' 1행
        return tabFocusRows.get(activeTab).size() + 1;
    }

    private List<Control> controlsAtRow(int row) {
        List<List<Control>> rows = tabFocusRows.get(activeTab);
        if (row >= 0 && row < rows.size()) {
            return rows.get(row);
        }
        return List.of(backButton);
    }

    private Control currentFocusedControl() {
        if (inTabList) {
            return tabButtons.get(activeTab);
        }
        List<Control> row = controlsAtRow(focusRow);
        int col = Math.max(0, Math.min(focusCol, row.size() - 1));
        return row.get(col);
    }

    private void updateFocusHighlights() {
        Node keyboardTarget = currentFocusedControl();
        Node highlightTarget = hoveredNode != null ? hoveredNode : keyboardTarget;

        for (int i = 0; i < tabButtons.size(); i++) {
            Button tab = tabButtons.get(i);
            tab.pseudoClassStateChanged(ACTIVE_TAB, i == activeTab);
            boolean isHeld = (tab == highlightTarget) || (hoveredNode == null && inTabList && i == activeTab);
            tab.pseudoClassStateChanged(HELD, isHeld);
        }

        for (List<List<Control>> rows : tabFocusRows) {
            for (List<Control> row : rows) {
                for (Control control : row) {
                    control.pseudoClassStateChanged(HELD, control == highlightTarget);
                }
            }
        }
        if (backButton != null) {
            backButton.pseudoClassStateChanged(HELD, backButton == highlightTarget);
        }
    }

    private void attachHoverHighlight(Node node) {
        node.setOnMouseEntered(event -> {
            hoveredNode = node;
            updateFocusHighlights();
        });
        node.setOnMouseExited(event -> {
            if (hoveredNode == node) {
                hoveredNode = null;
                updateFocusHighlights();
            }
        });
    }

    private void registerControl(Control control, int tabIndex, int rowIdx, int colIdx) {
        attachHoverHighlight(control);
        control.addEventFilter(MouseEvent.MOUSE_PRESSED, event -> {
            activeTab = tabIndex;
            inTabList = false;
            focusRow = rowIdx;
            focusCol = colIdx;
            updateFocusHighlights();
        });
    }

    private void handleTerminalNavigation(KeyEvent event) {
        if (capturingAction != null || capturingBattleInput != null) {
            return;
        }
        KeyCode code = event.getCode();

        // ComboBox 팝업이 열려 있으면 기본 드롭다운 선택 조작을 유지한다
        if (isAnyComboShowing()) {
            if (code == KeyCode.ESCAPE) {
                hideAllCombos();
                requestFocus();
                event.consume();
            }
            return;
        }

        // Editable ComboBox 텍스트 입력 중일 때: 좌우/타이핑 유지, Enter/Esc/상하로 빠져나오기
        ComboBox<String> editingCombo = focusedComboEditor();
        if (editingCombo != null) {
            if (code == KeyCode.ESCAPE || code == KeyCode.ENTER) {
                requestFocus();
                updateFocusHighlights();
                event.consume();
            } else if (code == KeyCode.UP || code == KeyCode.DOWN) {
                requestFocus();
                moveVertical(code == KeyCode.UP ? -1 : 1);
                event.consume();
            }
            return;
        }

        if (inTabList) {
            switch (code) {
                case UP -> {
                    hoveredNode = null;
                    switchTab(activeTab - 1, true);
                    event.consume();
                }
                case DOWN -> {
                    hoveredNode = null;
                    switchTab(activeTab + 1, true);
                    event.consume();
                }
                case RIGHT, ENTER -> {
                    hoveredNode = null;
                    inTabList = false;
                    focusRow = 0;
                    focusCol = 0;
                    updateFocusHighlights();
                    scrollFocusedKeyControlIntoView();
                    event.consume();
                }
                case ESCAPE -> {
                    stop();
                    onBack.run();
                    event.consume();
                }
                default -> { }
            }
            return;
        }

        // 오른쪽 탭 내용 영역 / 돌아가기 포커스 상태
        Control current = currentFocusedControl();
        switch (code) {
            case UP -> {
                hoveredNode = null;
                moveVertical(-1);
                event.consume();
            }
            case DOWN -> {
                hoveredNode = null;
                moveVertical(1);
                event.consume();
            }
            case LEFT -> {
                hoveredNode = null;
                if (current == volumeSlider && volumeSlider.getValue() > 0) {
                    adjustVolumeBy(-5);
                } else if (focusCol > 0) {
                    focusCol--;
                    updateFocusHighlights();
                } else {
                    inTabList = true;
                    updateFocusHighlights();
                }
                event.consume();
            }
            case RIGHT -> {
                hoveredNode = null;
                List<Control> row = controlsAtRow(focusRow);
                if (current == volumeSlider && volumeSlider.getValue() < 100) {
                    adjustVolumeBy(5);
                } else if (focusCol < row.size() - 1) {
                    focusCol++;
                    updateFocusHighlights();
                }
                event.consume();
            }
            case ENTER, SPACE -> {
                hoveredNode = null;
                activateControl(current);
                event.consume();
            }
            case ESCAPE -> {
                hoveredNode = null;
                inTabList = true;
                updateFocusHighlights();
                event.consume();
            }
            default -> { }
        }
    }

    private void moveVertical(int delta) {
        int total = totalRowsInActiveTab();
        focusRow = Math.floorMod(focusRow + delta, total);
        List<Control> row = controlsAtRow(focusRow);
        focusCol = Math.max(0, Math.min(focusCol, row.size() - 1));
        updateFocusHighlights();
        scrollFocusedKeyControlIntoView();
    }

    private void scrollFocusedKeyControlIntoView() {
        if (activeTab != 2 || keyScrollPane == null || inTabList) {
            return;
        }
        Control target = currentFocusedControl();
        if (target == backButton) {
            return;
        }
        Platform.runLater(() -> {
            Node content = keyScrollPane.getContent();
            if (content == null) {
                return;
            }
            Bounds contentBounds = content.getBoundsInLocal();
            Bounds viewportBounds = keyScrollPane.getViewportBounds();
            double scrollable = contentBounds.getHeight() - viewportBounds.getHeight();
            if (scrollable <= 0) {
                return;
            }
            Bounds targetScene = target.localToScene(target.getBoundsInLocal());
            Bounds contentScene = content.localToScene(contentBounds);
            double relTop = targetScene.getMinY() - contentScene.getMinY();
            double relBot = targetScene.getMaxY() - contentScene.getMinY();
            double currentTop = keyScrollPane.getVvalue() * scrollable;
            double currentBot = currentTop + viewportBounds.getHeight();
            if (relTop < currentTop + 12) {
                keyScrollPane.setVvalue(clamp((relTop - 12) / scrollable));
            } else if (relBot > currentBot - 12) {
                keyScrollPane.setVvalue(clamp((relBot - viewportBounds.getHeight() + 12) / scrollable));
            }
        });
    }

    private void adjustVolumeBy(double deltaPercent) {
        double next = Math.max(0.0, Math.min(100.0, Math.round(volumeSlider.getValue() + deltaPercent)));
        volumeSlider.setValue(next);
        double ratio = next / 100.0;
        BgmManager.setVolume(ratio);
        updateVolumeLabel(ratio);
        setFooterStatus("배경음악 크기를 " + Math.round(next) + "%로 저장했습니다.");
    }

    private void activateControl(Control control) {
        if (control instanceof Button button) {
            button.fire();
        } else if (control instanceof CheckBox checkBox) {
            checkBox.fire();
        } else if (control instanceof ToggleButton toggle) {
            toggle.fire();
        } else if (control instanceof ComboBox<?> combo) {
            combo.show();
        }
    }

    private boolean isAnyComboShowing() {
        return (colorPresetCombo != null && colorPresetCombo.isShowing())
                || (keyPresetCombo != null && keyPresetCombo.isShowing());
    }

    private void hideAllCombos() {
        if (colorPresetCombo != null && colorPresetCombo.isShowing()) {
            colorPresetCombo.hide();
        }
        if (keyPresetCombo != null && keyPresetCombo.isShowing()) {
            keyPresetCombo.hide();
        }
    }

    private ComboBox<String> focusedComboEditor() {
        if (colorPresetCombo != null && colorPresetCombo.getEditor() != null
                && colorPresetCombo.getEditor().isFocused()) {
            return colorPresetCombo;
        }
        if (keyPresetCombo != null && keyPresetCombo.getEditor() != null
                && keyPresetCombo.getEditor().isFocused()) {
            return keyPresetCombo;
        }
        return null;
    }

    // ----- 설정 선택 액션 -----

    private void applyScaleChoice(double scale, String name) {
        SettingsStore.saveScale(scale);
        String res = ScreenManager.getResolutionText(scale);
        setFooterStatus("화면 해상도를 " + name + " (" + res + ")로 저장했습니다.");
        refreshUi();
        if (onScaleChanged != null) {
            onScaleChanged.accept(scale);
        }
    }

    private void applyDifficultyChoice(Difficulty difficulty) {
        SettingsStore.saveDifficulty(difficulty);
        setFooterStatus("난이도를 " + difficulty.name() + " (" + difficulty.displayName() + ")로 저장했습니다.");
        refreshUi();
    }

    private void applyBgmTrackChoice(BgmTrack track) {
        BgmManager.setTrack(track);
        setFooterStatus("배경음악을 " + track.displayName() + "로 변경했습니다.");
        refreshUi();
    }

    private void updateVolumeLabel(double volumeRatio) {
        if (volumeValueLabel != null) {
            volumeValueLabel.setText(Math.round(volumeRatio * 100.0) + "%");
        }
    }

    private void updateMuteVisual(boolean muted) {
        if (muteToggle != null) {
            muteToggle.setText(muted ? "[음소거 ON]" : "음소거");
            muteToggle.pseudoClassStateChanged(ACTIVE_CHOICE, muted);
        }
        if (volumeSlider != null) {
            volumeSlider.setOpacity(muted ? 0.45 : 1.0);
        }
    }

    /**
     * 설정창의 모든 컨트롤 표시를 현재 저장된 실제 상태로 즉시 동기화한다.
     */
    public void refreshUi() {
        syncingUi = true;
        try {
            if (colorblindCheck != null) {
                colorblindCheck.setSelected(palette.isColorblindMode());
            }
            if (colorPresetCombo != null) {
                refreshPresetCombo(colorPresetCombo, colorPresetNames());
            }
            double currentScale = SettingsStore.loadScale();
            updateChoiceButton(scaleSmallBtn, "작게", currentScale == 0.75);
            updateChoiceButton(scaleNormalBtn, "보통", currentScale == 1.0);
            updateChoiceButton(scaleLargeBtn, "크게", currentScale == 1.25);

            Difficulty currentDifficulty = SettingsStore.loadDifficulty();
            updateChoiceButton(diffEasyBtn, "EASY", currentDifficulty == Difficulty.EASY);
            updateChoiceButton(diffNormalBtn, "NORMAL", currentDifficulty == Difficulty.NORMAL);
            updateChoiceButton(diffHardBtn, "HARD", currentDifficulty == Difficulty.HARD);

            if (bugModeCheck != null) {
                bugModeCheck.setSelected(SettingsStore.loadItemBugMode());
            }
            if (keyPresetCombo != null) {
                refreshPresetCombo(keyPresetCombo, keyPresetNames());
            }
            if (volumeSlider != null) {
                double bgmVolume = SettingsStore.loadBgmVolume();
                volumeSlider.setValue(bgmVolume * 100.0);
                updateVolumeLabel(bgmVolume);
            }
            if (muteToggle != null) {
                boolean bgmMuted = SettingsStore.loadBgmMuted();
                muteToggle.setSelected(bgmMuted);
                updateMuteVisual(bgmMuted);
            }
            BgmTrack currentTrack = SettingsStore.loadBgmTrack();
            updateChoiceButton(bgmTetrisBtn, BgmTrack.TETRIS.displayName(), currentTrack == BgmTrack.TETRIS);
            updateChoiceButton(bgmYellowForestBtn, BgmTrack.YELLOW_FOREST.displayName(),
                    currentTrack == BgmTrack.YELLOW_FOREST);
            updateKeyButtons();
            drawSamples();
        } finally {
            syncingUi = false;
        }
    }

    private static void updateChoiceButton(Button button, String baseText, boolean selected) {
        if (button == null) {
            return;
        }
        button.setText(selected ? "[" + baseText + "]" : baseText);
        button.pseudoClassStateChanged(ACTIVE_CHOICE, selected);
    }

    private void refreshPresetCombo(ComboBox<String> combo, List<String> latestNames) {
        String current = currentComboText(combo);
        combo.getItems().setAll(latestNames);
        if (current != null && !current.isBlank() && latestNames.contains(current)) {
            combo.setValue(current);
            combo.getEditor().setText(current);
        } else {
            combo.setValue(null);
            combo.getEditor().clear();
        }
    }

    private String currentComboText(ComboBox<String> combo) {
        if (combo.isEditable() && combo.getEditor() != null) {
            String text = combo.getEditor().getText();
            if (text != null && !text.isBlank()) {
                return text.trim();
            }
        }
        return combo.getValue();
    }

    // ----- 터미널 스타일 컴포넌트 팩토리 -----

    private VBox tabPanel() {
        VBox panel = new VBox(20);
        panel.getStyleClass().add("tab-panel");
        panel.setPadding(new Insets(2, 6, 4, 4));
        panel.setFillWidth(true);
        return panel;
    }

    private Label headingLabel(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("terminal-heading");
        return label;
    }

    private Label sectionDivider(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("terminal-divider");
        label.setMaxWidth(Double.MAX_VALUE);
        return label;
    }

    private Label starSeparator() {
        Label label = new Label("*");
        label.getStyleClass().add("choice-separator");
        return label;
    }

    private Label creditHeading(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("credits-heading");
        return label;
    }

    private Label creditLine(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("credits-line");
        return label;
    }

    private CheckBox terminalCheckBox(String text) {
        CheckBox check = new CheckBox(text);
        check.getStyleClass().add("terminal-check");
        check.setFocusTraversable(false);
        check.setContentDisplay(ContentDisplay.RIGHT);
        check.setGraphicTextGap(8);

        StackPane glyph = new StackPane();
        glyph.getStyleClass().add("terminal-check-glyph");
        Region fill = new Region();
        fill.getStyleClass().add("terminal-check-fill");
        glyph.getChildren().add(fill);
        check.setGraphic(glyph);
        return check;
    }

    private Button terminalButton(String text) {
        Button button = new Button(text);
        button.getStyleClass().add("terminal-button");
        button.setFocusTraversable(false);
        button.setMinWidth(Region.USE_PREF_SIZE);
        return button;
    }

    private Button choiceButton(String text, Runnable action) {
        Button button = new Button(text);
        button.getStyleClass().addAll("terminal-button", "choice-button");
        button.setFocusTraversable(false);
        button.setMinWidth(Region.USE_PREF_SIZE);
        button.setOnAction(event -> action.run());
        return button;
    }

    private Button singleKeyButton(GameAction action) {
        Button key = new Button("[" + bindings.keyFor(action).getName() + "]");
        key.getStyleClass().addAll("terminal-button", "key-button");
        key.setFocusTraversable(false);
        key.setMinWidth(116);
        key.setPrefWidth(132);
        key.setOnAction(event -> {
            capturingBattleInput = null;
            capturingAction = action;
            updateKeyButtons();
            key.setText("[입력 대기...]");
            setFooterStatus("싱글 [" + actionLabels.get(action) + "] 키를 누르세요 (Shift+Esc 취소)");
            requestFocus();
        });
        keyButtons.put(action, key);
        return key;
    }

    private Button battleKeyButton(int player, GameAction action) {
        Button key = new Button("[" + battleBindings.keyFor(player, action).getName() + "]");
        key.getStyleClass().addAll("terminal-button", "key-button");
        key.setFocusTraversable(false);
        key.setMinWidth(104);
        key.setPrefWidth(104);
        key.setOnAction(event -> {
            capturingAction = null;
            capturingBattleInput = new PlayerInput(player, action);
            updateKeyButtons();
            key.setText("[입력 대기...]");
            setFooterStatus("P" + player + " [" + actionLabels.get(action) + "] 키를 누르세요 (Shift+Esc 취소)");
            requestFocus();
        });
        (player == 1 ? p1BattleButtons : p2BattleButtons).put(action, key);
        return key;
    }

    private ComboBox<String> presetCombo(boolean keyPreset) {
        ComboBox<String> combo = new ComboBox<>();
        combo.getStyleClass().add("terminal-combo");
        combo.setEditable(true);
        combo.setFocusTraversable(false);
        combo.setMinWidth(148);
        combo.setPrefWidth(170);
        combo.getItems().addAll(keyPreset ? keyPresetNames() : colorPresetNames());
        combo.setPromptText("프리셋 선택");
        combo.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2) {
                combo.getEditor().requestFocus();
                combo.getEditor().selectAll();
            }
        });
        combo.setOnShown(event -> {
            if (!combo.getItems().contains("추가")) {
                combo.getItems().add("추가");
            }
        });
        combo.setOnAction(event -> {
            if (syncingUi) {
                return;
            }
            if ("추가".equals(combo.getValue())) {
                combo.getItems().remove("추가");
                combo.setValue("새 프리셋");
                combo.getEditor().selectAll();
            }
        });
        return combo;
    }

    // ----- 키 변경 캡처 -----

    private void clearCaptureState() {
        capturingAction = null;
        capturingBattleInput = null;
    }

    private void handleCapturingKeyPressed(KeyEvent event) {
        if (capturingAction == null && capturingBattleInput == null) {
            return;
        }
        KeyCode code = event.getCode();
        if (code == KeyCode.UNDEFINED) {
            event.consume();
            return;
        }

        boolean cancelled = (code == KeyCode.ESCAPE && event.isShiftDown());

        if (capturingAction != null) {
            GameAction target = capturingAction;
            capturingAction = null;
            suppressNextKeyRelease = true;
            if (!cancelled) {
                bindings.bind(target, code);
                setFooterStatus("싱글 [" + actionLabels.get(target) + "] 키를 " + code.getName() + "로 저장했습니다.");
            } else {
                setFooterStatus("키 변경을 취소했습니다.");
            }
            refreshUi();
            event.consume();
            return;
        }

        PlayerInput target = capturingBattleInput;
        capturingBattleInput = null;
        suppressNextKeyRelease = true;
        if (cancelled) {
            setFooterStatus("키 변경을 취소했습니다.");
        } else if (code == KeyCode.ESCAPE) {
            setFooterStatus("ESC는 대전 일시정지/종료 전용 키라 지정할 수 없습니다.");
        } else {
            battleBindings.bind(target.player(), target.action(), code);
            setFooterStatus("P" + target.player() + " [" + actionLabels.get(target.action())
                    + "] 키를 " + code.getName() + "로 저장했습니다.");
        }
        refreshUi();
        event.consume();
    }

    private void handleCapturingKeyReleased(KeyEvent event) {
        if (suppressNextKeyRelease) {
            suppressNextKeyRelease = false;
            event.consume();
        }
    }

    // ----- 프리셋 저장/불러오기 -----

    private boolean saveColorPreset(String selected) {
        try {
            String name = presetValue(selected);
            palette.savePreset(name);
            setFooterStatus("컬러 프리셋 [" + name + "]을 저장했습니다.");
            return true;
        } catch (IllegalArgumentException e) {
            showMessage("컬러 프리셋 저장 실패", e.getMessage());
            return false;
        }
    }

    private void loadColorPreset(String selected) {
        try {
            String name = presetValue(selected);
            ColorblindPreset preset = colorblindPreset(name);
            if (preset != null) {
                palette.applyPreset(preset);
            } else {
                palette.loadPreset(name);
            }
            refreshUi();
            setFooterStatus("컬러 프리셋 [" + name + "]을 적용했습니다.");
        } catch (IllegalArgumentException e) {
            showMessage("컬러 프리셋 불러오기 실패", e.getMessage());
        }
    }

    private boolean saveKeyPreset(String selected) {
        try {
            String name = presetValue(selected);
            bindings.savePreset(name);
            setFooterStatus("키 프리셋 [" + name + "]을 저장했습니다.");
            return true;
        } catch (IllegalArgumentException e) {
            showMessage("키 프리셋 저장 실패", e.getMessage());
            return false;
        }
    }

    private void addPresetItem(ComboBox<String> combo, String value) {
        String name = value == null ? "" : value.trim();
        if (!name.isBlank() && !"추가".equals(name) && !combo.getItems().contains(name)) {
            combo.getItems().add(name);
        }
        if (!name.isBlank()) {
            combo.setValue(name);
            if (combo.isEditable() && combo.getEditor() != null) {
                combo.getEditor().setText(name);
            }
        }
    }

    private void loadKeyPreset(String selected) {
        try {
            clearCaptureState();
            String name = presetValue(selected);
            bindings.loadPreset(name);
            refreshUi();
            setFooterStatus("키 프리셋 [" + name + "]을 불러왔습니다.");
        } catch (IllegalArgumentException e) {
            showMessage("키 프리셋 불러오기 실패", e.getMessage());
        }
    }

    private String presetValue(String value) {
        String name = value == null ? "" : value.trim();
        if (name.isBlank() || "추가".equals(name)) {
            throw new IllegalArgumentException("프리셋 이름을 입력하세요.");
        }
        return name;
    }

    private static String normalizePresetName(String name) {
        return name == null ? "" : name.trim().replaceAll("[^\\p{L}\\p{N}_-]", "_");
    }

    private List<String> colorPresetNames() {
        List<String> names = new ArrayList<>(List.of("적록", "적색", "녹색", "녹황"));
        Properties properties = SettingsStore.load();
        for (String key : properties.stringPropertyNames()) {
            if (key.startsWith("preset.") && key.contains(".color.")) {
                String name = key.substring(7, key.indexOf(".color."));
                if (!names.contains(name)) {
                    names.add(name);
                }
            }
        }
        return names;
    }

    private List<String> keyPresetNames() {
        List<String> names = new ArrayList<>();
        Properties properties = SettingsStore.load();
        for (String key : properties.stringPropertyNames()) {
            if (key.startsWith("preset.") && key.contains(".key.")) {
                String name = key.substring(7, key.indexOf(".key."));
                if (!names.contains(name)) {
                    names.add(name);
                }
            }
        }
        return names;
    }

    private ColorblindPreset colorblindPreset(String name) {
        if (name == null) {
            return null;
        }
        return switch (name) {
            case "적록" -> ColorblindPreset.RED_GREEN;
            case "적색" -> ColorblindPreset.PROTAN;
            case "녹색" -> ColorblindPreset.DEUTAN;
            case "녹황" -> ColorblindPreset.TRITAN;
            default -> null;
        };
    }

    private void setFooterStatus(String text) {
        if (footerStatusLabel != null) {
            footerStatusLabel.setText(text == null ? "" : text);
        }
    }

    // ----- 상단 테트로미노 미리보기 캔버스 -----

    private void selectSample(MouseEvent event) {
        int index = sampleIndexAt(event.getX(), event.getY());
        if (index >= 0) {
            selectedIndex = index;
            lastX = event.getX();
            lastY = event.getY();
            drawSamples();
        }
    }

    private void adjustSelectedColor(MouseEvent event) {
        if (selectedIndex < 0) {
            return;
        }
        Tetromino type = Tetromino.values()[selectedIndex];
        Color color = palette.getColor(type);
        double hue = (color.getHue() + (event.getX() - lastX) * 0.8) % 360;
        if (hue < 0) {
            hue += 360;
        }
        double brightness = clamp(color.getBrightness() - (event.getY() - lastY) / 160.0);
        palette.setColor(type, Color.hsb(hue, color.getSaturation(), brightness));
        lastX = event.getX();
        lastY = event.getY();
        refreshUi();
    }

    private int sampleIndexAt(double mouseX, double mouseY) {
        Tetromino[] types = Tetromino.values();
        for (int i = 0; i < types.length; i++) {
            double[] origin = sampleOrigin(i);
            for (Cell cell : types[i].cells(0)) {
                double x = origin[0] + cell.col() * SAMPLE_CELL_SIZE;
                double y = origin[1] + cell.row() * SAMPLE_CELL_SIZE;
                if (mouseX >= x && mouseX <= x + SAMPLE_CELL_SIZE
                        && mouseY >= y && mouseY <= y + SAMPLE_CELL_SIZE) {
                    return i;
                }
            }
        }
        return -1;
    }

    private double[] sampleOrigin(int index) {
        // 7종을 TOP_SCREEN_W(618) 안에 균등 배치 (슬롯당 86px, 좌우 여백 확보)
        return new double[] {16 + index * 86, 12};
    }

    private void drawSamples() {
        GraphicsContext graphics = samples.getGraphicsContext2D();
        graphics.clearRect(0, 0, samples.getWidth(), samples.getHeight());
        Tetromino[] types = Tetromino.values();
        for (int i = 0; i < types.length; i++) {
            double[] origin = sampleOrigin(i);
            Color color = palette.getColor(types[i]);
            for (Cell cell : types[i].cells(0)) {
                double x = origin[0] + cell.col() * SAMPLE_CELL_SIZE;
                double y = origin[1] + cell.row() * SAMPLE_CELL_SIZE;
                graphics.setFill(color);
                graphics.fillRect(x, y, SAMPLE_CELL_SIZE - 1, SAMPLE_CELL_SIZE - 1);
                palette.getPattern(types[i]).draw(graphics, x, y, SAMPLE_CELL_SIZE - 1, color);
                graphics.setStroke(color.brighter());
                graphics.setLineWidth(1);
                graphics.strokeRect(x + 0.5, y + 0.5, SAMPLE_CELL_SIZE - 2, SAMPLE_CELL_SIZE - 2);
            }
            if (selectedIndex == i) {
                graphics.setStroke(Color.rgb(255, 115, 20));
                graphics.setLineWidth(2);
                graphics.strokeRect(origin[0] - 4, origin[1] - 4,
                        4 * SAMPLE_CELL_SIZE + 8, 3 * SAMPLE_CELL_SIZE + 8);
            }
        }
    }

    private void updateKeyButtons() {
        keyButtons.forEach((action, button) -> button.setText("[" + bindings.keyFor(action).getName() + "]"));
        p1BattleButtons.forEach((action, button) -> button.setText("[" + battleBindings.keyFor(1, action).getName() + "]"));
        p2BattleButtons.forEach((action, button) -> button.setText("[" + battleBindings.keyFor(2, action).getName() + "]"));
    }

    private static Image loadImage(String resourcePath) {
        URL url = SettingsView.class.getResource(resourcePath);
        if (url == null) {
            return null;
        }
        return new Image(url.toExternalForm());
    }

    private static double clamp(double value) {
        return Math.max(0, Math.min(1, value));
    }

    private void showMessage(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle(title);
        UiSkin.styleTerminalAlert(alert, title, message, getScene() == null ? null : getScene().getWindow());
        alert.showAndWait();
    }
}
