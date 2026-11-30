package com.tetr11s.game.view;

import java.util.Objects;

import com.tetr11s.game.BoardSnapshot;
import com.tetr11s.game.battle.BattleMode;
import com.tetr11s.game.controller.GameAction;
import com.tetr11s.net.flow.P2PBattle;
import com.tetr11s.net.session.SessionListener;
import com.tetr11s.settings.DefaultPalette;
import com.tetr11s.settings.KeyBindings;
import com.tetr11s.ui.SpinningFurBoxView;
import com.tetr11s.ui.UiSkin;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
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
 * P2P 대전 화면 전체: 왼쪽은 내 게임, 오른쪽은 상대가 보낸 화면.
 *
 * 상단 바(모드·난이도 · 남은 시간 또는 VS · 연결 상태와 Esc 안내), 중앙 2보드(나 | 상대),
 * 내 게임이 끝나면 판정을 기다린다는 안내를, 결과가 나오면 로컬 대전과 같은 결과 카드를 덮어 보여 준다.
 * 그리기만 한다: 상태는 모두 P2PBattle에서 읽는다.
 */
public class P2PBattleView extends StackPane {

    // 내 쪽(홀드 142 + 보드 320 + 사이드바 158 + 간격 16 = 636) + 상대 쪽(사이드바 158 + 보드 320 + 간격 8 = 486) + 중앙 3D 박스(62) + 여백
    public static final double BASE_WIDTH = 1220;
    public static final double BASE_HEIGHT = BattleView.BASE_HEIGHT;

    private static final long TIMER_URGENT_MS = 10_000L;

    private static final Color MY_ACCENT = Color.rgb(90, 210, 255);
    private static final Color PEER_ACCENT = Color.rgb(255, 145, 95);
    private static final Color DRAW_COLOR = Color.rgb(245, 220, 90);
    private static final Color URGENT_COLOR = Color.rgb(255, 90, 90);
    private static final Color HINT_COLOR = Color.rgb(150, 155, 175);

    private final P2PBattle battle;
    private final BattlePlayerView myView;
    private final BattlePlayerView peerView;
    private final SpinningFurBoxView centerBox;
    private final Label timerLabel;
    private final Label networkLabel;
    private final Label escHintLabel;
    private final VBox overlay;
    private final Label titleLabel;
    private final Label detailLabel;
    private final Label actionHintLabel;

    public P2PBattleView(P2PBattle battle, DefaultPalette palette, KeyBindings bindings) {
        this.battle = Objects.requireNonNull(battle, "battle");
        Objects.requireNonNull(palette, "palette");
        Objects.requireNonNull(bindings, "bindings");

        this.myView = new BattlePlayerView("나", MY_ACCENT, battle.game(), palette, helpText(bindings), true);
        this.peerView = new BattlePlayerView("상대", PEER_ACCENT, palette);

        // ----- 상단 터미널 바 -----
        Label modeLabel = new Label("P2P 대전 · " + battle.mode().displayName()
                + " (" + battle.difficulty().displayName() + ")");
        modeLabel.setFont(UiSkin.terminalFont(15, true));
        modeLabel.setTextFill(UiSkin.PHOSPHOR_GREEN);

        this.timerLabel = new Label("VS");
        timerLabel.setFont(Font.font("Monospaced", FontWeight.BOLD, 24));
        timerLabel.setTextFill(Color.WHITE);

        this.networkLabel = new Label("");
        networkLabel.setFont(UiSkin.terminalFont(13, true));
        this.escHintLabel = new Label("");
        escHintLabel.setFont(UiSkin.terminalFont(13, false));
        escHintLabel.setTextFill(UiSkin.PHOSPHOR_GREEN_DIM);
        HBox rightBox = new HBox(16, networkLabel, escHintLabel);
        rightBox.setAlignment(Pos.CENTER_RIGHT);

        BorderPane topBar = new BorderPane();
        topBar.setLeft(modeLabel);
        topBar.setCenter(timerLabel);
        topBar.setRight(rightBox);
        BorderPane.setAlignment(modeLabel, Pos.CENTER_LEFT);
        BorderPane.setAlignment(timerLabel, Pos.CENTER);
        BorderPane.setAlignment(rightBox, Pos.CENTER_RIGHT);
        topBar.setPadding(new Insets(6, 14, 6, 14));
        topBar.setStyle("-fx-background-color: rgba(14, 20, 15, 0.92); "
                + "-fx-border-color: #03fa05; -fx-border-width: 1.5;");

        // ----- 중앙 2보드 + 가운데 3D 회전 박스 -----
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

        HBox arenas = new HBox(4, myView, centerColumn, peerView);
        arenas.setAlignment(Pos.CENTER);

        BorderPane mainLayout = new BorderPane();
        mainLayout.setTop(topBar);
        mainLayout.setCenter(arenas);
        BorderPane.setMargin(topBar, new Insets(0, 0, 6, 0));
        mainLayout.setPadding(new Insets(10, 10, 10, 10));

        // ----- 초록 터미널 판정 대기 / 결과 팝업 -----
        this.titleLabel = new Label("");
        titleLabel.setFont(UiSkin.terminalFont(34, true));

        this.detailLabel = new Label("");
        detailLabel.setFont(UiSkin.terminalFont(17, true));
        detailLabel.setTextFill(UiSkin.PHOSPHOR_GREEN);

        this.actionHintLabel = new Label("");
        actionHintLabel.setFont(UiSkin.terminalFont(14, false));
        actionHintLabel.setTextFill(UiSkin.PHOSPHOR_GREEN_DIM);

        StackPane card = UiSkin.createTerminalPopupCard(
                "SYSTEM // P2P TERMINAL",
                titleLabel,
                UiSkin.terminalDivider(),
                detailLabel,
                UiSkin.terminalDivider(),
                actionHintLabel);

        this.overlay = UiSkin.createTerminalOverlay(card);

        UiSkin.applyMetalBackground(this);
        Region scrim = UiSkin.createMetalScrim(0.46);
        getChildren().addAll(scrim, mainLayout, overlay);

        setPrefSize(BASE_WIDTH, BASE_HEIGHT);
        setMinSize(BASE_WIDTH, BASE_HEIGHT);
        setMaxSize(BASE_WIDTH, BASE_HEIGHT);
    }

