package com.tetr11s.game.view;

import static com.tetr11s.fx.FxTestSupport.callFx;
import static com.tetr11s.fx.FxTestSupport.runFx;
import static com.tetr11s.fx.FxTestSupport.waitUntil;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.tetr11s.fx.FxTestBase;
import com.tetr11s.game.Board;
import com.tetr11s.game.ClearResult;
import com.tetr11s.game.Difficulty;
import com.tetr11s.game.GameManager;
import com.tetr11s.game.TSpin;
import com.tetr11s.game.tetromino.Tetromino;
import com.tetr11s.settings.DefaultPalette;
import com.tetr11s.settings.KeyBindings;
import com.tetr11s.ui.UiSkin;

import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;

/** 보드 위 줄 삭제 알림: 새 결과일 때만 뜨고, 색과 문구가 결과대로 나오는지 확인한다 */
class ClearNotificationViewTest extends FxTestBase {

    private static final int BOTTOM = Board.HEIGHT - 1;

    private Stage stage;

    @AfterEach
    void closeWindow() {
        if (stage != null) {
            runFx(stage::close);
        }
    }

    @Test
    void 알릴_만한_새_결과면_문구와_점수를_띄운다() {
        ClearResult tsd = new ClearResult(2, TSpin.FULL, true, 3, false, 1800);
        ClearNotificationView view = callFx(() -> new ClearNotificationView(22));

        assertTrue(callFx(() -> view.update(tsd)));

        assertEquals(List.of("B2B", "T-SPIN DOUBLE", "3 COMBO", "+1,800"), callFx(view::shownLines));
        assertTrue(callFx(view::isShowing));
    }

    @Test
    void 같은_결과를_다시_넘기면_다시_띄우지_않는다() {
        ClearResult single = new ClearResult(1, TSpin.NONE, false, 0, false, 100);
        ClearNotificationView view = callFx(() -> new ClearNotificationView(22));

        assertTrue(callFx(() -> view.update(single)));
        assertFalse(callFx(() -> view.update(single)));
    }

    @Test
    void 알릴_것이_없거나_null이면_띄우지_않는다() {
        ClearNotificationView view = callFx(() -> new ClearNotificationView(22));

        assertFalse(callFx(() -> view.update(null)));
        assertFalse(callFx(() -> view.update(new ClearResult(0, TSpin.NONE, false, 0, false, 0))));
        assertFalse(callFx(view::isShowing));
    }

    @Test
    void 미리_본_것으로_처리한_결과는_띄우지_않는다() {
        ClearResult single = new ClearResult(1, TSpin.NONE, false, 0, false, 100);
        ClearNotificationView view = callFx(() -> new ClearNotificationView(22));

        runFx(() -> view.markSeen(single));

        assertFalse(callFx(() -> view.update(single)));
    }

    @Test
    void 종류별로_터미널_스킨_색을_쓴다() {
        ClearResult all = new ClearResult(4, TSpin.NONE, true, 2, true, 0);
        ClearNotificationView view = callFx(() -> new ClearNotificationView(22));
        runFx(() -> view.update(all));

        List<Label> labels = callFx(() -> view.getChildren().stream().map(n -> (Label) n).toList());
        assertEquals(List.of("B2B", "QUAD", "2 COMBO", "PERFECT CLEAR"),
                labels.stream().map(Label::getText).toList());   // 점수 0이면 점수 줄은 없다
        assertEquals(UiSkin.TERMINAL_ORANGE, labels.get(0).getTextFill());
        assertEquals(UiSkin.PHOSPHOR_GREEN, labels.get(1).getTextFill());
        assertEquals(UiSkin.PHOSPHOR_GREEN_DIM, labels.get(2).getTextFill());
        assertEquals(ClearNotificationView.PERFECT_CLEAR_COLOR, labels.get(3).getTextFill());
        assertEquals(UiSkin.TERMINAL_FONT, labels.get(1).getFont().getFamily());
    }

