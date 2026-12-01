package com.tetr11s.app;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.tetr11s.app.controller.MenuScreenController;
import com.tetr11s.app.controller.NameInputController;
import com.tetr11s.app.controller.P2PLobbyController;
import com.tetr11s.app.controller.ScoreBoardController;
import com.tetr11s.app.controller.StartMenuController;
import com.tetr11s.game.ActiveScreen;
import com.tetr11s.game.BattleScreen;
import com.tetr11s.game.Difficulty;
import com.tetr11s.game.GameManager;
import com.tetr11s.game.GameScreen;
import com.tetr11s.game.ItemGameManager;
import com.tetr11s.game.ai.AiProfile;
import com.tetr11s.game.battle.BattleManager;
import com.tetr11s.game.battle.BattleMode;
import com.tetr11s.game.controller.BattleController;
import com.tetr11s.game.controller.BattleKeyBindings;
import com.tetr11s.game.controller.GameController;
import com.tetr11s.game.controller.P2PBattleController;
import com.tetr11s.game.view.BattleView;
import com.tetr11s.game.view.GameView;
import com.tetr11s.game.view.P2PBattleView;
import com.tetr11s.net.connect.LocalAddresses;
import com.tetr11s.net.connect.RecentHosts;
import com.tetr11s.net.flow.HostWaitView;
import com.tetr11s.net.flow.JoinView;
import com.tetr11s.net.flow.LobbyView;
import com.tetr11s.net.flow.P2PBattle;
import com.tetr11s.net.flow.P2PFlow;
import com.tetr11s.score.ScoreBoard;
import com.tetr11s.score.ScoreEntry;
import com.tetr11s.score.ScoreStore;
import com.tetr11s.settings.DefaultPalette;
import com.tetr11s.settings.KeyBindings;
import com.tetr11s.settings.SettingsStore;
import com.tetr11s.settings.SettingsView;

import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.Group;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.stage.Screen;
import javafx.stage.Stage;

/**
 * ScreenManager 를 통해 게임 화면을 전환
 * stage 는 앱을 한번 실행하면 완전 종료할 때까지 살아있기에 private final 로 둠
 * currentScreen 은 게임을 실행할 때마다 생성되므로, 앱 실행 후 여러 번 만들 수 있게 둬야 함
 */

public class ScreenManager {
    public static final double MENU_BASE_WIDTH = 480;
    public static final double MENU_BASE_HEIGHT = 640;

    private final Stage stage;
    private final ScoreStore scoreStore = new ScoreStore(false);
    private final ScoreStore itemScoreStore = new ScoreStore(true);
    private ActiveScreen currentScreen;
    private Runnable onLeaveCurrentScreen;
    private P2PFlow p2p;   // P2P 대전 흐름 (처음 쓸 때 만든다)
    private ChangeListener<Boolean> focusListener; 

    // 현재 화면의 루트와 전달받는 게임뷰로 group과 stackpane를 만들어, 화면 크기 조절 시 scale 변환을 적용할 수 있게 할거임
    private Parent currentContent;
    private StackPane currentWrapper;

    // 현재 화면의 기준 해상도 저장
    private double currentBaseWidth = MENU_BASE_WIDTH;
    private double currentBaseHeight = MENU_BASE_HEIGHT;

