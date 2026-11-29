package com.tetr11s.game.controller;

import static com.tetr11s.fx.FxTestSupport.callFx;
import static com.tetr11s.fx.FxTestSupport.hasText;
import static com.tetr11s.fx.FxTestSupport.keyPressed;
import static com.tetr11s.fx.FxTestSupport.keyReleased;
import static com.tetr11s.fx.FxTestSupport.runFx;
import static com.tetr11s.fx.FxTestSupport.waitUntil;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.tetr11s.fx.FxTestBase;
import com.tetr11s.game.Board;
import com.tetr11s.game.Difficulty;
import com.tetr11s.game.GameManager;
import com.tetr11s.game.ItemGameManager;
import com.tetr11s.game.tetromino.Tetromino;
import com.tetr11s.game.view.GameView;
import com.tetr11s.settings.DefaultPalette;
import com.tetr11s.settings.KeyBindings;

import javafx.scene.Scene;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.stage.Stage;

/** 1인 게임 컨트롤러: 키 입력이 GameManager 동작으로 바뀌고, 게임 루프가 시간에 맞춰 진행되는지 확인한다 */
class GameControllerTest extends FxTestBase {

    private static final int BOTTOM = Board.HEIGHT - 1;

    private final List<Integer> quitScores = new ArrayList<>();
    private int restarts;

    private Stage stage;
    private GameController controller;
    private GameView view;

    @AfterEach
    void stopGame() {
        runFx(() -> {
            if (controller != null) {
                controller.stop();
            }
            if (stage != null) {
                stage.close();
            }
        });
    }

    private GameManager startGame(GameManager game, boolean withRestart) {
        runFx(() -> {
            view = new GameView(game, new DefaultPalette(), new KeyBindings());
            controller = withRestart
                    ? new GameController(game, view, new KeyBindings(), quitScores::add, () -> restarts++)
                    : new GameController(game, view, new KeyBindings(), quitScores::add);
            stage = new Stage();
            stage.setScene(new Scene(view));
            stage.show();
            controller.start();
        });
        return game;
    }

    private GameManager startGame(Tetromino type) {
        return startGame(new GameManager(new Board(), () -> type, Difficulty.NORMAL), true);
    }

    /** 키를 눌렀다 뗀다. 누를 때 이벤트가 소비됐는지 돌려준다 */
    private boolean tap(KeyCode code) {
        return callFx(() -> {
            KeyEvent press = keyPressed(code);
            controller.onKeyPressed(press);
            controller.onKeyReleased(keyReleased(code));
            return press.isConsumed();
        });
    }

    private static void blockSpawn(Board board) {
        for (int row = Board.BUFFER_ROWS; row < board.height(); row++) {
            for (int col = 3; col <= 6; col++) {
                board.fillCell(row, col, Tetromino.I, null);
            }
        }
    }

    @Test
    void 방향키로_블럭을_움직이고_회전한다() {
        GameManager game = startGame(Tetromino.T);
        int col = game.getCurrent().col();

        assertTrue(tap(KeyCode.LEFT));
        assertEquals(col - 1, game.getCurrent().col());
        tap(KeyCode.RIGHT);
        tap(KeyCode.RIGHT);
        assertEquals(col + 1, game.getCurrent().col());

        int rotation = game.getCurrent().rotation();
        tap(KeyCode.UP);
        assertNotEquals(rotation, game.getCurrent().rotation());

        int row = game.getCurrent().row();
        tap(KeyCode.DOWN);
        assertEquals(row + 1, game.getCurrent().row());
    }

    @Test
    void 스페이스는_하드드롭_C는_홀드다() {
        GameManager game = startGame(Tetromino.T);

        tap(KeyCode.SPACE);
        assertTrue(game.getScore() > 0, "하드드롭 점수");
        assertTrue(hasText(view, String.valueOf(game.getScore())), "점수판이 바로 갱신된다");

        tap(KeyCode.C);
        assertEquals(Tetromino.T, game.getHeld());
    }

    @Test
    void 묶이지_않은_키는_무시하고_이벤트도_소비하지_않는다() {
        GameManager game = startGame(Tetromino.T);
        int col = game.getCurrent().col();

        assertFalse(tap(KeyCode.F5));
        assertEquals(col, game.getCurrent().col());
    }

    @Test
    void P로_일시정지하고_다시_P로_계속한다() {
        GameManager game = startGame(Tetromino.T);

        tap(KeyCode.P);
        assertTrue(game.isPaused());
        assertTrue(hasText(view, "PAUSED"));
        int col = game.getCurrent().col();
        tap(KeyCode.LEFT);
        assertEquals(col, game.getCurrent().col(), "일시정지 중에는 움직이지 않는다");

        tap(KeyCode.P);
        assertFalse(game.isPaused());
    }