    /** 회전 박스 및 양쪽 PC/원숭이 장식 애니메이션 타이머를 정지한다. */
    public void stopAnimations() {
        myView.stopAnimations();
        peerView.stopAnimations();
        centerBox.stop();
    }

    /** 내 게임, 상대 화면, 남은 시간, 연결 상태, 오버레이를 지금 상태로 다시 그린다 (매 프레임) */
    public void refresh() {
        myView.setLineClearFlash(battle.isFlashOn());
        myView.refresh();
        BoardSnapshot peer = battle.peer();
        peerView.refresh(peer);

        if (battle.mode() == BattleMode.TIME_LIMIT) {
            long left = battle.remainingMillis();
            timerLabel.setText(BattleView.formatRemainingTime(left));
            timerLabel.setTextFill(left <= TIMER_URGENT_MS ? URGENT_COLOR : Color.WHITE);
        }

        long rtt = battle.rttMillis();
        String rttText = rtt < 0 ? "측정 중" : rtt + "ms";
        networkLabel.setText((battle.isLagging() ? "랙 발생" : "연결 좋음") + " (" + rttText + ")");
        networkLabel.setTextFill(battle.isLagging() ? URGENT_COLOR : HINT_COLOR);
        escHintLabel.setText(battle.phase() == P2PBattle.Phase.PLAYING ? "Esc : 기권" : "");

        switch (battle.phase()) {
            case PLAYING -> overlay.setVisible(false);
            case WAITING -> showWaiting();
            case RESULT -> showResult(battle.outcome(), peer);
        }
    }

    private void showWaiting() {
        String title;
        if (battle.isForfeited()) {
            title = "기권";
        } else if (battle.game().isGameOver()) {
            title = "GAME OVER";
        } else {
            title = "TIME UP";
        }
        titleLabel.setText(title);
        titleLabel.setTextFill(DRAW_COLOR);
        detailLabel.setText("결과를 기다리는 중...");
        actionHintLabel.setText("");
        overlay.setVisible(true);
    }

    private void showResult(SessionListener.Outcome outcome, BoardSnapshot peer) {
        titleLabel.setText(outcome.message() + (battle.isForfeited() ? " (기권)" : ""));
        titleLabel.setTextFill(switch (outcome) {
            case WIN -> MY_ACCENT;      // 이긴 쪽의 색 (로컬 대전과 같은 방식)
            case LOSE -> PEER_ACCENT;
            case DRAW -> DRAW_COLOR;
        });
        String peerScore = peer == null ? "-" : String.format("%,d", peer.score());
        detailLabel.setText(String.format("나 %,d점   vs   상대 %s점", battle.game().getScore(), peerScore));
        actionHintLabel.setText("Enter : 로비로     |     Esc : 나가기");
        overlay.setVisible(true);
    }

    // 사이드바에 보여 줄 조작 안내 (설정의 1인용 키). 일시정지 키는 P2P 대전에서 쓰지 않는다
    private static String helpText(KeyBindings bindings) {
        return String.join("\n",
                key(bindings, GameAction.MOVE_LEFT) + " / " + key(bindings, GameAction.MOVE_RIGHT) + " : 이동",
                key(bindings, GameAction.SOFT_DROP) + " : 아래로",
                key(bindings, GameAction.ROTATE_CW) + " : 회전",
                key(bindings, GameAction.HARD_DROP) + " : 하드드롭",
                key(bindings, GameAction.HOLD) + " : 홀드");
    }

    private static String key(KeyBindings bindings, GameAction action) {
        return bindings.keyFor(action).getName();
    }
}