    public ScreenManager(Stage stage){
        this.stage=stage;
        this.stage.setResizable(false);
    }

/**
     * 현재 모니터의 가용 해상도(작업표시줄 제외한 논리 픽셀 크기)를 가져와서
     * 3단계 프리셋(0.75, 1.0, 1.25)이 모니터 크기에 맞도록 실제 배율을 계산한다.
     * - 기본(1.0)일 때 모니터 세로 높이의 약 70%를 차지하도록 기준 배율을 잡음 (일반 FHD~4K 모두 대응)
     */
    public static double computeMonitorFittedScale(double presetScale, double baseWidth, double baseHeight) {
        Rectangle2D visualBounds = Screen.getPrimary().getVisualBounds();
        double screenW = visualBounds.getWidth();
        double screenH = visualBounds.getHeight();

        // 모니터 높이의 70%를 1.0배율 기준으로 삼되, 너무 작아지거나 커지지 않게 보정
        double baseFitRatio = (screenH * 0.70) / MENU_BASE_HEIGHT;
        // 만약 일반 모니터(1080p 등)에서 원래 픽셀(1.0) 그대로 쓰고 싶다면 기본값을 최소 1.0 이상으로 유지
        if (baseFitRatio < 1.0 && screenH >= 800) {
            baseFitRatio = 1.0;
        }

        double actualScale = baseFitRatio * presetScale;

        // 화면 밖으로 절대 넘치지 않도록 최대 크기 제한 (모니터 가용 영역의 90% 이내)
        double maxScaleW = (screenW * 0.90) / baseWidth;
        double maxScaleH = (screenH * 0.90) / baseHeight;
        return Math.min(actualScale, Math.min(maxScaleW, maxScaleH));
    }

    /**
     * 현재 프리셋 배율(0.75 / 1.0 / 1.25)에 따른 실제 창 해상도(가로x세로) 문자열을 반환한다.
     */
    public static String getResolutionText(double presetScale) {
        double s = computeMonitorFittedScale(presetScale, MENU_BASE_WIDTH, MENU_BASE_HEIGHT);
        int w = (int) Math.round(MENU_BASE_WIDTH * s);
        int h = (int) Math.round(MENU_BASE_HEIGHT * s);
        return w + "×" + h;
    }
    /**
     * 이전 currentScreen 이 남아, 계속 게임이 돌아가는 경우를 막기 위해 null 로 초기화
     * listener 가 게임이 끝나도 남아있어, 이를 없애는 기능 추가
     */
    private void stopCurrentGame(){
        if (onLeaveCurrentScreen != null) {
            onLeaveCurrentScreen.run();
            onLeaveCurrentScreen = null;
        }
        if(currentScreen != null){
            if (focusListener != null) {
                stage.focusedProperty().removeListener(focusListener);
            }
            currentScreen.stop();
            currentScreen=null;
            focusListener=null; 
        }
    }

    /**
     * start 함수에서 시작화면을 불러오는 함수
     */
    public void showStartMenu() throws IOException {
        showStartMenu(null);
    }

    /**
     * 시작화면을 불러오고, 필요 시 하단 안내 메시지를 함께 표시한다.
     * 해상도 변경/초기화 시 설정 화면(showSettings)과 동일하게 Scene을 재마운트해 창 크기를 정확히 맞춘다.
     */
    public void showStartMenu(String initialMessage) throws IOException {
        stopCurrentGame();

        FXMLLoader loader = new FXMLLoader(getClass().getResource("/com/tetr11s/fxml/start_menu.fxml"));
        Parent root = loader.load();

        StartMenuController controller = loader.getController();
        controller.setScreenManager(this);
        if (initialMessage != null && !initialMessage.isBlank()) {
            controller.showMessage(initialMessage);
        }
        onLeaveCurrentScreen = controller::stop;

        stage.setTitle("Tetr11s");
        mountScene(root, MENU_BASE_WIDTH, MENU_BASE_HEIGHT);
    }

    /** 메인 화면에서 크기 변경·초기화 후 설정 화면과 동일한 방식으로 창을 리프레시한다. */
    public void refreshStartMenu(String message) {
        try {
            showStartMenu(message);
        } catch (IOException e) {
            throw new RuntimeException("시작 메뉴를 새로고침할 수 없습니다.", e);
        }
    }

    /**
     * 시작화면에서 '시작' 버튼을 누르면 게임을 실행하는 함수
     * 게임뷰의 씬을 게임스크린의 씬에 연결한다
     */
    // 기존에 인자가 없던 showGame()은 기본적으로 일반 모드(false)로 실행되도록 연동
    public void showGame() {
        showGame(false);
    }

