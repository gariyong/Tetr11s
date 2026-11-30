package com.tetr11s.game.view;

import com.tetr11s.game.Board;
import com.tetr11s.game.GameManager;
import com.tetr11s.game.controller.GameAction;
import com.tetr11s.settings.DefaultPalette;
import com.tetr11s.settings.KeyBindings;
import com.tetr11s.ui.PcMonkeyProp;
import com.tetr11s.ui.SpinningFurBoxView;
import com.tetr11s.ui.UiSkin;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

/**
 * 게임 화면 전체: 왼쪽 위에 홀드(+회전 박스·PC/원숭이), 가운데 보드(9-slice CRT 베젤),
 * 오른쪽에 다음 블럭, 터미널 점수판, 조작 안내.
 * 일시정지하거나 게임오버가 되면 초록 글씨 터미널 팝업이 화면 전체를 덮는다.
 * 상태를 바꾸지 않고, refresh()가 호출되면 GameManager를 읽어서 다시 그리기만 한다.
 */
public class GameView extends StackPane {

    // 게임 화면의 고정 기준 해상도
    // 홀드 칸(126) + 간격(24)이 들어가서 540에서 150 늘었다
    public static final double BASE_WIDTH = 690;
    public static final double BASE_HEIGHT = 644 + BoardView.BUFFER_HEIGHT;

    private static final Font INFO_FONT = UiSkin.terminalFont(16, true);
    private static final Font VALUE_FONT = Font.font("Monospaced", FontWeight.BOLD, 17);
    private static final Font HELP_FONT = UiSkin.terminalFont(12, false);
    // 일시정지·게임오버 터미널 팝업 포인트 색
    private static final Color PAUSED_COLOR = Color.rgb(245, 220, 90);
    private static final Color GAME_OVER_COLOR = Color.rgb(255, 95, 95);

    private final GameManager game;
    private final KeyBindings bindings;
    private final BoardView boardView;
    private final NextBlockView nextView;
    private final HoldView holdView;
    private final PcMonkeyProp pcMonkeyProp;
    private final SpinningFurBoxView furBoxView;
    private final Label scoreValue = valueLabel("0");
    private final Label levelValue = valueLabel("1");
    private final Label linesValue = valueLabel("0");
    private final Label overlayTitle = new Label();
    private final Label overlayDetail = new Label();
    private final Label overlayHint = new Label();
    private final VBox overlay;

    private boolean restartAvailable;   // 게임오버 팝업에 Enter 다시 하기를 보여 줄지 (GameController가 정해 줌)
    private boolean lineClearFlash;   // 지울 줄을 흰색으로 그릴 차례인가 (GameController가 정해 줌)
    private final ClearNotificationView clearNotification;

