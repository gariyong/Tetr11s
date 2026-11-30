package com.tetr11s.game.view;

import java.util.List;
import java.util.Objects;

import com.tetr11s.game.Difficulty;
import com.tetr11s.game.battle.BattleManager;
import com.tetr11s.game.battle.BattleMode;
import com.tetr11s.game.battle.BattleResult;
import com.tetr11s.game.controller.BattleKeyBindings;
import com.tetr11s.settings.DefaultPalette;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

/**
 * 로컬 2인 대전 화면 전체(1윈도우 2보드).
 *
 * 상단 바(모드명 · 남은 시간 타이머 · ESC 안내), 중앙 대칭 2인 보드(P1 | P2),
 * 그리고 승패가 결정됐을 때 덮어 올라오는 결과 오버레이로 구성된다.
 */
public class BattleView extends StackPane {

    // 플레이어마다 홀드 칸(126) + 간격(14)이 들어가서 1040에서 280 늘었다
    public static final double BASE_WIDTH = 1320;
    public static final double BASE_HEIGHT = 690 + BoardView.BUFFER_HEIGHT;

    private static final long TIMER_URGENT_MS = 10_000L;

    private static final Color P1_ACCENT = Color.rgb(90, 210, 255);
    private static final Color P2_ACCENT = Color.rgb(255, 145, 95);
    private static final Color DRAW_COLOR = Color.rgb(245, 220, 90);
    private static final Color URGENT_COLOR = Color.rgb(255, 90, 90);
    private static final List<String> RESULT_MENU_LABELS = List.of("다시 대전", "시작 메뉴로", "게임 종료");
    private static final String MENU_ITEM_STYLE =
            "-fx-pref-width: 240; -fx-alignment: center; -fx-padding: 8 0 8 0; "
            + "-fx-font-family: 'Malgun Gothic'; -fx-font-size: 18px; "
            + "-fx-text-fill: #b4b4c8; -fx-background-radius: 6;";
    private static final String MENU_ITEM_SELECTED_STYLE =
            "-fx-pref-width: 240; -fx-alignment: center; -fx-padding: 8 0 8 0; "
            + "-fx-font-family: 'Malgun Gothic'; -fx-font-size: 18px; -fx-font-weight: bold; "
            + "-fx-background-color: #f0f000; -fx-text-fill: #12121c; -fx-background-radius: 6;";

    private final BattleManager battle;
    private final String p1Name;   // 보드 제목·승자 이름 (2인 대전: PLAYER 1 / PLAYER 2, AI 대전: PLAYER / AI)
    private final String p2Name;
    private final String p1Short;  // 결과 점수 줄의 짧은 이름 (2인 대전: P1 / P2, AI 대전: PLAYER / AI)
    private final String p2Short;
    private final BattlePlayerView p1View;
    private final BattlePlayerView p2View;
    private final Label timerLabel;
    private final VBox resultOverlay;
    private final Label winnerLabel;
    private final Label resultDetailLabel;
    private final VBox resultMenuBox;
    private final List<Label> resultMenuItems;
    private final Label actionHintLabel;
    private List<Runnable> resultMenuActions = List.of();
    private int selectedResultIndex;
    private boolean paused;

    public BattleView(BattleManager battle, DefaultPalette palette, BattleKeyBindings bindings) {
        this(battle, palette, bindings, null);
    }