    // 아이템 모드 여부(isItemMode)를 받아오는 핵심 showGame 메서드
    public void showGame(boolean isItemMode) {
        stopCurrentGame();

        Difficulty difficulty = SettingsStore.loadDifficulty();

        // 1. 모드에 따라 일반 GameManager 또는 ItemGameManager를 동적으로 생성
        GameManager game;
        if (isItemMode) {
            // 릴리즈 빌드: 버그판 토글을 숨겼으므로, 예전에 저장된 버그판 설정이 남아 있어도 항상 정상 규칙으로 시작한다
            // game = new ItemGameManager(difficulty, SettingsStore.loadItemBugMode());
            game = new ItemGameManager(difficulty, false);
        } else {
            game = new GameManager(difficulty);
        }

        KeyBindings bindings = new KeyBindings();

        // 2. GameView 생성 시 선택된 game 객체를 주입
        GameView view = new GameView(game, new DefaultPalette(), bindings);
        GameController controller = new GameController(game, view, bindings, score -> {
            try {
                endGame(difficulty, score, isItemMode);
            } catch (IOException e) {
                throw new RuntimeException("스코어보드 화면을 열 수 없습니다.", e);
            }
        }, () -> showGame(isItemMode));   // 게임오버 뒤 Enter: 같은 모드로 새 게임

        focusListener = (obs, wasFocused, isFocused) -> {
            if (!isFocused) {
                controller.releaseAllKeys();
            }
        };
        stage.focusedProperty().addListener(focusListener);

        // 기존 GameScreen 구조와 호환되도록 구성
        Scene scene = new Scene(view);
        scene.setOnKeyPressed(controller::onKeyPressed);
        scene.setOnKeyReleased(controller::onKeyReleased);

        GameScreen screen = new GameScreen(controller, view, scene);

        currentScreen = screen;
        stage.setTitle(isItemMode ? "Tetr11s - 아이템 모드" : "Tetr11s");

        Scene gameScene = mountScene(screen.view(), GameView.BASE_WIDTH, GameView.BASE_HEIGHT);
        screen.attachToScene(gameScene);
        currentScreen.start();
    }

    /** 로컬 2인 대전 모드 선택 화면 (일반 / 아이템 / 시간제한 / 돌아가기) */
    public void showBattleModeMenu() throws IOException {
        showBattleModeMenu(false);
    }

    /** AI 대전 모드 선택 화면 (일반 / 아이템 / 시간제한 / 돌아가기) */
    public void showAiBattleModeMenu() throws IOException {
        showBattleModeMenu(true);
    }

    private void showBattleModeMenu(boolean vsAi) throws IOException {
        stopCurrentGame();

        FXMLLoader loader = new FXMLLoader(getClass().getResource("/com/tetr11s/fxml/menu_screen.fxml"));
        Parent root = loader.load();

        List<MenuScreenController.Item> items = new ArrayList<>();
        for (BattleMode mode : BattleMode.values()) {
            items.add(new MenuScreenController.Item(mode.displayName() + " 대전", mode.description(),
                    vsAi ? () -> showAiLevelMenu(mode) : () -> showBattle(mode)));
        }
        items.add(new MenuScreenController.Item("돌아가기", "대전 방식 선택으로 돌아갑니다.", this::showMultimode));

        MenuScreenController controller = loader.getController();
        controller.show(vsAi ? "AI BATTLE" : "BATTLE",
                vsAi ? "AI 대전 모드를 선택하세요" : "로컬 2인 대전 모드를 선택하세요",
                items, this::showMultimode);

        stage.setTitle(vsAi ? "Tetr11s - AI 대전" : "Tetr11s - 로컬 대전");
        mountScene(root, MENU_BASE_WIDTH, MENU_BASE_HEIGHT);
    }

