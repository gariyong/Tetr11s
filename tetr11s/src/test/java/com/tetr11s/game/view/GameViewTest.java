package com.tetr11s.game.view;

import static com.tetr11s.fx.FxTestSupport.callFx;
import static com.tetr11s.fx.FxTestSupport.find;
import static com.tetr11s.fx.FxTestSupport.hasText;
import static com.tetr11s.fx.FxTestSupport.runFx;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.tetr11s.fx.FxTestBase;
import com.tetr11s.game.Board;
import com.tetr11s.game.Difficulty;
import com.tetr11s.game.GameManager;
import com.tetr11s.game.ItemGameManager;
import com.tetr11s.game.controller.GameAction;
import com.tetr11s.game.item.Item;
import com.tetr11s.game.tetromino.Tetromino;
import com.tetr11s.settings.DefaultPalette;
import com.tetr11s.settings.KeyBindings;

import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.stage.Stage;

/** 1인 게임 화면: 점수판과 일시정지·게임오버 팝업이 게임 상태대로 보이는지 확인한다 */
class GameViewTest extends FxTestBase {

    private Stage stage;

    @AfterEach
    void closeWindow() {
        if (stage != null) {
            runFx(stage::close);
        }
    }

    /** O 블럭만 나오는 게임을 화면에 올린다 */
    private GameView show(GameManager game, KeyBindings bindings) {
        game.start();
        return callFx(() -> {
            GameView view = new GameView(game, new DefaultPalette(), bindings);
            stage = new Stage();
            stage.setScene(new Scene(view));
            stage.show();
            view.refresh();
            return view;
        });
    }

    private static GameManager oGame(Board board) {
        return new GameManager(board, () -> Tetromino.O, Difficulty.NORMAL);
    }

    /** O 블럭이 나오는 4~5열을 막아 다음 하드드롭에 게임오버가 되게 한다 */
    private static void blockSpawn(Board board) {
        for (int row = Board.BUFFER_ROWS; row < board.height(); row++) {
            board.fillCell(row, 4, Tetromino.I, null);
            board.fillCell(row, 5, Tetromino.I, null);
        }
    }

    /** 이 글자를 가진 라벨이 실제로 화면에 보이는가 (자신과 모든 부모가 visible) */
    private static boolean isShown(Node root, String text) {
        return callFx(() -> {
            Label label = find(root, Label.class, l -> text.equals(l.getText()));
            if (label == null) {
                return false;
            }
            for (Node node = label; node != null; node = node.getParent()) {
                if (!node.isVisible()) {
                    return false;
                }
            }
            return true;
        });
    }

    /** 옆 정보 칸에서 제목 라벨(SCORE, LEVEL, LINES) 바로 다음에 있는 값 */
    private static String valueAfter(GameView view, String heading) {
        java.util.List<String> texts = com.tetr11s.fx.FxTestSupport.texts(view);
        return texts.get(texts.indexOf(heading) + 1);
    }

    private static void refresh(GameView view) {
        runFx(view::refresh);
    }

    @Test
    void 시작하면_점수판이_0에서_시작하고_팝업은_없다() {
        GameView view = show(oGame(new Board()), new KeyBindings());

        assertTrue(isShown(view, "SCORE"));
        assertTrue(isShown(view, Difficulty.NORMAL.displayName()));
        assertFalse(isShown(view, "PAUSED"));
        assertFalse(isShown(view, "GAME OVER"));
    }

    @Test
    void 하드드롭하면_점수가_갱신된다() {
        GameManager game = oGame(new Board());
        GameView view = show(game, new KeyBindings());
        assertEquals("0", valueAfter(view, "SCORE"));
        assertEquals("1", valueAfter(view, "LEVEL"));

        runFx(game::hardDrop);
        refresh(view);

        assertTrue(game.getScore() > 0);
        assertEquals(String.valueOf(game.getScore()), valueAfter(view, "SCORE"));
    }

