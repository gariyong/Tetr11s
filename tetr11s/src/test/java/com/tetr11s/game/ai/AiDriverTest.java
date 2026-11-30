package com.tetr11s.game.ai;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import org.junit.jupiter.api.Test;

import com.tetr11s.game.Board;
import com.tetr11s.game.Difficulty;
import com.tetr11s.game.GameManager;
import com.tetr11s.game.battle.BattleManager;
import com.tetr11s.game.battle.BattleMode;
import com.tetr11s.game.battle.BattleResult;
import com.tetr11s.game.controller.PlayerRunner;
import com.tetr11s.game.tetromino.Block;
import com.tetr11s.game.tetromino.Cell;
import com.tetr11s.game.tetromino.Tetromino;

class AiDriverTest {

    // 60fps 한 프레임
    private static final long FRAME = 16L;

    // 실수 없음, 홀드·다음 블럭 보기 없음
    private static final AiProfile PLAIN = new AiProfile(100L, 0.0, false, false);
    // 실수 없음, 홀드와 다음 블럭 보기 사용
    private static final AiProfile FULL = new AiProfile(100L, 0.0, true, true);

    private static AiPlanner planner(AiProfile profile) {
        return new AiPlanner(profile, AiPlanner.Weights.DEFAULT, new Random(1));
    }

    // ----- 누르는 간격 -----

    @Test
    void waitsThinkingTimeThenActsOncePerInterval() {
        GameManager game = BattleManager.createPlayer(BattleMode.NORMAL, Difficulty.NORMAL, 3L);
        PlayerRunner runner = start(game);
        AiDriver driver = new AiDriver(runner, planner(PLAIN), 100L);
        driver.reset(0L);

        List<Long> times = run(driver, runner, 0L, 3_000L);

        assertTrue(times.get(0) >= 100L, "생각하는 시간 없이 바로 눌렀음: " + times.get(0));
        for (int i = 1; i < times.size(); i++) {
            assertTrue(times.get(i) - times.get(i - 1) >= 100L, "간격보다 빨리 눌렀음: " + times);
        }
        assertTrue(times.size() >= 15, "3초 동안 누른 횟수: " + times.size());
    }

    @Test
    void keepsRemainingActionsBetweenPresses() {
        // 빈 판의 O는 옆으로 옮긴 뒤 떨어뜨린다. 내가 옮긴 블럭을 새 블럭으로 착각해서 계획을 버리면 안 된다
        GameManager game = new GameManager(new Board(), () -> Tetromino.O, Difficulty.NORMAL);
        PlayerRunner runner = start(game);
        AiDriver driver = new AiDriver(runner, planner(PLAIN), 100L);
        driver.reset(0L);

        long acted = runUntil(driver, runner, 0L, 1_000L, () -> !driver.pendingActions().isEmpty());
        int left = driver.pendingActions().size();

        // 다음 동작 차례 전까지 남은 동작이 그대로 있다
        for (long now = acted + FRAME; now < acted + 100L; now += FRAME) {
            driver.step(now);
            runner.step(now, FRAME);
            assertEquals(left, driver.pendingActions().size(), "남은 동작이 바뀜: " + now);
        }
    }

    @Test
    void resetDropsLeftoverActionsAndWaitsAgain() {
        GameManager game = new GameManager(new Board(), () -> Tetromino.O, Difficulty.NORMAL);
        PlayerRunner runner = start(game);
        AiDriver driver = new AiDriver(runner, planner(PLAIN), 100L);
        driver.reset(0L);

        long acted = runUntil(driver, runner, 0L, 1_000L, () -> !driver.pendingActions().isEmpty());

        driver.reset(acted);
        assertTrue(driver.pendingActions().isEmpty());
        List<Long> times = run(driver, runner, acted + FRAME, acted + 300L);
        assertTrue(times.get(0) >= acted + 100L, "reset 뒤 바로 눌렀음: " + times.get(0));
    }

    // ----- 계획대로 놓기 -----