    @Test
    void Esc를_한번_누르면_일시정지_두번_누르면_점수와_함께_종료한다() {
        GameManager game = startGame(Tetromino.T);
        tap(KeyCode.SPACE);

        tap(KeyCode.ESCAPE);
        assertTrue(game.isPaused());
        assertTrue(quitScores.isEmpty());

        tap(KeyCode.ESCAPE);
        assertEquals(List.of(game.getScore()), quitScores);
    }

    @Test
    void 게임오버_뒤_Enter는_다시_하기_Esc는_종료다() {
        GameManager game = startGame(Tetromino.O);
        blockSpawn(game.getBoard());
        tap(KeyCode.SPACE);
        assertTrue(game.isGameOver());

        assertTrue(tap(KeyCode.ENTER));
        assertEquals(1, restarts);

        tap(KeyCode.ESCAPE);
        assertEquals(1, quitScores.size(), "게임오버 뒤 Esc는 일시정지 없이 바로 종료");
    }

    @Test
    void 다시_하기가_없으면_게임오버_뒤_Enter는_아무것도_안_한다() {
        GameManager game = startGame(new GameManager(new Board(), () -> Tetromino.O, Difficulty.NORMAL), false);
        blockSpawn(game.getBoard());
        tap(KeyCode.SPACE);

        assertFalse(tap(KeyCode.ENTER));
        assertEquals(0, restarts);
        assertFalse(hasText(view, "Enter : 다시 하기"));
    }

    @Test
    void 가만히_두면_블럭이_저절로_떨어진다() {
        GameManager game = startGame(Tetromino.T);
        int row = game.getCurrent().row();

        waitUntil(() -> game.getCurrent().row() > row, 5000, "자동 낙하");
    }

    @Test
    void 일시정지_중에는_저절로_떨어지지_않는다() throws InterruptedException {
        GameManager game = startGame(Tetromino.T);
        tap(KeyCode.P);
        int row = game.getCurrent().row();

        Thread.sleep(game.getDropIntervalMillis() + 300);
        assertEquals(row, (int) callFx(() -> game.getCurrent().row()));
    }

    @Test
    void 줄을_지우면_반짝인_뒤_게임_루프가_실제로_지운다() {
        GameManager game = startGame(Tetromino.O);
        Board board = game.getBoard();
        for (int col = 0; col < Board.WIDTH; col++) {
            if (col != 4 && col != 5) {
                board.fillCell(BOTTOM, col, Tetromino.I, null);
                board.fillCell(BOTTOM - 1, col, Tetromino.I, null);
            }
        }

        tap(KeyCode.SPACE);
        assertTrue(game.isClearing());

        waitUntil(() -> !game.isClearing(), 3000, "줄 삭제 연출이 끝남");
        assertEquals(2, game.getLines());
        assertEquals(null, board.get(BOTTOM, 0), "바닥 줄이 지워졌다");
    }

    @Test
    void 키를_꾹_누르면_반복해서_움직이고_떼면_멈춘다() {
        GameManager game = startGame(Tetromino.T);
        runFx(() -> controller.onKeyPressed(keyPressed(KeyCode.LEFT)));

        waitUntil(() -> game.getCurrent().col() == 0, 3000, "왼쪽 끝까지 반복 이동");

        runFx(() -> controller.onKeyReleased(keyReleased(KeyCode.LEFT)));
        runFx(() -> controller.onKeyPressed(keyPressed(KeyCode.RIGHT)));
        runFx(controller::releaseAllKeys);   // 창 포커스를 잃으면 누른 키를 모두 잊는다
        int col = callFx(() -> game.getCurrent().col());
        assertTrue(col <= 1, "포커스를 잃은 뒤에는 반복 이동이 멈춘다");
    }

    @Test
    void 아이템_게임도_루프에서_효과가_끝날_때까지_진행된다() {
        // 버그판 규칙: 블럭 4개마다 아이템이 붙는다
        ItemGameManager game = new ItemGameManager(Difficulty.NORMAL, true, () -> Tetromino.O);
        startGame(game, true);
        // 6번이면 아이템 블럭까지 떨어지고, 가운데에 12줄만 쌓여서 게임오버가 되지 않는다
        // (게임오버가 되면 루프가 멈춰서 줄 삭제가 끝나지 않으므로 그 전에 멈춘다)
        for (int i = 0; i < 6; i++) {
            tap(KeyCode.SPACE);
        }
        assertFalse(game.isGameOver());
        // 물 블럭은 보드에 남아 있는 동안 계속 출렁여서(hasActiveVisualEffects가 계속 true) 그걸로는 기다리지 않는다.
        // 기다릴 것은 아이템 효과(폭발·비산·물 차오름)와 그 뒤의 줄 삭제가 루프에서 끝나는 것
        waitUntil(() -> !game.isItemEffectAnimating(System.currentTimeMillis()) && !game.isClearing(),
                5000, "아이템 효과와 줄 삭제가 끝남");
    }
}
