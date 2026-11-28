package com.tetr11s.game.view;

import java.util.Objects;

import com.tetr11s.game.BoardSnapshot;
import com.tetr11s.game.battle.BattleMode;
import com.tetr11s.game.controller.GameAction;
import com.tetr11s.net.flow.P2PBattle;
import com.tetr11s.net.session.SessionListener;
import com.tetr11s.settings.DefaultPalette;
import com.tetr11s.settings.KeyBindings;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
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
 * P2P 대전 화면 전체: 왼쪽은 내 게임, 오른쪽은 상대가 보낸 화면.
 *
 * 상단 바(모드·난이도 · 남은 시간 또는 VS · 연결 상태와 Esc 안내), 중앙 2보드(나 | 상대),
 * 내 게임이 끝나면 판정을 기다린다는 안내를, 결과가 나오면 로컬 대전과 같은 결과 카드를 덮어 보여 준다.
 * 그리기만 한다: 상태는 모두 P2PBattle에서 읽는다.
 */
public class P2PBattleView extends StackPane {

    // 내 쪽(홀드 126 + 보드 304 + 사이드바 152 + 간격 28) + 상대 쪽(사이드바 152 + 보드 304 + 간격 14) + 구분선과 여백
    public static final double BASE_WIDTH = 1180;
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

        // ----- 상단 바 -----
        Label modeLabel = new Label("P2P 대전 · " + battle.mode().displayName()
                + " (" + battle.difficulty().displayName() + ")");
        modeLabel.setFont(Font.font("Malgun Gothic", FontWeight.BOLD, 16));
        modeLabel.setTextFill(Color.rgb(210, 215, 230));

        this.timerLabel = new Label("VS");
        timerLabel.setFont(Font.font("Monospaced", FontWeight.BOLD, 24));
        timerLabel.setTextFill(Color.WHITE);

        this.networkLabel = new Label("");
        networkLabel.setFont(Font.font("Malgun Gothic", FontWeight.BOLD, 13));
        this.escHintLabel = new Label("");
        escHintLabel.setFont(Font.font("Malgun Gothic", 13));
        escHintLabel.setTextFill(HINT_COLOR);
        HBox rightBox = new HBox(16, networkLabel, escHintLabel);
        rightBox.setAlignment(Pos.CENTER_RIGHT);

        BorderPane topBar = new BorderPane();
        topBar.setLeft(modeLabel);
        topBar.setCenter(timerLabel);
        topBar.setRight(rightBox);
        BorderPane.setAlignment(modeLabel, Pos.CENTER_LEFT);
        BorderPane.setAlignment(timerLabel, Pos.CENTER);
        BorderPane.setAlignment(rightBox, Pos.CENTER_RIGHT);
        topBar.setPadding(new Insets(0, 8, 8, 8));

        // ----- 중앙 2보드 -----
        Region divider = new Region();
        divider.setPrefWidth(2);
        divider.setMinWidth(2);
        divider.setMaxWidth(2);
        divider.setStyle("-fx-background-color: #2e3248;");

        HBox arenas = new HBox(16, myView, divider, peerView);
        arenas.setAlignment(Pos.CENTER);

        BorderPane mainLayout = new BorderPane();
        mainLayout.setTop(topBar);
        mainLayout.setCenter(arenas);
        mainLayout.setPadding(new Insets(16, 20, 16, 20));
        mainLayout.setStyle("-fx-background-color: #161824;");

        // ----- 판정 대기 / 결과 오버레이 (로컬 대전의 결과 카드와 같은 모양) -----
        this.titleLabel = new Label("");
        titleLabel.setFont(Font.font("Malgun Gothic", FontWeight.BOLD, 38));

        this.detailLabel = new Label("");
        detailLabel.setFont(Font.font("Malgun Gothic", FontWeight.BOLD, 18));
        detailLabel.setTextFill(Color.rgb(220, 224, 240));

        this.actionHintLabel = new Label("");
        actionHintLabel.setFont(Font.font("Malgun Gothic", 15));
        actionHintLabel.setTextFill(Color.rgb(175, 180, 200));

        VBox card = new VBox(14, titleLabel, detailLabel, actionHintLabel);
        card.setAlignment(Pos.CENTER);
        card.setPadding(new Insets(32, 48, 32, 48));
        card.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        card.setStyle("-fx-background-color: #1d2033; -fx-background-radius: 14; "
                + "-fx-border-color: #4a5178; -fx-border-width: 2; -fx-border-radius: 14;");

        this.overlay = new VBox(card);
        overlay.setAlignment(Pos.CENTER);
        overlay.setStyle("-fx-background-color: rgba(9, 10, 22, 0.78);");
        overlay.setVisible(false);
        overlay.setMouseTransparent(true);

        getChildren().addAll(mainLayout, overlay);

        setPrefSize(BASE_WIDTH, BASE_HEIGHT);
        setMinSize(BASE_WIDTH, BASE_HEIGHT);
        setMaxSize(BASE_WIDTH, BASE_HEIGHT);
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