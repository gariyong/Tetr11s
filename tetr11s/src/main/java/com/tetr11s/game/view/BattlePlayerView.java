package com.tetr11s.game.view;

import java.util.List;
import java.util.Objects;

import com.tetr11s.game.Board;
import com.tetr11s.game.BoardSnapshot;
import com.tetr11s.game.GameManager;
import com.tetr11s.game.ItemGameManager;
import com.tetr11s.game.battle.GarbageLine;
import com.tetr11s.settings.DefaultPalette;
import com.tetr11s.ui.PcMonkeyProp;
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
 * 로컬/AI/P2P 대전 화면에서 플레이어 1명분의 UI(홀드 + 보드 + 사이드바 + 코너 PC/원숭이)를 담당하는 재사용 컴포넌트.
 *
 * boardOnLeft 값에 따라 P1은 [홀드·PC/원숭이 | 보드 | 사이드바], P2는 [사이드바 | 보드 | 홀드·PC/원숭이]로 좌우 대칭 배치된다.
 * AI가 보드를 잡는 경우 원숭이(monkey)는 자동으로 제외된다.
 */
public class BattlePlayerView extends HBox {

    private static final double SIDE_WIDTH = 158;
    private static final double HOLD_COLUMN_WIDTH = 142;
    private static final Font HEADER_FONT = UiSkin.terminalFont(17, true);
    private static final Font SECTION_FONT = UiSkin.terminalFont(12, true);
    private static final Font VALUE_FONT = Font.font("Monospaced", FontWeight.BOLD, 15);
    private static final Font HELP_FONT = UiSkin.terminalFont(11, false);
    private static final Color GAME_OVER_COLOR = Color.rgb(255, 95, 95);
    private static final Color WAITING_COLOR = Color.rgb(165, 200, 170);
    private static final long FLASH_INTERVAL_MS = 80; //상대 화면 반짝임 간격

    private final GameManager game; //P2P 상대화면이면 null
    private final BoardView boardView;
    private final StackPane boardFrame;
    private final NextBlockView nextView;
    private final HoldView holdView;
    private final VBox holdColumn;
    private final PcMonkeyProp pcMonkeyProp;
    private final GarbagePreviewView garbageView;
    private final Label scoreValue = valueLabel("0");
    private final Label levelValue = valueLabel("1");
    private final Label linesValue = valueLabel("0");
    private final Label statusLabel = valueLabel("");
    private final VBox side;

    private boolean lineClearFlash;
    private final ClearNotificationView clearNotification;   // P2P 상대 화면이면 null

    public BattlePlayerView(String title, Color accentColor, GameManager game,
                            DefaultPalette palette, String helpText, boolean boardOnLeft) {
        this(title, accentColor, game, palette, helpText, boardOnLeft, !PcMonkeyProp.isAiTitle(title));
    }