    @Test
    void placesPieceWherePlannerChose() {
        GameManager preview = BattleManager.createPlayer(BattleMode.NORMAL, Difficulty.NORMAL, 5L);
        preview.start();
        AiPlan expected = planner(PLAIN).plan(preview).orElseThrow();

        GameManager game = BattleManager.createPlayer(BattleMode.NORMAL, Difficulty.NORMAL, 5L);
        PlayerRunner runner = start(game);
        AiDriver driver = new AiDriver(runner, planner(PLAIN), 100L);
        driver.reset(0L);

        runUntil(driver, runner, 0L, 5_000L, () -> !filledCells(game.getBoard()).isEmpty());

        assertEquals(Set.copyOf(expected.landing().cells()), filledCells(game.getBoard()));
    }

    @Test
    void holdsThenPlacesTheNewPiece() {
        // S, I 순서로 나오고 이후는 O. 맨 아래 4줄은 9열만 비어 있다
        Deque<Tetromino> order = new ArrayDeque<>(List.of(Tetromino.S, Tetromino.I));
        Board board = new Board();
        GameManager game = new GameManager(board, () -> order.isEmpty() ? Tetromino.O : order.poll(),
                Difficulty.NORMAL);
        PlayerRunner runner = start(game);
        for (int row = board.height() - 4; row < board.height(); row++) {
            for (int col = 0; col < board.width() - 1; col++) {
                board.fillCell(row, col, Tetromino.T, null);
            }
        }
        AiDriver driver = new AiDriver(runner, planner(FULL), 100L);
        driver.reset(0L);

        // S를 홀드하고, 나온 I를 세워서 9열에 넣어 4줄을 지운다
        runUntil(driver, runner, 0L, 3_000L, () -> game.getLines() == 4);

        assertEquals(Tetromino.S, game.getHeld());
    }

    // ----- 계획대로 안 될 때 -----

    @Test
    void dropsLeftoverActionsWhenGravityLocksPieceFirst() {
        // 손이 아주 느려서(15초) 동작 사이에 중력이 블럭을 바닥까지 내려 고정한다
        Board board = new Board();
        GameManager game = new GameManager(board, () -> Tetromino.O, Difficulty.NORMAL);
        PlayerRunner runner = start(game);
        int spawnCol = Block.spawn(Tetromino.O, board.width()).col();
        AiDriver driver = new AiDriver(runner, planner(PLAIN), 15_000L);
        driver.reset(0L);

        // 첫 동작을 누른 뒤에도 남은 동작이 있다 (이 테스트의 전제)
        long firstAction = runUntil(driver, runner, 0L, 20_000L, () -> !driver.pendingActions().isEmpty());

        long locked = runUntil(driver, runner, firstAction + FRAME, 40_000L,
                () -> !filledCells(board).isEmpty());
        assertTrue(locked < firstAction + 15_000L, "중력보다 손이 먼저 움직였음");

        // 다음 프레임에 새 블럭을 알아보고 남은 동작을 버린다. 지난 블럭용 동작이 새 블럭에 눌리지 않는다
        driver.step(locked + FRAME);
        assertTrue(driver.pendingActions().isEmpty(), "남은 동작: " + driver.pendingActions());
        assertEquals(spawnCol, game.getCurrent().col());
    }

    @Test
    void hardDropsInPlaceWhenMovesKeepFailing() {
        // 무게추처럼 이동·회전이 전부 막히는 게임
        Board board = new Board();
        GameManager stuck = new GameManager(board, () -> Tetromino.O, Difficulty.NORMAL) {
            @Override
            public boolean moveLeft() {
                return false;
            }

            @Override
            public boolean moveRight() {
                return false;
            }

            @Override
            public boolean rotateClockwise() {
                return false;
            }
        };
        PlayerRunner runner = start(stuck);
        AiDriver driver = new AiDriver(runner, planner(PLAIN), 100L);
        driver.reset(0L);

        long locked = runUntil(driver, runner, 0L, 2_000L, () -> !filledCells(board).isEmpty());

        // MAX_FAILURES(2)번 막힌 뒤 세 번째 차례에 그 자리(4~5열)에서 하드드롭했다
        assertTrue(locked >= (AiDriver.MAX_FAILURES + 1) * 100L, "막히기 전에 떨어뜨렸음: " + locked);
        assertTrue(locked < (AiDriver.MAX_FAILURES + 2) * 100L + FRAME, "너무 오래 고민함: " + locked);
        assertEquals(Set.of(new Cell(20, 4), new Cell(20, 5), new Cell(21, 4), new Cell(21, 5)),
                filledCells(board));

        // 다음 블럭은 막힌 횟수를 처음부터 다시 센다: 이번에도 두 번 시도한 뒤에 떨어뜨린다
        long lockedAgain = runUntil(driver, runner, locked + FRAME, locked + 2_000L,
                () -> filledCells(board).size() == 8);
        assertTrue(lockedAgain - locked >= (AiDriver.MAX_FAILURES + 1) * 100L,
                "다음 블럭은 시도도 안 하고 떨어뜨림: " + (lockedAgain - locked));
    }