    public GameView(GameManager game, DefaultPalette palette, KeyBindings bindings) {
        this.game = game;
        this.bindings = bindings;

        Board board = game.getBoard();
        this.boardView = new BoardView(palette, board.width(), board.height() - Board.BUFFER_ROWS);
        this.nextView = new NextBlockView(palette);
        this.holdView = new HoldView(palette, INFO_FONT, UiSkin.PHOSPHOR_GREEN);
        this.furBoxView = new SpinningFurBoxView(96);
        this.pcMonkeyProp = new PcMonkeyProp(112, true, false);

        // 왼쪽 열: HOLD + 3D 회전 박스 + 코너 회전 PC & 2프레임 원숭이
        Region leftSpacer = new Region();
        VBox.setVgrow(leftSpacer, Priority.ALWAYS);
        VBox leftColumn = new VBox(14, holdView, furBoxView, leftSpacer, pcMonkeyProp);
        leftColumn.setAlignment(Pos.TOP_CENTER);
        leftColumn.setPrefWidth(140);
        leftColumn.setMinWidth(140);

        StackPane framedBoard = UiSkin.wrapBoardWithCrtFrame(boardView, 9.0);
        // 보드 위에 T스핀·콤보 등 줄 삭제 알림을 얹는다
        this.clearNotification = new ClearNotificationView(22);
        clearNotification.markSeen(game.getLastClear());
        clearNotification.attachTo(framedBoard, boardView);
        StackPane framedNext = UiSkin.wrapCrtPanel(nextView, 6, new Insets(2), false);

        VBox statsContent = new VBox(4,
                infoLabel("SCORE"), scoreValue,
                infoLabel("LEVEL"), levelValue,
                infoLabel("LINES"), linesValue,
                infoLabel("MODE"), valueLabel(game.getDifficulty().displayName()));
        statsContent.setAlignment(Pos.TOP_LEFT);
        StackPane statsBox = UiSkin.wrapCrtPanel(statsContent, 6, new Insets(8, 10, 8, 10), true);
        statsBox.setPrefWidth(164);

        StackPane helpBox = UiSkin.wrapCrtPanel(helpLabel(), 5, new Insets(7, 9, 7, 9), false);
        helpBox.setPrefWidth(164);

        VBox side = new VBox(8,
                infoLabel("NEXT"), framedNext,
                statsBox,
                helpBox);
        side.setAlignment(Pos.TOP_LEFT);
        side.setPrefWidth(168);

        HBox content = new HBox(14, leftColumn, framedBoard, side);
        content.setAlignment(Pos.TOP_CENTER);
        // 보드 캔버스 위쪽은 버퍼 줄 자리라서, 홀드·옆 정보는 그만큼 내려 보드 테두리와 맞춘다
        HBox.setMargin(leftColumn, new Insets(BoardView.BUFFER_HEIGHT - 8, 0, 0, 0));
        HBox.setMargin(side, new Insets(BoardView.BUFFER_HEIGHT - 8, 0, 0, 0));
        content.setPadding(new Insets(12, 12, 12, 12));

        UiSkin.applyMetalBackground(this);
        Region scrim = UiSkin.createMetalScrim(0.45);
        this.overlay = overlay();
        getChildren().addAll(scrim, content, overlay);

        // 내부 레이아웃 고정
        setPrefSize(BASE_WIDTH, BASE_HEIGHT);
        setMinSize(BASE_WIDTH, BASE_HEIGHT);
        setMaxSize(BASE_WIDTH, BASE_HEIGHT);
    }

    public PcMonkeyProp pcMonkeyProp() {
        return pcMonkeyProp;
    }

    public SpinningFurBoxView furBoxView() {
        return furBoxView;
    }

    /** 보드 위 줄 삭제 알림 (테스트용) */
    public ClearNotificationView clearNotification() {
        return clearNotification;
    }

    /** 장식 애니메이션(회전 PC/원숭이, 3D 회전 박스) 타이머를 정지한다. */
    public void stopAnimations() {
        pcMonkeyProp.stop();
        furBoxView.stop();
    }

    /** 게임오버 뒤 Enter로 다시 시작할 수 있는지 알려 준다. 게임오버 팝업 안내 문구에 쓰인다. */
    public void setRestartAvailable(boolean available) {
        this.restartAvailable = available;
    }

    /** 줄 삭제 연출에서 지금 흰색으로 그릴 차례인지 알려 준다. 다음 refresh()부터 반영된다. */
    public void setLineClearFlash(boolean on) {
        this.lineClearFlash = on;
    }

    /** 게임 상태를 읽어서 화면 전체를 다시 그린다. */
    public void refresh() {
        boardView.render(game, lineClearFlash);
        holdView.render(game);
        javafx.scene.Node shakeTarget = getParent() != null ? getParent() : this;
        if (game instanceof com.tetr11s.game.ItemGameManager itemGame) {
            nextView.render(game.getNext(), game.getNextItemType(), itemGame.getNextItemIndices());
            double[] shake = itemGame.getShakeOffset(System.currentTimeMillis());
            shakeTarget.setTranslateX(shake[0]);
            shakeTarget.setTranslateY(shake[1]);
        } else {
            nextView.render(game.getNext(), game.getNextItemType());
            shakeTarget.setTranslateX(0);
            shakeTarget.setTranslateY(0);
        }

        scoreValue.setText(String.valueOf(game.getScore()));
        levelValue.setText(String.valueOf(game.getLevel()));
        linesValue.setText(String.valueOf(game.getLines()));
        clearNotification.update(game.getLastClear());

        // 게임오버 중에는 일시정지가 안 되므로 게임오버 카드가 우선이다
        if (game.isGameOver()) {
            showGameOver();
        } else if (game.isPaused()) {
            showPaused();
        } else {
            overlay.setVisible(false);
        }
    }

