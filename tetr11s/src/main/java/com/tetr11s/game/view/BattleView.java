package com.tetr11s.game.view;

import java.util.List;
import java.util.Objects;

import com.tetr11s.game.Difficulty;
import com.tetr11s.game.ai.AiProfile;
import com.tetr11s.game.battle.BattleManager;
import com.tetr11s.game.battle.BattleMode;
import com.tetr11s.game.battle.BattleResult;
import com.tetr11s.game.controller.BattleKeyBindings;
import com.tetr11s.game.controller.GameAction;
import com.tetr11s.settings.DefaultPalette;
import com.tetr11s.settings.KeyBindings;
import com.tetr11s.ui.SpinningFurBoxView;
import com.tetr11s.ui.UiSkin;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

/**
 * 로컬 2인 대전 화면 전체(1윈도우 2보드).
 *
 * 상단 터미널 바(모드명 · 남은 시간 타이머 · ESC 안내), 중앙 대칭 2인 보드(P1 | 회전 박스 | P2),
 * 그리고 승패가 결정됐을 때 덮어 올라오는 초록 터미널 결과 팝업으로 구성된다.
 */
public class BattleView extends StackPane {

    // 양쪽 플레이어(홀드 142 + 보드 320 + 사이드바 158 + 간격 16 = 636 × 2) + 중앙 3D 박스(62) + 여백
    public static final double BASE_WIDTH = 1370;
    public static final double BASE_HEIGHT = 690 + BoardView.BUFFER_HEIGHT;

    private static final long TIMER_URGENT_MS = 10_000L;

    private static final Color P1_ACCENT = Color.rgb(90, 210, 255);
    private static final Color P2_ACCENT = Color.rgb(255, 145, 95);
    private static final Color DRAW_COLOR = Color.rgb(245, 220, 90);
    private static final Color URGENT_COLOR = Color.rgb(255, 90, 90);
    private static final List<String> RESULT_MENU_LABELS = List.of("다시 대전", "시작 메뉴로", "게임 종료");
    private static final String MENU_ITEM_STYLE =
            "-fx-pref-width: 240; -fx-alignment: center; -fx-padding: 7 0 7 0; "
            + "-fx-font-family: 'Gulim', 'Dotum', 'Malgun Gothic'; -fx-font-size: 16px; "
            + "-fx-text-fill: #03fa05; -fx-border-color: rgba(3, 250, 5, 0.45); -fx-border-width: 1;";
    private static final String MENU_ITEM_SELECTED_STYLE =
            "-fx-pref-width: 240; -fx-alignment: center; -fx-padding: 7 0 7 0; "
            + "-fx-font-family: 'Gulim', 'Dotum', 'Malgun Gothic'; -fx-font-size: 16px; -fx-font-weight: bold; "
            + "-fx-background-color: #f0f000; -fx-text-fill: #0b110c; -fx-border-color: #03fa05; -fx-border-width: 1;";

    private final BattleManager battle;
    private final boolean vsAi;
    private final String p1Name;   // 보드 제목·승자 이름 (2인 대전: PLAYER 1 / PLAYER 2, AI 대전: PLAYER / AI)
    private final String p2Name;
    private final String p1Short;  // 결과 점수 줄의 짧은 이름 (2인 대전: P1 / P2, AI 대전: PLAYER / AI)
    private final String p2Short;
    private final BattlePlayerView p1View;
    private final BattlePlayerView p2View;
    private final SpinningFurBoxView centerBox;
    private final Label timerLabel;
    private final VBox resultOverlay;
    private final Label winnerLabel;
    private final Label resultDetailLabel;
    private final VBox resultMenuBox;
    private final List<Label> resultMenuItems;
    private final Label actionHintLabel;
    private final KeyHints hints;
    private List<Runnable> resultMenuActions = List.of();
    private int selectedResultIndex;
    private boolean paused;

    public BattleView(BattleManager battle, DefaultPalette palette, BattleKeyBindings bindings) {
        this(battle, palette, bindings, null, null);
    }