    /** AI 대전에서 모드를 고른 뒤 AI 난이도를 고르는 화면 (Easy / Normal / Hard / 돌아가기) */
    public void showAiLevelMenu(BattleMode mode) throws IOException {
        stopCurrentGame();

        FXMLLoader loader = new FXMLLoader(getClass().getResource("/com/tetr11s/fxml/menu_screen.fxml"));
        Parent root = loader.load();

        List<MenuScreenController.Item> items = new ArrayList<>();
        for (Difficulty level : Difficulty.values()) {
            items.add(new MenuScreenController.Item(level.displayName(), AiProfile.descriptionFor(level),
                    () -> showAiBattle(mode, level)));
        }
        items.add(new MenuScreenController.Item("돌아가기", "AI 대전 모드 선택으로 돌아갑니다.",
                this::showAiBattleModeMenu));

        Difficulty gameSpeed = SettingsStore.loadDifficulty();
        MenuScreenController controller = loader.getController();
        controller.show("AI LEVEL",
                mode.displayName() + " 대전 · AI 난이도 선택 (게임 속도: " + gameSpeed.displayName() + ")",
                items, this::showAiBattleModeMenu);

        stage.setTitle("Tetr11s - AI 난이도");
        mountScene(root, MENU_BASE_WIDTH, MENU_BASE_HEIGHT);
    }

    /**
     * 선택한 모드로 로컬 2인 대전을 시작한다.
     * 대전 종료 시 스코어보드에 기록하지 않고 바로 시작 메뉴로 돌아간다.
     */
    public void showBattle(BattleMode mode) {
        startBattle(mode, null);
    }

    /**
     * 선택한 모드로 AI 대전을 시작한다. 플레이어 2를 AI가 조작한다.
     * 게임 속도는 설정의 난이도를, AI 세기는 aiLevel을 따른다.
     */
    public void showAiBattle(BattleMode mode, Difficulty aiLevel) {
        startBattle(mode, Objects.requireNonNull(aiLevel, "aiLevel"));
    }

    // aiLevel이 null이면 2인 대전
    private void startBattle(BattleMode mode, Difficulty aiLevel) {
        boolean vsAi = aiLevel != null;
        stopCurrentGame();

        Difficulty difficulty = SettingsStore.loadDifficulty();
        BattleManager battle = BattleManager.create(mode, difficulty);
        BattleKeyBindings bindings = new BattleKeyBindings();
        KeyBindings playerKeys = vsAi ? new KeyBindings() : null;
        BattleView view = new BattleView(battle, new DefaultPalette(), bindings, aiLevel, playerKeys);

        BattleController controller = new BattleController(
                battle,
                view,
                bindings,
                () -> {
                    try {
                        showStartMenu();
                    } catch (IOException e) {
                        throw new RuntimeException("시작 메뉴를 열 수 없습니다.", e);
                    }
                },
                () -> startBattle(mode, aiLevel),
                Platform::exit,
                vsAi ? AiProfile.forDifficulty(aiLevel) : null, playerKeys);

        BattleScreen screen = new BattleScreen(controller, view);
        focusListener = (obs, wasFocused, isFocused) -> {
            if (!isFocused) {
                screen.releaseAllKeys();
            }
        };
        stage.focusedProperty().addListener(focusListener);

        currentScreen = screen;
        stage.setTitle((vsAi ? "Tetr11s - AI 대전 (" : "Tetr11s - 대전 (") + mode.displayName() + ")");

        Scene battleScene = mountScene(screen.view(), BattleView.BASE_WIDTH, BattleView.BASE_HEIGHT);
        screen.attachToScene(battleScene);
        currentScreen.start();
    }

    public void showMultimode() throws IOException{
        stopCurrentGame();

        FXMLLoader loader = new FXMLLoader(getClass().getResource("/com/tetr11s/fxml/menu_screen.fxml"));
        Parent root = loader.load();

        MenuScreenController controller = loader.getController();
        controller.show( "BATTLE", "대전 방식을 선택하세요", List.of(
            new MenuScreenController.Item("로컬 대전", "한 PC에서 두 명이 키보드를 나눠 대전합니다.",
                this::showBattleModeMenu),
            new MenuScreenController.Item("AI 대전", "AI와 대전합니다. 모드를 고른 뒤 AI 난이도를 고릅니다.",
                this::showAiBattleModeMenu),
            new MenuScreenController.Item("P2P 대전", "두 PC를 네트워크로 연결해 대전합니다.",
                this::showP2PMenu),
            new MenuScreenController.Item("돌아가기", "시작 메뉴로 돌아갑니다.",
                this::showStartMenu)),
            this::showStartMenu );

            stage.setTitle("Tetr11s - 대전 모드");
            mountScene(root, MENU_BASE_WIDTH, MENU_BASE_HEIGHT);
    } 