    private void showPaused() {
        overlayTitle.setText("PAUSED");
        overlayTitle.setTextFill(PAUSED_COLOR);
        overlayDetail.setText("게임이 일시정지되었습니다");
        // 일시정지 중에 종료 키를 누르면 게임을 끝내고 점수 화면으로 간다
        overlayHint.setText(key(GameAction.PAUSE) + " : 계속하기     |     "
                + key(GameAction.QUIT) + " : 게임 종료");
        overlay.setVisible(true);
    }

    private void showGameOver() {
        overlayTitle.setText("GAME OVER");
        overlayTitle.setTextFill(GAME_OVER_COLOR);
        overlayDetail.setText(String.format("점수 %,d점   |   레벨 %d   |   %d줄",
                game.getScore(), game.getLevel(), game.getLines()));
        // Enter: 같은 모드로 다시 시작 (기록은 남지 않음) / 종료 키: 이름 입력(순위권) 또는 스코어보드
        String record = key(GameAction.QUIT) + " : 점수 기록으로";
        overlayHint.setText(restartAvailable ? "Enter : 다시 하기     |     " + record : record);
        overlay.setVisible(true);
    }

    /** 초록 글씨 터미널 팝업 카드: 어둡게 덮은 바탕 위 직각 녹색 외곽선 터미널 창. */
    private VBox overlay() {
        overlayTitle.setFont(UiSkin.terminalFont(34, true));

        overlayDetail.setFont(UiSkin.terminalFont(17, true));
        overlayDetail.setTextFill(UiSkin.PHOSPHOR_GREEN);

        overlayHint.setFont(UiSkin.terminalFont(14, false));
        overlayHint.setTextFill(UiSkin.PHOSPHOR_GREEN_DIM);

        StackPane card = UiSkin.createTerminalPopupCard(
                "SYSTEM // 1P TERMINAL",
                overlayTitle,
                UiSkin.terminalDivider(),
                overlayDetail,
                UiSkin.terminalDivider(),
                overlayHint);
        return UiSkin.createTerminalOverlay(card);
    }

    /** 현재 키 설정으로 조작 안내를 만든다. */
    private Label helpLabel() {
        String text = String.join("\n",
                key(GameAction.MOVE_LEFT) + " / " + key(GameAction.MOVE_RIGHT) + " : 이동",
                key(GameAction.SOFT_DROP) + " : 아래로",
                key(GameAction.ROTATE_CW) + " : 회전",
                key(GameAction.HARD_DROP) + " : 바로 떨어뜨리기",
                key(GameAction.HOLD) + " : 홀드",
                key(GameAction.PAUSE) + " : 일시정지",
                key(GameAction.QUIT) + " : 종료");
        Label help = new Label(text);
        help.setFont(HELP_FONT);
        help.setTextFill(UiSkin.PHOSPHOR_GREEN_DIM);
        return help;
    }

    private String key(GameAction action) {
        return bindings.keyFor(action).getName();
    }

    private static Label infoLabel(String text) {
        Label label = new Label(text);
        label.setFont(INFO_FONT);
        label.setTextFill(UiSkin.PHOSPHOR_GREEN);
        return label;
    }

    private static Label valueLabel(String text) {
        Label label = new Label(text);
        label.setFont(VALUE_FONT);
        label.setTextFill(Color.WHITE);
        return label;
    }
}