    @Test
    void 시간이_지나면_사라진다() {
        ClearNotificationView view = callFx(() -> new ClearNotificationView(22));
        runFx(() -> view.update(new ClearResult(1, TSpin.NONE, false, 0, false, 100)));

        waitUntil(() -> !view.isShowing(), 4000, "알림 애니메이션이 끝남");
        assertEquals(0.0, callFx(view::getOpacity), 0.001);
    }

    @Test
    void 새_알림이_오면_이전_알림을_바꾼다() {
        ClearNotificationView view = callFx(() -> new ClearNotificationView(22));
        runFx(() -> view.update(new ClearResult(1, TSpin.NONE, false, 0, false, 100)));
        runFx(() -> view.update(new ClearResult(2, TSpin.NONE, false, 1, false, 350)));

        assertEquals(List.of("DOUBLE", "1 COMBO", "+350"), callFx(view::shownLines));
    }

    @Test
    void 보드_틀_위에_얹어도_틀_크기는_그대로다() {
        StackPane[] holder = new StackPane[1];
        double[] before = new double[2];
        ClearNotificationView view = callFx(() -> {
            BoardView board = new BoardView(new DefaultPalette(), Board.WIDTH, Board.VISIBLE_HEIGHT);
            holder[0] = UiSkin.wrapBoardWithCrtFrame(board, 9.0);
            before[0] = holder[0].prefWidth(-1);
            before[1] = holder[0].prefHeight(-1);
            ClearNotificationView v = new ClearNotificationView(22);
            v.attachTo(holder[0], board);
            v.update(new ClearResult(1, TSpin.MINI, true, 12, true, 99_999));
            return v;
        });

        assertTrue(callFx(() -> holder[0].getChildren().contains(view)));
        assertEquals(before[0], callFx(() -> holder[0].prefWidth(-1)), 0.5);
        assertEquals(before[1], callFx(() -> holder[0].prefHeight(-1)), 0.5);
    }

    // ----- 화면에 붙인 모습 -----

    @Test
    void 일인_화면에서_줄을_지우면_알림이_뜬다() {
        Board board = new Board();
        GameManager game = new GameManager(board, () -> Tetromino.O, Difficulty.NORMAL);
        game.start();
        GameView view = callFx(() -> {
            GameView v = new GameView(game, new DefaultPalette(), new KeyBindings());
            stage = new Stage();
            stage.setScene(new Scene(v));
            stage.show();
            v.refresh();
            return v;
        });
        assertFalse(callFx(() -> view.clearNotification().isShowing()), "시작할 때는 알림이 없다");

        runFx(() -> {
            for (int c = 0; c < 8; c++) {
                board.fillCell(BOTTOM, c, Tetromino.I, null);
            }
            board.fillCell(BOTTOM - 1, 0, Tetromino.I, null);
            for (int i = 0; i < 4; i++) {
                game.moveRight();
            }
            game.hardDrop();
            view.refresh();
        });

        assertTrue(callFx(() -> view.clearNotification().isShowing()));
        assertEquals("SINGLE", callFx(() -> view.clearNotification().shownLines().get(0)));
    }

    @Test
    void 대전_화면에도_알림이_붙고_상대_화면에는_없다() {
        GameManager game = new GameManager(new Board(), () -> Tetromino.O, Difficulty.NORMAL);
        game.start();
        BattlePlayerView mine = callFx(() -> new BattlePlayerView(
                "P1", UiSkin.PHOSPHOR_GREEN, game, new DefaultPalette(), "", true));
        BattlePlayerView peer = callFx(() -> new BattlePlayerView(
                "상대", UiSkin.PHOSPHOR_GREEN, new DefaultPalette()));

        assertNotNull(mine.clearNotification());
        assertEquals(null, peer.clearNotification());

        runFx(() -> {
            Board board = game.getBoard();
            for (int c = 0; c < 8; c++) {
                board.fillCell(BOTTOM, c, Tetromino.I, null);
                board.fillCell(BOTTOM - 1, c, Tetromino.I, null);
            }
            for (int i = 0; i < 4; i++) {
                game.moveRight();
            }
            game.hardDrop();
            mine.refresh();
        });

        assertEquals(List.of("DOUBLE", "PERFECT CLEAR", "+1,500"),
                callFx(() -> mine.clearNotification().shownLines()));
    }
}
