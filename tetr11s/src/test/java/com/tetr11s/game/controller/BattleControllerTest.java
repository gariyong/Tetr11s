package com.tetr11s.game.controller;

import static com.tetr11s.fx.FxTestSupport.callFx;
import static com.tetr11s.fx.FxTestSupport.find;
import static com.tetr11s.fx.FxTestSupport.hasText;
import static com.tetr11s.fx.FxTestSupport.keyPressed;
import static com.tetr11s.fx.FxTestSupport.keyReleased;
import static com.tetr11s.fx.FxTestSupport.runFx;
import static com.tetr11s.fx.FxTestSupport.waitUntil;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.tetr11s.fx.FxTestBase;
import com.tetr11s.game.Board;
import com.tetr11s.game.Difficulty;
import com.tetr11s.game.GameManager;
import com.tetr11s.game.battle.BattleManager;
import com.tetr11s.game.battle.BattleMode;
import com.tetr11s.game.battle.BattleResult;
import com.tetr11s.game.tetromino.Tetromino;
import com.tetr11s.game.view.BattleView;
import com.tetr11s.settings.DefaultPalette;

import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.stage.Stage;

/** 로컬 대전 컨트롤러: 두 사람의 키가 각자의 보드로 가고, 일시정지·결과 메뉴 흐름이 맞는지 확인한다 */
class BattleControllerTest extends FxTestBase {

    /** 대전이 끝난 직후 키를 무시하는 시간(350ms)보다 조금 길게 기다린다 */
    private static final long RESULT_GUARD_WAIT_MS = 450;

    private int exits;
    private int restarts;
    private int appQuits;

    private Stage stage;
    private BattleController controller;
    private BattleView view;
    private GameManager p1;
    private GameManager p2;
    private BattleManager battle;

    @AfterEach
    void stopBattle() {
        runFx(() -> {
            if (controller != null) {
                controller.stop();
            }
            if (stage != null) {
                stage.close();
            }
        });
    }

    private void startBattle(BattleMode mode, long timeLimitMs) {
        p1 = new GameManager(new Board(), () -> Tetromino.T, Difficulty.NORMAL);
        p2 = new GameManager(new Board(), () -> Tetromino.T, Difficulty.NORMAL);
        battle = new BattleManager(mode, p1, p2, timeLimitMs);
        runFx(() -> {
            BattleKeyBindings bindings = new BattleKeyBindings();
            view = new BattleView(battle, new DefaultPalette(), bindings);
            controller = new BattleController(battle, view, bindings,
                    () -> exits++, () -> restarts++, () -> appQuits++);
            stage = new Stage();
            stage.setScene(new Scene(view));
            stage.show();
            controller.start();
        });
    }

    private void startBattle() {
        startBattle(BattleMode.NORMAL, 120_000);
    }

    private boolean tap(KeyCode code) {
        return callFx(() -> {
            KeyEvent press = keyPressed(code);
            controller.onKeyPressed(press);
            controller.onKeyReleased(keyReleased(code));
            return press.isConsumed();
        });
    }

    private static void blockSpawn(GameManager player) {
        Board board = player.getBoard();
        for (int row = Board.BUFFER_ROWS; row < board.height(); row++) {
            for (int col = 3; col <= 6; col++) {
                board.fillCell(row, col, Tetromino.I, null);
            }
        }
    }

    /** 1P를 게임오버시켜 2P 승리로 끝내고, 결과 메뉴가 키를 받기 시작할 때까지 기다린다 */
    private void finishWithPlayer2Win() throws InterruptedException {
        blockSpawn(p1);
        tap(KeyCode.SPACE);
        assertEquals(BattleResult.PLAYER2_WIN, battle.getResult());
        Thread.sleep(RESULT_GUARD_WAIT_MS);
    }

    @Test
    void 두_사람의_키는_각자의_블럭만_움직인다() {
        startBattle();
        int col1 = p1.getCurrent().col();
        int col2 = p2.getCurrent().col();

        assertTrue(tap(KeyCode.A));
        assertEquals(col1 - 1, p1.getCurrent().col());
        assertEquals(col2, p2.getCurrent().col());

        tap(KeyCode.RIGHT);
        assertEquals(col2 + 1, p2.getCurrent().col());
        assertEquals(col1 - 1, p1.getCurrent().col());

        tap(KeyCode.SPACE);
        assertTrue(p1.getScore() > 0);
        assertEquals(0, p2.getScore());
        tap(KeyCode.ENTER);
        assertTrue(p2.getScore() > 0, "진행 중에 Enter는 2P 하드드롭");
    }

    @Test
    void 묶이지_않은_키는_소비하지_않는다() {
        startBattle();
        assertFalse(tap(KeyCode.F5));
    }

