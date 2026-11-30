package com.tetr11s.game.controller;

import org.junit.jupiter.api.AfterEach;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

import com.tetr11s.fx.FxTestBase;
import static com.tetr11s.fx.FxTestSupport.callFx;
import static com.tetr11s.fx.FxTestSupport.hasText;
import static com.tetr11s.fx.FxTestSupport.keyPressed;
import static com.tetr11s.fx.FxTestSupport.keyReleased;
import static com.tetr11s.fx.FxTestSupport.runFx;
import static com.tetr11s.fx.FxTestSupport.waitUntil;
import com.tetr11s.game.Board;
import com.tetr11s.game.Difficulty;
import com.tetr11s.game.GameManager;
import com.tetr11s.game.ai.AiProfile;
import com.tetr11s.game.battle.BattleManager;
import com.tetr11s.game.battle.BattleMode;
import com.tetr11s.game.battle.BattleResult;
import com.tetr11s.game.tetromino.Tetromino;
import com.tetr11s.game.view.BattleView;
import com.tetr11s.settings.DefaultPalette;
import com.tetr11s.settings.KeyBindings;

import javafx.scene.Scene;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.stage.Stage;

/** AI 대전 컨트롤러: 사람 키는 모두 플레이어로 가고, 플레이어 2는 봇이 움직이며, 일시정지 중에는 봇도 멈추는지 확인한다 */
class AiBattleControllerTest extends FxTestBase {

    // 사람 키를 확인할 때는 봇이 끼어들지 않도록 10분에 한 번 누르는 봇을 쓴다
    private static final AiProfile SLEEPY_BOT = new AiProfile(600_000L, 0.0, false, false);
    // 봇이 움직이는지 볼 때는 빠른 봇을 쓴다
    private static final AiProfile QUICK_BOT = new AiProfile(30L, 0.0, false, false);

    private int exits;

    private Stage stage;
    private BattleController controller;
    private BattleView view;
    private GameManager p1;
    private GameManager p2;
    private BattleManager battle;
    private KeyBindings playerKeys = new KeyBindings();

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

    private void startAiBattle(AiProfile bot) {
        p1 = new GameManager(new Board(), () -> Tetromino.T, Difficulty.NORMAL);
        p2 = new GameManager(new Board(), () -> Tetromino.T, Difficulty.NORMAL);
        battle = new BattleManager(BattleMode.NORMAL, p1, p2, 120_000);
        runFx(() -> {
            BattleKeyBindings bindings = new BattleKeyBindings();
            view = new BattleView(battle, new DefaultPalette(), bindings, Difficulty.HARD, playerKeys);
            controller = new BattleController(battle, view, bindings,
                    () -> exits++, () -> { }, () -> { }, bot, playerKeys);
            stage = new Stage();
            stage.setScene(new Scene(view));
            stage.show();
            controller.start();
        });
    }

    private boolean tap(KeyCode code) {
        return callFx(() -> {
            KeyEvent press = keyPressed(code);
            controller.onKeyPressed(press);
            controller.onKeyReleased(keyReleased(code));
            return press.isConsumed();
        });
    }

    private static boolean boardIsEmpty(GameManager player) {
        return callFx(() -> {
            Board board = player.getBoard();
            for (int row = 0; row < board.height(); row++) {
                for (int col = 0; col < board.width(); col++) {
                    if (board.get(row, col) != null) {
                        return false;
                    }
                }
            }
            return true;
        });
    }

    // 보드와 지금 블럭을 글자로 적는다 (상태가 바뀌었는지 비교할 때 쓴다)
    private static String snapshot(GameManager player) {
        return callFx(() -> {
            StringBuilder out = new StringBuilder(String.valueOf(player.getCurrent()));
            Board board = player.getBoard();
            for (int row = 0; row < board.height(); row++) {
                for (int col = 0; col < board.width(); col++) {
                    out.append(board.get(row, col) == null ? '.' : 'X');
                }
            }
            return out.toString();
        });
    }

    @Test
    void 싱글_모드_키로_플레이어를_움직이고_AI_보드는_건드리지_않는다() {
        startAiBattle(SLEEPY_BOT);
        int col1 = p1.getCurrent().col();
        int col2 = p2.getCurrent().col();

        assertTrue(tap(KeyCode.LEFT));
        assertEquals(col1 - 1, p1.getCurrent().col());

        assertFalse(tap(KeyCode.A), "로컬 대전 P1 키는 AI 대전에서 쓰지 않는다");
        assertEquals(col1 - 1, p1.getCurrent().col());

        assertTrue(tap(KeyCode.RIGHT));
        assertEquals(col1, p1.getCurrent().col());
        assertEquals(col2, p2.getCurrent().col(), "AI 블럭은 키로 움직이지 않는다");

        tap(KeyCode.SPACE);
        assertFalse(boardIsEmpty(p1), "Space는 플레이어 하드드롭");
        assertTrue(boardIsEmpty(p2));
    }

    @Test
    void AI는_스스로_블럭을_놓는다() {
        startAiBattle(QUICK_BOT);

        waitUntil(() -> !boardIsEmpty(p2), 5_000, "AI가 블럭을 놓은");
        assertTrue(boardIsEmpty(p1), "AI는 플레이어 보드를 건드리지 않는다");
    }

    @Test
    void 일시정지_중에는_AI도_멈추고_다시_시작하면_움직인다() throws InterruptedException {
        startAiBattle(QUICK_BOT);

        tap(KeyCode.ESCAPE);
        String paused = snapshot(p2);
        Thread.sleep(600);
        assertEquals(paused, snapshot(p2), "일시정지 중에 AI가 움직였다");

        tap(KeyCode.ENTER);
        Thread.sleep(300);
        assertEquals(paused, snapshot(p2), "AI 대전에서 Enter는 계속하기 키가 아니다");

        tap(KeyCode.P);   // 싱글 모드의 일시정지 키로 계속한다
        waitUntil(() -> !paused.equals(snapshot(p2)), 5_000, "다시 시작한 뒤 AI가 움직인");
        assertEquals(0, exits);
    }

    @Test
    void AI에게_지면_AI_WIN이_보인다() {
        startAiBattle(SLEEPY_BOT);
        Board board = p1.getBoard();
        for (int row = Board.BUFFER_ROWS; row < board.height(); row++) {
            for (int col = 3; col <= 6; col++) {
                board.fillCell(row, col, Tetromino.I, null);
            }
        }

        tap(KeyCode.SPACE);

        assertEquals(BattleResult.PLAYER2_WIN, battle.getResult());
        assertTrue(hasText(view, "AI WIN!"));
        assertTrue(hasText(view, String.format("PLAYER %,d점   vs   AI %,d점", p1.getScore(), p2.getScore())));
    }

    @Test
    void AI_대전_화면은_AI_이름과_싱글_모드_키_안내를_보여준다() {
        startAiBattle(SLEEPY_BOT);

        assertTrue(hasText(view, "AI 대전 · " + BattleMode.NORMAL.displayName()));
        assertTrue(hasText(view, "AI: " + Difficulty.HARD.displayName()), "상단에 AI 난이도");
        assertTrue(hasText(view, "AI가 조작합니다"));
        assertTrue(hasText(view, "Left / Right : 이동"), "싱글 모드 기본 키: ←/→");
        assertTrue(hasText(view, "P / Esc : 일시정지"), "싱글 모드 일시정지·종료 키");
        assertFalse(hasText(view, "PLAYER 2"));
        assertFalse(hasText(view, "로컬 대전"));
    }
}