    @Test
    void 일시정지하면_계속하기와_종료_키를_안내하는_카드가_뜬다() {
        GameManager game = oGame(new Board());
        GameView view = show(game, new KeyBindings());

        runFx(game::togglePause);
        refresh(view);

        assertTrue(isShown(view, "PAUSED"));
        assertTrue(isShown(view, "게임이 일시정지되었습니다"));
        assertTrue(hasText(view, "P : 계속하기"));
        assertTrue(hasText(view, "Esc : 게임 종료"));

        runFx(game::togglePause);
        refresh(view);
        assertFalse(isShown(view, "PAUSED"));
    }

    @Test
    void 게임오버가_되면_점수와_다시하기_안내가_있는_팝업이_뜬다() {
        Board board = new Board();
        GameManager game = oGame(board);
        GameView view = show(game, new KeyBindings());
        runFx(() -> view.setRestartAvailable(true));

        blockSpawn(board);
        runFx(game::hardDrop);
        refresh(view);

        assertTrue(game.isGameOver());
        assertTrue(isShown(view, "GAME OVER"));
        assertTrue(isShown(view, String.format("점수 %,d점   |   레벨 %d   |   %d줄",
                game.getScore(), game.getLevel(), game.getLines())));
        assertTrue(isShown(view, "Enter : 다시 하기     |     Esc : 점수 기록으로"));
        assertFalse(isShown(view, "PAUSED"), "게임오버 카드가 일시정지 카드보다 우선이다");
    }

    @Test
    void 다시하기가_없으면_게임오버_팝업에는_종료_키만_안내한다() {
        Board board = new Board();
        GameManager game = oGame(board);
        GameView view = show(game, new KeyBindings());

        blockSpawn(board);
        runFx(game::hardDrop);
        refresh(view);

        assertTrue(isShown(view, "Esc : 점수 기록으로"));
        assertFalse(hasText(view, "Enter : 다시 하기"));
    }

    @Test
    void 조작_안내와_팝업은_바꾼_키_이름으로_보인다() {
        KeyBindings bindings = new KeyBindings();
        bindings.bind(GameAction.HARD_DROP, KeyCode.X);
        bindings.bind(GameAction.QUIT, KeyCode.Q);
        GameManager game = oGame(new Board());
        GameView view = show(game, bindings);

        assertTrue(hasText(view, "X : 바로 떨어뜨리기"));

        runFx(game::togglePause);
        refresh(view);
        assertTrue(hasText(view, "Q : 게임 종료"));
    }

    @Test
    void 아이템_게임은_다음_블럭_자리에_예약된_아이템을_보여준다() {
        // 버그판 규칙: 블럭 4개를 고정하면 다음 블럭에 아이템이 예약된다
        ItemGameManager game = new ItemGameManager(Difficulty.NORMAL, true, () -> Tetromino.O);
        GameView view = show(game, new KeyBindings());

        runFx(() -> {
            for (int i = 0; i < 4; i++) {
                game.hardDrop();
            }
        });
        refresh(view);

        Item reserved = game.getNextItemType();
        assertNotNull(reserved, "4번 고정하면 NEXT에 아이템이 예약된다");
        assertTrue(isShown(view, "NEXT"));
    }

    @Test
    void 줄_삭제_반짝임_중에도_화면을_다시_그릴_수_있다() {
        Board board = new Board();
        GameManager game = oGame(board);
        GameView view = show(game, new KeyBindings());
        for (int row = board.height() - 2; row < board.height(); row++) {
            for (int col = 0; col < board.width(); col++) {
                if (col != 4 && col != 5) {
                    board.fillCell(row, col, Tetromino.T, null);
                }
            }
        }
        runFx(game::hardDrop);
        assertTrue(game.isClearing());

        runFx(() -> {
            view.setLineClearFlash(true);
            view.refresh();
            view.setLineClearFlash(false);
            view.refresh();
        });
        assertEquals("2", valueAfter(view, "LINES"), "지운 줄 수는 반짝임이 시작될 때 이미 세어진다");

        runFx(game::finishLineClear);
        refresh(view);
        assertEquals("2", valueAfter(view, "LINES"));
    }
}