    @Test
    void waitsWhileLinesAreClearingThenThinksAgain() {
        // O가 들어갈 4~5열만 빼고 맨 아래 줄을 채운다 → 첫 O로 한 줄을 지운다
        Board board = new Board();
        GameManager game = new GameManager(board, () -> Tetromino.O, Difficulty.NORMAL);
        PlayerRunner runner = start(game);
        for (int col = 0; col < board.width(); col++) {
            if (col != 4 && col != 5) {
                board.fillCell(board.height() - 1, col, Tetromino.T, null);
            }
        }
        AiDriver driver = new AiDriver(runner, planner(PLAIN), 100L);
        driver.reset(0L);

        long clearEnd = -1;
        List<Long> afterClear = new ArrayList<>();
        for (long now = 0; now <= 2_000L; now += FRAME) {
            boolean wasClearing = game.isClearing();
            boolean acted = driver.step(now);
            assertFalse(acted && wasClearing, "줄 삭제 중에 눌렀음: " + now);
            runner.step(now, FRAME);
            if (wasClearing && !game.isClearing()) {
                clearEnd = now;
            }
            if (acted && clearEnd >= 0) {
                afterClear.add(now);
            }
        }

        assertEquals(1, game.getLines());
        assertTrue(clearEnd >= 0, "줄 삭제가 끝나지 않음");
        assertTrue(afterClear.get(0) >= clearEnd + 100L, "새 블럭에서 생각하는 시간 없이 눌렀음");
    }

    @Test
    void doesNothingAfterGameOver() {
        Board board = new Board();
        GameManager game = new GameManager(board, () -> Tetromino.O, Difficulty.NORMAL);
        PlayerRunner runner = start(game);
        board.fillCell(Board.BUFFER_ROWS, 4, Tetromino.T, null);
        board.fillCell(Board.BUFFER_ROWS, 5, Tetromino.T, null);
        game.hardDrop();
        assertTrue(game.isGameOver());

        AiDriver driver = new AiDriver(runner, planner(PLAIN), 100L);
        driver.reset(0L);
        assertTrue(run(driver, runner, 0L, 1_000L).isEmpty());
    }

    // ----- 봇끼리 대전 -----

    @Test
    void botsFinishTimeLimitMatch() {
        BattleManager battle = BattleManager.create(BattleMode.TIME_LIMIT, Difficulty.NORMAL, 7L);
        long end = playBotMatch(battle, Difficulty.NORMAL, Difficulty.NORMAL, BattleManager.DEFAULT_TIME_LIMIT_MS + 1_000L);

        assertTrue(battle.isFinished(), "시간이 지나도 끝나지 않음: " + end);
        assertTrue(battle.getPlayer1().getLines() > 0);
        assertTrue(battle.getPlayer2().getLines() > 0);
    }

    @Test
    void hardBotBeatsEasyBot() {
        for (long seed = 1; seed <= 3; seed++) {
            BattleManager battle = BattleManager.create(BattleMode.NORMAL, Difficulty.NORMAL, seed);
            playBotMatch(battle, Difficulty.HARD, Difficulty.EASY, 600_000L);

            assertTrue(battle.isFinished(), "seed " + seed + ": 10분 안에 끝나지 않음");
            assertEquals(BattleResult.PLAYER1_WIN, battle.getResult(), "seed " + seed);
        }
    }