        /** P2P 대전 첫 화면 (서버 열기 / 서버에 접속 / 돌아가기) */
    public void showP2PMenu() throws IOException {
        showP2PMenu(null);
    }

    /**
     * P2P 대전 첫 화면. 요구사항의 "P2P 대전 모드에 처음 들어갔을 때의 화면"이다
     * 연결이 끊기는 등으로 돌아올 때는 message에 이유를 담아 아래쪽에 보여 준다
     */
    public void showP2PMenu(String message) throws IOException {
        stopCurrentGame();

        FXMLLoader loader = new FXMLLoader(getClass().getResource("/com/tetr11s/fxml/menu_screen.fxml"));
        Parent root = loader.load();

        MenuScreenController controller = loader.getController();
        controller.show("P2P", "서버 또는 클라이언트를 고르세요", List.of(
                new MenuScreenController.Item("서버 열기", "내 IP를 알려 주고 상대가 접속하기를 기다립니다.",
                        () -> p2p().openHost()),
                new MenuScreenController.Item("서버에 접속", "상대가 연 서버의 IP를 입력해 접속합니다.",
                        () -> p2p().openJoin()),
                new MenuScreenController.Item("돌아가기", "대전 방식 선택으로 돌아갑니다.",
                        this::showMultimode)),
                this::showMultimode);
        if (message != null && !message.isBlank()) {
            controller.showMessage(message);
        }

        stage.setTitle("Tetr11s - P2P 대전");
        mountScene(root, MENU_BASE_WIDTH, MENU_BASE_HEIGHT);
    }

    /** P2P 서버 대기 화면을 띄우고, 그 화면을 다룰 수 있는 HostWaitView를 돌려준다 */
    public HostWaitView showP2PHostScreen() throws IOException {
        return mountP2PScreen("p2p_host.fxml", "Tetr11s - P2P 서버");
    }

    /** P2P 클라이언트 접속 화면을 띄우고, 그 화면을 다룰 수 있는 JoinView를 돌려준다 */
    public JoinView showP2PJoinScreen() throws IOException {
        return mountP2PScreen("p2p_join.fxml", "Tetr11s - P2P 접속");
    }

    /** P2P 로비를 띄우고, 그 화면을 다룰 수 있는 LobbyView를 돌려준다 */
    public LobbyView showP2PLobbyScreen() throws IOException {
        P2PLobbyController controller = mountP2PScreen("p2p_lobby.fxml", "Tetr11s - P2P 대기실");
        controller.setEndActions(
                () -> {
                    if (p2p != null) {
                        p2p.close();
                    }
                    try {
                        showStartMenu();
                    } catch (IOException e) {
                        throw new RuntimeException("시작 메뉴를 열 수 없습니다.", e);
                    }
                },
                () -> {
                    shutdown();
                    Platform.exit();
                });
        return controller;
    }

    public void showP2PBattle(P2PBattle battle) {
        stopCurrentGame();

        KeyBindings bindings = new KeyBindings();
        P2PBattleView view = new P2PBattleView(battle, new DefaultPalette(), bindings);
        P2PBattleController controller = new P2PBattleController(battle, view, bindings);
        focusListener = (obs, wasFocused, isFocused) -> { if (!isFocused) controller.releaseAllKeys(); };
        stage.focusedProperty().addListener(focusListener);
        currentScreen = controller;
        stage.setTitle("Tetr11s - P2P 대전 (" + battle.mode().displayName() + ")");
        Scene battleScene = mountScene(controller.view(), P2PBattleView.BASE_WIDTH, P2PBattleView.BASE_HEIGHT);
        controller.attachToScene(battleScene);
        controller.start();
    }