    /**
     * @param aiLevel AI 대전이면 AI 난이도, 2인 대전이면 null.
     *                AI 대전에서는 플레이어 2를 "AI"로 표시하고, 플레이어 1 안내에 두 키 묶음을 함께 보여 주며,
     *                상단 바에 AI 난이도를 보여 준다
     */
    public BattleView(BattleManager battle, DefaultPalette palette, BattleKeyBindings bindings, Difficulty aiLevel) {
        this.battle = Objects.requireNonNull(battle, "battle");
        Objects.requireNonNull(palette, "palette");
        Objects.requireNonNull(bindings, "bindings");
        boolean vsAi = aiLevel != null;

        this.p1Name = vsAi ? "PLAYER" : "PLAYER 1";
        this.p2Name = vsAi ? "AI" : "PLAYER 2";
        this.p1Short = vsAi ? "PLAYER" : "P1";
        this.p2Short = vsAi ? "AI" : "P2";
        String p1Help = vsAi ? bindings.helpTextForBoth() : bindings.helpTextFor(1);
        String p2Help = vsAi ? "AI가 조작합니다" : bindings.helpTextFor(2);

        this.p1View = new BattlePlayerView(
                p1Name, P1_ACCENT, battle.getPlayer1(), palette, p1Help, true);
        this.p2View = new BattlePlayerView(
                p2Name, P2_ACCENT, battle.getPlayer2(), palette, p2Help, false);

        // ----- 상단 바 -----
        String modeText = (vsAi ? "AI 대전 · " : "로컬 대전 · ") + battle.getMode().displayName()
                + " (" + battle.getPlayer1().getDifficulty().displayName() + ")"
                + (vsAi ? " · AI: " + aiLevel.displayName() : "");
        Label modeLabel = new Label(modeText);
        modeLabel.setFont(Font.font("Malgun Gothic", FontWeight.BOLD, 16));
        modeLabel.setTextFill(Color.rgb(210, 215, 230));

        this.timerLabel = new Label(battle.getMode() == BattleMode.TIME_LIMIT
                ? formatRemainingTime(battle.getRemainingMillis())
                : "VS");
        timerLabel.setFont(Font.font("Monospaced", FontWeight.BOLD, 24));
        timerLabel.setTextFill(Color.WHITE);

        Label exitHint = new Label("ESC : 일시정지");
        exitHint.setFont(Font.font("Malgun Gothic", 13));
        exitHint.setTextFill(Color.rgb(150, 155, 175));

        BorderPane topBar = new BorderPane();
        topBar.setLeft(modeLabel);
        topBar.setCenter(timerLabel);
        topBar.setRight(exitHint);
        BorderPane.setAlignment(modeLabel, Pos.CENTER_LEFT);
        BorderPane.setAlignment(timerLabel, Pos.CENTER);
        BorderPane.setAlignment(exitHint, Pos.CENTER_RIGHT);
        topBar.setPadding(new Insets(0, 8, 8, 8));

        // ----- 중앙 2인 대칭 보드 -----
        Region divider = new Region();
        divider.setPrefWidth(2);
        divider.setMinWidth(2);
        divider.setMaxWidth(2);
        divider.setStyle("-fx-background-color: #2e3248;");

        HBox arenas = new HBox(16, p1View, divider, p2View);
        arenas.setAlignment(Pos.CENTER);

        BorderPane mainLayout = new BorderPane();
        mainLayout.setTop(topBar);
        mainLayout.setCenter(arenas);
        mainLayout.setPadding(new Insets(16, 20, 16, 20));
        mainLayout.setStyle("-fx-background-color: #161824;");

        // ----- 승패 결과 오버레이 -----
        this.winnerLabel = new Label("");
        winnerLabel.setFont(Font.font("Malgun Gothic", FontWeight.BOLD, 38));

        this.resultDetailLabel = new Label("");
        resultDetailLabel.setFont(Font.font("Malgun Gothic", FontWeight.BOLD, 18));
        resultDetailLabel.setTextFill(Color.rgb(220, 224, 240));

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

        this.actionHintLabel = new Label("↑↓ 선택     |     Enter 확인     |     Esc 시작 메뉴");
        actionHintLabel.setFont(Font.font("Malgun Gothic", 15));
        actionHintLabel.setTextFill(Color.rgb(175, 180, 200));

        VBox card = new VBox(14, winnerLabel, resultDetailLabel, resultMenuBox, actionHintLabel);
        card.setAlignment(Pos.CENTER);
        card.setPadding(new Insets(32, 48, 32, 48));
        card.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        card.setStyle("-fx-background-color: #1d2033; -fx-background-radius: 14; "
                + "-fx-border-color: #4a5178; -fx-border-width: 2; -fx-border-radius: 14;");

        this.resultOverlay = new VBox(card);
        resultOverlay.setAlignment(Pos.CENTER);
        resultOverlay.setStyle("-fx-background-color: rgba(9, 10, 22, 0.78);");
        resultOverlay.setVisible(false);
        resultOverlay.setMouseTransparent(true);

        getChildren().addAll(mainLayout, resultOverlay);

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
        resultDetailLabel.setText("대전이 일시정지되었습니다");
        resultMenuBox.setVisible(false);
        resultMenuBox.setManaged(false);
        actionHintLabel.setText("Enter / P : 계속하기     |     Esc : 시작 메뉴로 나가기");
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
        actionHintLabel.setText("↑↓ 선택     |     Enter 확인     |     Esc 시작 메뉴");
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
}