    @Test
    void Esc로_일시정지하고_Enter나_P로_계속한다() {
        startBattle();

        tap(KeyCode.ESCAPE);
        assertTrue(hasVisiblePaused());
        int col = p1.getCurrent().col();
        tap(KeyCode.A);
        assertEquals(col, p1.getCurrent().col(), "일시정지 중에는 움직이지 않는다");

        tap(KeyCode.ENTER);
        assertFalse(hasVisiblePaused(), "Enter로 계속");
        tap(KeyCode.A);
        assertEquals(col - 1, p1.getCurrent().col());

        tap(KeyCode.ESCAPE);
        tap(KeyCode.P);
        assertFalse(hasVisiblePaused(), "P로도 계속");
        assertEquals(0, exits);
    }

    private boolean hasVisiblePaused() {
        return callFx(() -> {
            Label paused = find(view, Label.class, l -> "PAUSED".equals(l.getText()));
            for (Node node = paused; node != null; node = node.getParent()) {
                if (!node.isVisible()) {
                    return false;
                }
            }
            return paused != null;
        });
    }

    @Test
    void 일시정지_중_Esc를_한번_더_누르면_시작_메뉴로_나간다() {
        startBattle();
        tap(KeyCode.ESCAPE);
        tap(KeyCode.ESCAPE);
        assertEquals(1, exits);
    }

    @Test
    void 대전이_끝난_직후의_키는_무시해서_하드드롭_Enter가_메뉴를_누르지_않는다() {
        startBattle();
        blockSpawn(p1);
        tap(KeyCode.SPACE);
        assertTrue(battle.isFinished());

        tap(KeyCode.ENTER);   // 2P가 하드드롭하려고 누르던 Enter
        assertEquals(0, restarts, "결과가 뜨자마자 누른 Enter는 무시한다");
        assertTrue(hasText(view, "PLAYER 2 WIN!"));
    }

    @Test
    void 결과_메뉴에서_Enter는_다시_대전이다() throws InterruptedException {
        startBattle();
        finishWithPlayer2Win();

        assertTrue(tap(KeyCode.ENTER));
        assertEquals(1, restarts);
    }

    @Test
    void 결과_메뉴를_위아래로_옮겨_시작_메뉴와_게임_종료를_고른다() throws InterruptedException {
        startBattle();
        finishWithPlayer2Win();

        tap(KeyCode.DOWN);
        tap(KeyCode.ENTER);
        assertEquals(1, exits, "두 번째 항목: 시작 메뉴로");

        tap(KeyCode.DOWN);
        tap(KeyCode.ENTER);
        assertEquals(1, appQuits, "세 번째 항목: 게임 종료");

        tap(KeyCode.UP);
        tap(KeyCode.UP);
        tap(KeyCode.ENTER);
        assertEquals(1, restarts, "첫 번째 항목: 다시 대전");

        tap(KeyCode.F5);   // 다른 키는 무시
        tap(KeyCode.ESCAPE);
        assertEquals(2, exits, "결과 화면에서 Esc는 시작 메뉴로");
    }

    @Test
    void 가만히_두면_두_사람_블럭_모두_저절로_떨어진다() {
        startBattle();
        int row1 = p1.getCurrent().row();
        int row2 = p2.getCurrent().row();

        waitUntil(() -> p1.getCurrent().row() > row1 && p2.getCurrent().row() > row2, 5000, "양쪽 자동 낙하");
    }

    @Test
    void 시간제한_대전은_시간이_다_되면_점수로_승패를_정한다() {
        startBattle(BattleMode.TIME_LIMIT, 800);
        tap(KeyCode.SPACE);   // 1P만 점수를 얻는다

        waitUntil(battle::isFinished, 5000, "제한 시간 종료");
        assertEquals(BattleResult.PLAYER1_WIN, battle.getResult());
        waitUntil(() -> hasText(view, "PLAYER 1 WIN!"), 2000, "결과 카드");
        assertTrue(hasText(view, "00:00"));
    }

    @Test
    void 꾹_누른_키는_포커스를_잃으면_풀린다() {
        startBattle();
        runFx(() -> controller.onKeyPressed(keyPressed(KeyCode.A)));
        waitUntil(() -> p1.getCurrent().col() == 0, 3000, "1P 왼쪽 끝까지 반복 이동");

        runFx(controller::releaseAllKeys);
        runFx(() -> controller.onKeyPressed(keyPressed(KeyCode.D)));
        runFx(() -> controller.onKeyReleased(keyReleased(KeyCode.D)));
        assertEquals(1, (int) callFx(() -> p1.getCurrent().col()));
    }
}