    /**
     * @param aiLevel AI 대전이면 AI 난이도, 2인 대전이면 null.
     * @param playerKeys AI 대전이면 사람이 쓰는 싱글 모드 키, 2인 대전이면 null              
     */
    public BattleView(BattleManager battle, DefaultPalette palette, BattleKeyBindings bindings, Difficulty aiLevel, KeyBindings playerKeys) {
        if ((aiLevel == null) != (playerKeys == null)) {
            throw new IllegalArgumentException("AI 대전에는 aiLevel과 playerKeys가 둘 다 필요함");
        }
        
        this.battle = Objects.requireNonNull(battle, "battle");
        Objects.requireNonNull(palette, "palette");
        Objects.requireNonNull(bindings, "bindings");
        this.vsAi = aiLevel != null;
        this.hints = vsAi ? KeyHints.solo(playerKeys) : KeyHints.LOCAL;

        this.p1Name = vsAi ? "PLAYER" : "PLAYER 1";
        this.p2Name = vsAi ? "AI" : "PLAYER 2";
        this.p1Short = vsAi ? "PLAYER" : "P1";
        this.p2Short = vsAi ? "AI" : "P2";
        String p1Help = vsAi ? soloHelpText(playerKeys) : bindings.helpTextFor(1);   // ← helpTextForBoth() 대신
        String p2Help = vsAi ? buildAiHelpText(aiLevel) : bindings.helpTextFor(2);

        this.p1View = new BattlePlayerView(
                p1Name, P1_ACCENT, battle.getPlayer1(), palette, p1Help, true);
        this.p2View = new BattlePlayerView(
                p2Name, P2_ACCENT, battle.getPlayer2(), palette, p2Help, false);

        // ----- 상단 바 -----
        String modeText = (vsAi ? "AI 대전 · " : "로컬 대전 · ") + battle.getMode().displayName()
                + " (" + battle.getPlayer1().getDifficulty().displayName() + ")"
                + (vsAi ? " · AI: " + aiLevel.displayName() : "");
        Label modeLabel = new Label(modeText);
        modeLabel.setFont(UiSkin.terminalFont(15, true));
        modeLabel.setTextFill(UiSkin.PHOSPHOR_GREEN);

        this.timerLabel = new Label(battle.getMode() == BattleMode.TIME_LIMIT
                ? formatRemainingTime(battle.getRemainingMillis())
                : "VS");
        timerLabel.setFont(Font.font("Monospaced", FontWeight.BOLD, 24));
        timerLabel.setTextFill(Color.WHITE);

        Label exitHint = new Label(hints.pause());
        exitHint.setFont(UiSkin.terminalFont(13, false));
        exitHint.setTextFill(UiSkin.PHOSPHOR_GREEN_DIM);

        BorderPane topBar = new BorderPane();
        topBar.setLeft(modeLabel);
        topBar.setCenter(timerLabel);
        topBar.setRight(exitHint);
        BorderPane.setAlignment(modeLabel, Pos.CENTER_LEFT);
        BorderPane.setAlignment(timerLabel, Pos.CENTER);
        BorderPane.setAlignment(exitHint, Pos.CENTER_RIGHT);
        topBar.setPadding(new Insets(6, 14, 6, 14));
        topBar.setStyle("-fx-background-color: rgba(14, 20, 15, 0.92); "
                + "-fx-border-color: #03fa05; -fx-border-width: 1.5;");

        // ----- 중앙 2인 대칭 보드 + 가운데 3D 회전 박스 -----
        Region upperDivider = new Region();
        upperDivider.setPrefWidth(2);
        upperDivider.setMaxWidth(2);
        upperDivider.setStyle("-fx-background-color: rgba(3, 250, 5, 0.45);");
        VBox.setVgrow(upperDivider, Priority.ALWAYS);

        this.centerBox = new SpinningFurBoxView(60);

        Region lowerDivider = new Region();
        lowerDivider.setPrefWidth(2);
        lowerDivider.setMaxWidth(2);
        lowerDivider.setStyle("-fx-background-color: rgba(3, 250, 5, 0.45);");
        VBox.setVgrow(lowerDivider, Priority.ALWAYS);

        VBox centerColumn = new VBox(8, upperDivider, centerBox, lowerDivider);
        centerColumn.setAlignment(Pos.CENTER);
        centerColumn.setPrefWidth(62);
        centerColumn.setMinWidth(62);
        centerColumn.setMaxWidth(62);

        HBox arenas = new HBox(4, p1View, centerColumn, p2View);
        arenas.setAlignment(Pos.CENTER);

        BorderPane mainLayout = new BorderPane();
        mainLayout.setTop(topBar);
        mainLayout.setCenter(arenas);
        BorderPane.setMargin(topBar, new Insets(0, 0, 6, 0));
        mainLayout.setPadding(new Insets(10, 10, 10, 10));

        // ----- 초록 터미널 일시정지 / 승패 결과 팝업 -----
        this.winnerLabel = new Label("");
        winnerLabel.setFont(UiSkin.terminalFont(34, true));

        this.resultDetailLabel = new Label("");
        resultDetailLabel.setFont(UiSkin.terminalFont(17, true));
        resultDetailLabel.setTextFill(UiSkin.PHOSPHOR_GREEN);

        this.resultMenuItems = RESULT_MENU_LABELS.stream().map(Label::new).toList();
        for (int i = 0; i < resultMenuItems.size(); i++) {
            int index = i;
            Label item = resultMenuItems.get(i);
            item.setCursor(Cursor.HAND);
            item.setOnMouseEntered(event -> setResultMenuSelection(index));
            item.setOnMouseClicked(event -> {
                if (index < resultMenuActions.size()) {
                    resultMenuActions.get(index).run();
                }
            });
        }
        this.resultMenuBox = new VBox(8);
        resultMenuBox.setAlignment(Pos.CENTER);
        resultMenuBox.getChildren().addAll(resultMenuItems);
        resultMenuBox.setVisible(false);
        resultMenuBox.setManaged(false);
        setResultMenuSelection(0);

        this.actionHintLabel = new Label(hints.result());
        actionHintLabel.setFont(UiSkin.terminalFont(14, false));
        actionHintLabel.setTextFill(UiSkin.PHOSPHOR_GREEN_DIM);

        StackPane card = UiSkin.createTerminalPopupCard(
                vsAi ? "SYSTEM // AI BATTLE TERMINAL" : "SYSTEM // BATTLE TERMINAL",
                winnerLabel,
                UiSkin.terminalDivider(),
                resultDetailLabel,
                resultMenuBox,
                UiSkin.terminalDivider(),
                actionHintLabel);

        this.resultOverlay = UiSkin.createTerminalOverlay(card);

        UiSkin.applyMetalBackground(this);
        Region scrim = UiSkin.createMetalScrim(0.46);
        getChildren().addAll(scrim, mainLayout, resultOverlay);

        setPrefSize(BASE_WIDTH, BASE_HEIGHT);
        setMinSize(BASE_WIDTH, BASE_HEIGHT);
        setMaxSize(BASE_WIDTH, BASE_HEIGHT);
    }