    public BattlePlayerView(String title, Color accentColor, GameManager game,
                            DefaultPalette palette, String helpText, boolean boardOnLeft, boolean showMonkey) {
        this.game = game; //상대 화면이면 null
        Objects.requireNonNull(palette, "palette");

        int cols = game == null ? Board.WIDTH : game.getBoard().width();
        int rows = game == null ? Board.VISIBLE_HEIGHT : game.getBoard().height() - Board.BUFFER_ROWS;
        this.boardView = new BoardView(palette, cols, rows);
        this.boardFrame = UiSkin.wrapBoardWithCrtFrame(boardView, 8.0);
        // 내 게임이 있는 보드에만 줄 삭제 알림을 얹는다 (P2P 상대 화면은 스냅샷에 결과가 없어서 제외)
        if (game != null) {
            this.clearNotification = new ClearNotificationView(18);
            clearNotification.markSeen(game.getLastClear());
            clearNotification.attachTo(boardFrame, boardView);
        } else {
            this.clearNotification = null;
        }
        this.nextView = new NextBlockView(palette);
        this.garbageView = new GarbagePreviewView();
        this.holdView = new HoldView(palette, SECTION_FONT, UiSkin.PHOSPHOR_GREEN);
        double propSize = game == null ? 90.0 : 104.0;
        this.pcMonkeyProp = new PcMonkeyProp(propSize, showMonkey, !boardOnLeft);

        Region holdSpacer = new Region();
        VBox.setVgrow(holdSpacer, Priority.ALWAYS);
        this.holdColumn = new VBox(8, holdView, holdSpacer);
        if (game != null) {
            holdColumn.getChildren().add(pcMonkeyProp);
            if (!showMonkey) {
                Label cpuBadge = new Label("AUTO // CPU");
                cpuBadge.setFont(UiSkin.terminalFont(11, true));
                cpuBadge.setTextFill(UiSkin.TERMINAL_ORANGE);
                cpuBadge.setAlignment(Pos.CENTER);
                cpuBadge.setMaxWidth(Double.MAX_VALUE);
                cpuBadge.setPadding(new Insets(3, 6, 3, 6));
                cpuBadge.setStyle(
                        "-fx-background-color: rgba(14, 20, 15, 0.92);"
                        + "-fx-border-color: rgba(255, 105, 15, 0.85);"
                        + "-fx-border-width: 1;");
                holdColumn.getChildren().add(cpuBadge);
            }
        }
        holdColumn.setAlignment(Pos.TOP_CENTER);
        holdColumn.setPrefWidth(HOLD_COLUMN_WIDTH);
        holdColumn.setMinWidth(HOLD_COLUMN_WIDTH);
        holdColumn.setMaxWidth(HOLD_COLUMN_WIDTH);

        Label header = new Label(title);
        header.setFont(HEADER_FONT);
        header.setTextFill(accentColor);

        HBox levelLinesRow = new HBox(14,
                new VBox(1, sectionLabel("LEVEL"), levelValue),
                new VBox(1, sectionLabel("LINES"), linesValue));

        statusLabel.setTextFill(GAME_OVER_COLOR);

        StackPane nextFrame = UiSkin.wrapCrtPanel(nextView, 5, new Insets(2), false);
        StackPane garbageFrame = UiSkin.wrapCrtPanel(garbageView, 5, new Insets(2), false);

        VBox statsInner = new VBox(3,
                sectionLabel("SCORE"), scoreValue,
                levelLinesRow,
                statusLabel);
        statsInner.setAlignment(Pos.TOP_LEFT);
        StackPane statsBox = UiSkin.wrapCrtPanel(statsInner, 5, new Insets(5, 8, 5, 8), true);
        statsBox.setPrefWidth(SIDE_WIDTH);

        this.side = new VBox(5,
                header,
                sectionLabel("NEXT"), nextFrame,
                sectionLabel("INCOMING"), garbageFrame,
                statsBox);
        if (helpText != null && !helpText.isBlank()) {
            Label helpLabel = new Label(helpText);
            helpLabel.setFont(HELP_FONT);
            helpLabel.setTextFill(UiSkin.PHOSPHOR_GREEN_DIM);
            helpLabel.setWrapText(true);
            helpLabel.setMaxWidth(SIDE_WIDTH - 22);
            StackPane helpBox = UiSkin.wrapCrtPanel(helpLabel, 4, new Insets(5, 7, 5, 7), false);
            helpBox.setPrefWidth(SIDE_WIDTH);
            helpBox.setMaxWidth(SIDE_WIDTH);
            side.getChildren().add(helpBox);
        }
        side.setAlignment(Pos.TOP_LEFT);
        side.setPrefWidth(SIDE_WIDTH);
        side.setMinWidth(SIDE_WIDTH);
        side.setMaxWidth(SIDE_WIDTH);

        setSpacing(8);
        setAlignment(Pos.TOP_CENTER);
        // 보드 캔버스 위쪽은 버퍼 줄 자리라서, 홀드·옆 정보는 그만큼 내려 보드 테두리와 맞춘다
        HBox.setMargin(holdColumn, new Insets(BoardView.BUFFER_HEIGHT - 8, 0, 0, 0));
        HBox.setMargin(side, new Insets(BoardView.BUFFER_HEIGHT - 8, 0, 0, 0));
        // P1은 [홀드·PC/원숭이 | 보드 | 사이드바], P2는 [사이드바 | 보드 | 홀드·PC/원숭이]로 좌우 대칭 배치한다
        if (boardOnLeft) {
            getChildren().addAll(holdColumn, boardFrame, side);
        } else {
            getChildren().addAll(side, boardFrame, holdColumn);
        }
    }