    // P2P 화면 하나를 읽어서 붙이고, 그 화면의 컨트롤러를 돌려준다
    private <T> T mountP2PScreen(String fxml, String title) throws IOException {
        stopCurrentGame();

        FXMLLoader loader = new FXMLLoader(getClass().getResource("/com/tetr11s/fxml/" + fxml));
        Parent root = loader.load();

        stage.setTitle(title);
        mountScene(root, MENU_BASE_WIDTH, MENU_BASE_HEIGHT);
        return loader.getController();
    }

    // 설정화면뷰를 씬에 연결한다
    public void showSettings() {
        showSettings(true);
    }

    private void showSettings(boolean playShutter) {
        stopCurrentGame();

        SettingsView view = new SettingsView(
                new DefaultPalette(),
                new KeyBindings(),
                new BattleKeyBindings(),
                () -> {
                    try {
                        showStartMenu();
                    } catch (IOException e) {
                        throw new RuntimeException("시작 메뉴를 열 수 없습니다.", e);
                    }
                },
                scale -> {
                    // 해상도 프리셋이 바뀌면 창 크기를 저장한 뒤 셔터 재연출 없이 설정 화면을 리프레시함
                    SettingsStore.saveScale(scale);
                    showSettings(false);
                },
                playShutter);
        onLeaveCurrentScreen = view::stop;

        stage.setTitle("Tetr11s - 설정");
        mountScene(view, SettingsView.BASE_WIDTH, SettingsView.BASE_HEIGHT);
    }
    /**
     * 스코어보드 화면 (시작 메뉴의 '스코어보드'에서 들어올 때). 강조할 기록 없이 저장된 순위표를 보여준다
     */
    public void showScoreboard() throws IOException {
        showScoreboard(loadAllBoards(false), loadAllBoards(true),
                SettingsStore.loadDifficulty(), ScoreBoardController.NO_HIGHLIGHT, false);
    }

    /**
     * 스코어보드 화면. 아래쪽에서 '시작 메뉴로' 또는 '게임 종료'를 고른다
     *
     * @param boards 난이도별 순위표
     * @param difficulty 처음 보여줄 난이도
     * @param highlightRank 방금 추가된 기록의 순위 (0 = 1위). 없으면 NO_HIGHLIGHT
     */
    private void showScoreboard(Map<Difficulty, ScoreBoard> boards, Map<Difficulty, ScoreBoard> itemBoards,
                                Difficulty difficulty, int highlightRank, boolean itemMode) throws IOException {
        stopCurrentGame();

        FXMLLoader loader = new FXMLLoader(getClass().getResource("/com/tetr11s/fxml/score_board.fxml"));
        Parent root = loader.load();

        ScoreBoardController controller = loader.getController();
        controller.show(boards, itemBoards, difficulty, highlightRank, itemMode, () -> {
            try {
                showStartMenu();
            } catch (IOException e) {
                throw new RuntimeException("시작 메뉴를 열 수 없습니다.", e);
            }
        }, Platform::exit);

        stage.setTitle("Tetr11s - 스코어보드");
        mountScene(root, MENU_BASE_WIDTH, MENU_BASE_HEIGHT);
    }

/**
     * 모든 화면(메뉴, 설정, 게임, 스코어보드, 이름입력)을 Group + StackPane으로 감싸서
     * 확대/축소 시 내용물과 윈도우 창 크기가 완벽히 일치하도록 마운트한다.
     */
    private Scene mountScene(Parent content, double baseWidth, double baseHeight) {
        this.currentContent = content;
        this.currentBaseWidth = baseWidth;
        this.currentBaseHeight = baseHeight;

        if (content instanceof Region region) {
            region.setPrefSize(baseWidth, baseHeight);
            region.setMinSize(baseWidth, baseHeight);
            region.setMaxSize(baseWidth, baseHeight);
        }

        Group scaledGroup = new Group(content);
        StackPane wrapper = new StackPane(scaledGroup);
        wrapper.setAlignment(Pos.CENTER);
        wrapper.setStyle("-fx-background-color: #090a16;");
        this.currentWrapper = wrapper;

        double presetScale = SettingsStore.loadScale();
        double actualScale = computeMonitorFittedScale(presetScale, baseWidth, baseHeight);
        double targetW = Math.round(baseWidth * actualScale);
        double targetH = Math.round(baseHeight * actualScale);

        content.setScaleX(actualScale);
        content.setScaleY(actualScale);

        // 래퍼의 크기도 명시적으로 고정
        wrapper.setPrefSize(targetW, targetH);
        wrapper.setMinSize(targetW, targetH);
        wrapper.setMaxSize(targetW, targetH);

        Scene scene = new Scene(wrapper, targetW, targetH);
        stage.setScene(scene);
        
        // 창 크기를 강제로 대상 해상도에 맞게 재설정
        applyStageSize(targetW, targetH);
        stage.show();

        if (content.isFocusTraversable()) {
            Platform.runLater(content::requestFocus);
        }
        return scene;
    }
    