    public BattlePlayerView player1View() {
        return p1View;
    }

    public BattlePlayerView player2View() {
        return p2View;
    }

    /** 회전 박스 및 양쪽 PC/원숭이 장식 애니메이션 타이머를 정지한다. */
    public void stopAnimations() {
        p1View.stopAnimations();
        p2View.stopAnimations();
        centerBox.stop();
    }

    /** 결과 오버레이 메뉴(다시 대전 / 시작 메뉴로 / 게임 종료)의 클릭 동작을 연결한다. */
    public void setResultMenuActions(Runnable onRestart, Runnable onStartMenu, Runnable onExitApp) {
        this.resultMenuActions = List.of(
                Objects.requireNonNull(onRestart, "onRestart"),
                Objects.requireNonNull(onStartMenu, "onStartMenu"),
                Objects.requireNonNull(onExitApp, "onExitApp"));
    }

    /** 결과 오버레이 메뉴의 선택 항목(0~2)을 강조 표시한다. */
    public void setResultMenuSelection(int index) {
        this.selectedResultIndex = Math.floorMod(index, resultMenuItems.size());
        for (int i = 0; i < resultMenuItems.size(); i++) {
            resultMenuItems.get(i).setStyle(i == selectedResultIndex ? MENU_ITEM_SELECTED_STYLE : MENU_ITEM_STYLE);
        }
    }

    /** 결과 오버레이 메뉴에서 현재 선택된 인덱스를 delta만큼 이동한다. */
    public void moveResultMenuSelection(int delta) {
        setResultMenuSelection(selectedResultIndex + delta);
    }

    /** 결과 오버레이 메뉴에서 현재 선택된 항목의 동작을 실행한다. */
    public void activateSelectedResultAction() {
        if (selectedResultIndex >= 0 && selectedResultIndex < resultMenuActions.size()) {
            resultMenuActions.get(selectedResultIndex).run();
        }
    }

    /** 대전 일시정지 표시 여부를 설정한다. 다음 refresh()부터 반영된다. */
    public void setPaused(boolean paused) {
        this.paused = paused;
    }

    /** 양쪽 플레이어 보드, 제한 시간 타이머, 일시정지/승패 오버레이를 현재 상태에 맞춰 갱신한다. */
    public void refresh() {
        p1View.refresh();
        p2View.refresh();

        if (battle.getMode() == BattleMode.TIME_LIMIT) {
            long rem = battle.getRemainingMillis();
            timerLabel.setText(formatRemainingTime(rem));
            timerLabel.setTextFill(rem <= TIMER_URGENT_MS ? URGENT_COLOR : Color.WHITE);
        }

        if (battle.isFinished()) {
            showResult(battle.getResult());
        } else if (paused) {
            showPaused();
        } else {
            resultOverlay.setVisible(false);
            resultOverlay.setMouseTransparent(true);
        }
    }