    /** P2P 상대 화면: 받은 스냅샷만 그린다. 스냅샷에 홀드가 없어서 [사이드바(하단 PC/원숭이) | 보드] */
    public BattlePlayerView(String title, Color accentColor, DefaultPalette palette) {
        this(title, accentColor, null, palette, "", false, !PcMonkeyProp.isAiTitle(title));
        getChildren().remove(holdColumn);
        side.getChildren().add(pcMonkeyProp);
        refresh(null);
    }

    public PcMonkeyProp pcMonkeyProp() {
        return pcMonkeyProp;
    }

    public void setMonkeyVisible(boolean visible) {
        pcMonkeyProp.setMonkeyVisible(visible);
    }

    /** 코너 회전 PC/원숭이 장식 애니메이션 타이머를 정지한다. */
    public void stopAnimations() {
        pcMonkeyProp.stop();
    }

    /** 줄 삭제 연출에서 흰색 반짝임 차례인지 설정한다. 다음 refresh()부터 반영된다. */
    public void setLineClearFlash(boolean on) {
        this.lineClearFlash = on;
    }

    /** GameManager 상태를 읽어 보드·미리보기·공격 대기열·점수를 다시 그린다. */
    public void refresh() {
        boardView.render(game, lineClearFlash);
        holdView.render(game);
        if (game instanceof ItemGameManager itemGame) {
            nextView.render(game.getNext(), game.getNextItemType(), itemGame.getNextItemIndices());
            double[] shake = itemGame.getShakeOffset(System.currentTimeMillis());
            // 해당 플레이어의 보드만 흔들리게 하여 상대 보드에 영향을 주지 않는다
            boardFrame.setTranslateX(shake[0]);
            boardFrame.setTranslateY(shake[1]);
        } else {
            nextView.render(game.getNext(), game.getNextItemType());
            boardFrame.setTranslateX(0);
            boardFrame.setTranslateY(0);
        }

        garbageView.render(game.getIncomingGarbage());
        scoreValue.setText(String.format("%,d", game.getScore()));
        levelValue.setText(String.valueOf(game.getLevel()));
        linesValue.setText(String.valueOf(game.getLines()));
        statusLabel.setText(game.isGameOver() ? "GAME OVER" : "");
        clearNotification.update(game.getLastClear());
    }

    /** 보드 위 줄 삭제 알림 (P2P 상대 화면이면 null, 테스트용) */
    public ClearNotificationView clearNotification() {
        return clearNotification;
    }

    /** 받은 스냅샷으로 다시 그린다 (null: 이번 판 화면을 아직 못 받음) */
    public void refresh(BoardSnapshot snapshot) {
        List<GarbageLine> incoming = snapshot == null ? List.of() : snapshot.incomingGarbage();
        BoardSnapshot shown = snapshot != null && fits(snapshot, incoming) ? snapshot : null;
        boolean flashOn = (System.currentTimeMillis() / FLASH_INTERVAL_MS) % 2 == 0;
        boardView.render(shown, flashOn);
        if (shown == null) {
            nextView.render(null);
            garbageView.render(List.of());
            scoreValue.setText("-");
            levelValue.setText("-");
            linesValue.setText("-");
            statusLabel.setText("기다리는 중");
            statusLabel.setTextFill(WAITING_COLOR);
            return;
        }

        nextView.render(snapshot.next(), snapshot.nextItem());
        garbageView.render(incoming);
        scoreValue.setText(String.format("%,d", snapshot.score()));
        levelValue.setText(String.valueOf(snapshot.level()));
        linesValue.setText(String.valueOf(snapshot.lines()));
        statusLabel.setText(snapshot.gameOver() ? "GAME OVER" : "");
        statusLabel.setTextFill(GAME_OVER_COLOR);
    }

    // 내 보드와 크기가 같은 스냅샷만 그린다 (잘못된 값을 받아도 화면이 깨지지 않게)
    private static boolean fits(BoardSnapshot snapshot, List<GarbageLine> incoming) {
        return snapshot.rows() == Board.VISIBLE_HEIGHT && snapshot.cols() == Board.WIDTH
                && incoming.stream().allMatch(line -> line.width() == Board.WIDTH);
    }

    private static Label sectionLabel(String text) {
        Label label = new Label(text);
        label.setFont(SECTION_FONT);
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