    public void applyScale(double presetScale) {
        if (currentContent == null || currentWrapper == null) {
            return;
        }

        double actualScale = computeMonitorFittedScale(presetScale, currentBaseWidth, currentBaseHeight);
        double targetW = Math.round(currentBaseWidth * actualScale);
        double targetH = Math.round(currentBaseHeight * actualScale);

        // 1. 내부 컨텐츠 스케일 적용
        currentContent.setScaleX(actualScale);
        currentContent.setScaleY(actualScale);

        // 2. 래퍼(StackPane) 크기를 실제 스케일된 목표 크기로 지정
        currentWrapper.setPrefSize(targetW, targetH);
        currentWrapper.setMinSize(targetW, targetH);
        currentWrapper.setMaxSize(targetW, targetH);
        currentWrapper.requestLayout();

        // 3. 정확한 스케일 적용 크기(targetW, targetH)를 전달
        applyStageSize(targetW, targetH);
    }

    private void applyStageSize(double scaledWidth, double scaledHeight) {
        Platform.runLater(() -> {
            stage.setResizable(true);
            
            Scene scene = stage.getScene();
            if (scene != null) {
                scene.setRoot(currentWrapper);
            }
            
            // 래퍼 크기에 맞춰 Scene 크기 우선 갱신
            currentWrapper.setPrefSize(scaledWidth, scaledHeight);
            stage.sizeToScene();
            
            // 이미 계산된 실제 스케일 크기(scaledWidth, scaledHeight)를 윈도우 창 크기로 직접 주입
            stage.setWidth(scaledWidth);
            stage.setHeight(scaledHeight);
            
            stage.sizeToScene();
            stage.setResizable(false);
            stage.centerOnScreen();
        });
    }

    private void resizeStageToWrapper() {
        // Windows HiDPI(4K)에서 setResizable(false) 상태일 때 sizeToScene() 여백 오차를 막기 위해
        // 잠깐 제약을 풀고 sizeToScene() 수행 후 다시 고정하고 화면 중앙에 배치
        stage.setResizable(true);
        stage.sizeToScene();
        stage.setResizable(false);
        stage.centerOnScreen();
    }
    /**
     * 게임이 끝났을 때 (게임오버 후 Esc, 일시정지 후 Esc)
     * 순위권 점수면 이름 입력 화면, 아니면 바로 스코어보드로 간다
     */
    private void endGame(Difficulty difficulty, int score, boolean itemMode) throws IOException {
        ScoreStore store = itemMode ? itemScoreStore : scoreStore;
        ScoreBoard board = store.load(difficulty);
        if (score > 0 && board.qualifies(score)) {
            showNameInput(difficulty, score, itemMode);
        } else {
            showScoreboard(loadAllBoards(false), loadAllBoards(true),
                    difficulty, ScoreBoardController.NO_HIGHLIGHT, itemMode);
        }
    }