    private void showPaused() {
        winnerLabel.setText("PAUSED");
        winnerLabel.setTextFill(DRAW_COLOR);
        resultDetailLabel.setText(vsAi ? "AI 대전이 일시정지되었습니다" : "대전이 일시정지되었습니다");
        resultMenuBox.setVisible(false);
        resultMenuBox.setManaged(false);
        actionHintLabel.setText(hints.paused());
        resultOverlay.setMouseTransparent(true);
        resultOverlay.setVisible(true);
    }

    private void showResult(BattleResult result) {
        switch (result) {
            case PLAYER1_WIN -> {
                winnerLabel.setText(p1Name + " WIN!");
                winnerLabel.setTextFill(P1_ACCENT);
            }
            case PLAYER2_WIN -> {
                winnerLabel.setText(p2Name + " WIN!");
                winnerLabel.setTextFill(P2_ACCENT);
            }
            case DRAW -> {
                winnerLabel.setText("DRAW!");
                winnerLabel.setTextFill(DRAW_COLOR);
            }
        }
        resultDetailLabel.setText(String.format("%s %,d점   vs   %s %,d점",
                p1Short, battle.getPlayer1().getScore(), p2Short, battle.getPlayer2().getScore()));
        resultMenuBox.setVisible(true);
        resultMenuBox.setManaged(true);
        actionHintLabel.setText(hints.result());
        resultOverlay.setMouseTransparent(false);
        resultOverlay.setVisible(true);
    }

    /**
     * 남은 시간(ms)을 MM:SS 문자열로 변환한다.
     * 올림 처리((rem + 999) / 1000)로 0.1초 남았을 때 00:00으로 보이는 어색함을 막는다.
     */
    public static String formatRemainingTime(long remainingMs) {
        long clamped = Math.max(0L, remainingMs);
        long totalSeconds = (clamped + 999L) / 1000L;
        long minutes = totalSeconds / 60;
        long seconds = totalSeconds % 60;
        return String.format("%02d:%02d", minutes, seconds);
    }

    // AI 대전 플레이어 쪽 안내: 싱글 모드 키 (2인 대전 안내와 같은 모양)
    private static String soloHelpText(KeyBindings keys) {
        return String.join("\n",
                keyName(keys, GameAction.MOVE_LEFT) + " / " + keyName(keys, GameAction.MOVE_RIGHT) + " : 이동",
                keyName(keys, GameAction.SOFT_DROP) + " : 아래로",
                keyName(keys, GameAction.ROTATE_CW) + " : 회전",
                keyName(keys, GameAction.HARD_DROP) + " : 하드드롭",
                keyName(keys, GameAction.HOLD) + " : 홀드");
    }

    // 동작에 묶인 키의 이름 (예: Left, Space, C). 묶인 키가 없으면 "-"
    private static String keyName(KeyBindings keys, GameAction action) {
        KeyCode code = keys.keyFor(action);
        return code == null ? "-" : code.getName();
    }

    private record KeyHints(String pause, String paused, String result) {
        static final KeyHints LOCAL = new KeyHints(          // 2인 대전: 예전 글자 그대로
                "ESC : 일시정지",
                "Enter / P : 계속하기     |     Esc : 시작 메뉴로 나가기",
                "↑↓ 선택     |     Enter 확인     |     Esc 시작 메뉴");

        static KeyHints solo(KeyBindings keys) {              // AI 대전: 싱글 일시정지·종료 키
            String pause = keyName(keys, GameAction.PAUSE);
            String quit = keyName(keys, GameAction.QUIT);
            return new KeyHints(
                    pause + " / " + quit + " : 일시정지",
                    pause + " : 계속하기     |     " + quit + " : 시작 메뉴로 나가기",
                    "↑↓ 선택     |     Enter 확인     |     " + quit + " 시작 메뉴");
        }
    }

    private static String buildAiHelpText(Difficulty aiLevel) {
        AiProfile profile = AiProfile.forDifficulty(aiLevel);
        return String.join("\n",
                "AI가 조작합니다",
                "AI 등급 : " + aiLevel.displayName(),
                "홀드 : " + (profile.useHold() ? "사용" : "미사용"),
                "수 읽기 : " + (profile.lookahead() ? "다음 블럭 포함" : "현재 블럭"));
    }
}