    // ----- 같은 블럭 판정 -----

    @Test
    void samePieceOnlyWhenItJustFell() {
        Block block = new Block(Tetromino.T, 1, 5, 3);

        assertTrue(AiDriver.isSamePiece(block, block));
        assertTrue(AiDriver.isSamePiece(block, block.move(2, 0)));   // 중력으로 내려옴
        assertFalse(AiDriver.isSamePiece(null, block));               // 처음 봄
        assertFalse(AiDriver.isSamePiece(block, block.move(0, 1)));   // 옆으로 옮겨짐
        assertFalse(AiDriver.isSamePiece(block, block.rotate()));     // 돌아감
        assertFalse(AiDriver.isSamePiece(block, new Block(Tetromino.T, 1, 0, 3)));   // 새로 나옴 (위로 감)
        assertFalse(AiDriver.isSamePiece(block, new Block(Tetromino.L, 1, 5, 3)));   // 종류가 다름
    }

    @Test
    void rejectsNonPositiveInterval() {
        PlayerRunner runner = new PlayerRunner(new GameManager());
        assertThrows(IllegalArgumentException.class, () -> new AiDriver(runner, planner(PLAIN), 0L));
    }

    // ----- 도우미 -----

    private static PlayerRunner start(GameManager game) {
        game.start();
        PlayerRunner runner = new PlayerRunner(game);
        runner.reset(0L);
        return runner;
    }

    /** BattleController.onFrame과 같은 순서(봇 → 플레이어 진행)로 프레임을 돌리고, 봇이 누른 시각을 돌려준다. */
    private static List<Long> run(AiDriver driver, PlayerRunner runner, long from, long to) {
        List<Long> times = new ArrayList<>();
        for (long now = from; now <= to; now += FRAME) {
            if (driver.step(now)) {
                times.add(now);
            }
            runner.step(now, FRAME);
        }
        return times;
    }

    /** stop이 참이 될 때까지 프레임을 돌리고 그 시각을 돌려준다. limit까지 안 되면 실패 */
    private static long runUntil(AiDriver driver, PlayerRunner runner, long from, long limit, BooleanSupplier stop) {
        for (long now = from; now <= limit; now += FRAME) {
            driver.step(now);
            runner.step(now, FRAME);
            if (stop.getAsBoolean()) {
                return now;
            }
        }
        return fail(limit + "ms 안에 기다리던 일이 일어나지 않음");
    }

    /** 봇 두 명이 대전한다. 끝나거나 limit이 되면 멈추고 그 시각을 돌려준다 */
    private static long playBotMatch(BattleManager battle, Difficulty bot1, Difficulty bot2, long limit) {
        battle.start();
        PlayerRunner runner1 = new PlayerRunner(battle.getPlayer1());
        PlayerRunner runner2 = new PlayerRunner(battle.getPlayer2());
        AiProfile profile1 = AiProfile.forDifficulty(bot1);
        AiProfile profile2 = AiProfile.forDifficulty(bot2);
        AiDriver driver1 = new AiDriver(runner1,
                new AiPlanner(profile1, AiPlanner.Weights.DEFAULT, new Random(11)), profile1.actionIntervalMs());
        AiDriver driver2 = new AiDriver(runner2,
                new AiPlanner(profile2, AiPlanner.Weights.DEFAULT, new Random(22)), profile2.actionIntervalMs());
        runner1.reset(0L);
        runner2.reset(0L);
        driver1.reset(0L);
        driver2.reset(0L);

        long now = 0L;
        for (; now <= limit && !battle.isFinished(); now += FRAME) {
            driver1.step(now);
            driver2.step(now);
            runner1.step(now, FRAME);
            runner2.step(now, FRAME);
            battle.update(FRAME);
        }
        return now;
    }

    private static Set<Cell> filledCells(Board board) {
        Set<Cell> cells = new HashSet<>();
        for (int row = 0; row < board.height(); row++) {
            for (int col = 0; col < board.width(); col++) {
                if (board.get(row, col) != null) {
                    cells.add(new Cell(row, col));
                }
            }
        }
        return cells;
    }
}