    /**
     * 이름 입력 화면. 이름이 확정되면 기록을 저장하고 스코어보드로 간다
     */
    private void showNameInput(Difficulty difficulty, int score, boolean itemMode) throws IOException {
        stopCurrentGame();

        FXMLLoader loader = new FXMLLoader(getClass().getResource("/com/tetr11s/fxml/name_input.fxml"));
        Parent root = loader.load();

        NameInputController controller = loader.getController();
        controller.show(score, name -> {
            ScoreStore store = itemMode ? itemScoreStore : scoreStore;
            ScoreBoard board = store.load(difficulty);
            int rank = board.add(new ScoreEntry(name, score));
            save(difficulty, board, itemMode);

            // 다른 난이도는 파일에서, 이 난이도는 방금 기록을 넣은 순위표 그대로 (저장에 실패해도 화면에는 보이도록)
            Map<Difficulty, ScoreBoard> boards = loadAllBoards(false);
            Map<Difficulty, ScoreBoard> itemBoards = loadAllBoards(true);
            (itemMode ? itemBoards : boards).put(difficulty, board);
            try {
                showScoreboard(boards, itemBoards, difficulty, rank, itemMode);
            } catch (IOException e) {
                throw new RuntimeException("스코어보드 화면을 열 수 없습니다.", e);
            }
        });

        stage.setTitle("Tetr11s - 기록");
        mountScene(root, MENU_BASE_WIDTH, MENU_BASE_HEIGHT);
    }

    // 모든 난이도의 순위표를 파일에서 읽는다
    private Map<Difficulty, ScoreBoard> loadAllBoards(boolean itemMode) {
        Map<Difficulty, ScoreBoard> boards = new EnumMap<>(Difficulty.class);
        ScoreStore store = itemMode ? itemScoreStore : scoreStore;
        for (Difficulty difficulty : Difficulty.values()) {
            boards.put(difficulty, store.load(difficulty));
        }
        return boards;
    }

    // 기록을 순위표에 넣고 파일에 저장한다. 저장에 실패해도 게임은 계속된다
    private void save(Difficulty difficulty, ScoreBoard board, boolean itemMode) {
        try {
            (itemMode ? itemScoreStore : scoreStore).save(difficulty, board);
        } catch (IllegalStateException e) {
            System.err.println("기록을 저장하지 못했습니다: " + e.getMessage());
        }
    }

    // 리프레시
    // 설정 화면에서 해상도를 바꿨을 때 창을 리프레시(재마운트)하는 메서드
    public void refreshSettings() {
        showSettings();
    }

    // ----- P2P 대전 -----

    /** P2P 흐름 담당 (처음 쓸 때 만든다) */
    private P2PFlow p2p() {
        if (p2p == null) {
            p2p = new P2PFlow(new P2PScreens(), Platform::runLater, P2PFlow.Config.DEFAULT,
                    new RecentHosts(), LocalAddresses::find, SettingsStore::loadDifficulty);
        }
        return p2p;
    }

    /** 프로그램이 끝날 때 (TetrisApp.stop): P2P 연결이 있으면 상대에게 나간다고 알리고 닫는다 */
    public void shutdown() {
        if (p2p != null) {
            p2p.shutdown();
        }
    }

    /** P2P 흐름이 화면을 바꿀 때 쓰는 것. FXML을 못 읽는 건 프로그램 오류라 예외로 알린다 */
    private final class P2PScreens implements P2PFlow.Screens {

        @Override
        public void showMenu(String message) {
            open(() -> {
                showP2PMenu(message);
                return null;
            });
        }

        @Override
        public HostWaitView showHostWait() {
            return open(ScreenManager.this::showP2PHostScreen);
        }

        @Override
        public JoinView showJoin() {
            return open(ScreenManager.this::showP2PJoinScreen);
        }

        @Override
        public LobbyView showLobby() {
            return open(ScreenManager.this::showP2PLobbyScreen);
        }

        @Override
        public void showBattle(P2PBattle battle) {
            showP2PBattle(battle);
        }
    }

    @FunctionalInterface
    private interface ScreenOpener<T> {
        T open() throws IOException;
    }

    private static <T> T open(ScreenOpener<T> opener) {
        try {
            return opener.open();
        } catch (IOException e) {
            throw new UncheckedIOException("화면을 열 수 없습니다.", e);
        }
    }
    
}
