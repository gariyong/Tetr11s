package com.tetr11s.game.ai;

import static com.tetr11s.game.ai.AiGridTest.grid;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.List;
import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.tetr11s.game.Board;
import com.tetr11s.game.Difficulty;
import com.tetr11s.game.GameManager;
import com.tetr11s.game.battle.BattleManager;
import com.tetr11s.game.battle.BattleMode;
import com.tetr11s.game.controller.GameAction;
import com.tetr11s.game.tetromino.Block;
import com.tetr11s.game.tetromino.Cell;
import com.tetr11s.game.tetromino.Tetromino;

class AiPlannerTest {

    // 실수 없음, 홀드·다음 블럭 보기 없음
    private static final AiProfile PLAIN = new AiProfile(100L, 0.0, false, false);
    // 실수 없음, 홀드만 사용
    private static final AiProfile HOLD = new AiProfile(100L, 0.0, true, false);
    // 실수 없음, 홀드와 다음 블럭 보기까지 사용 (Hard와 같은 판단)
    private static final AiProfile FULL = new AiProfile(100L, 0.0, true, true);

    private static AiPlanner planner(AiProfile profile) {
        return new AiPlanner(profile, AiPlanner.Weights.DEFAULT, new Random(1));
    }

    // 맨 아래 4줄이 9열만 비어 있는 판 (I를 세워 넣으면 4줄이 지워진다)
    private static AiGrid wellAtColumn9() {
        return grid(
                "XXXXXXXXX.",
                "XXXXXXXXX.",
                "XXXXXXXXX.",
                "XXXXXXXXX.");
    }

    // ----- 자리 고르기 -----

    @Test
    void dropsIPieceIntoTheWell() {
        AiGrid grid = wellAtColumn9();
        AiPlan plan = planner(PLAIN).plan(grid, Block.spawn(Tetromino.I, Board.WIDTH), Tetromino.O, null, false);

        assertFalse(plan.hold());
        assertTrue(plan.landing().cells().stream().allMatch(c -> c.col() == 9), plan.toString());
        assertEquals(4, grid.lock(plan.landing()).linesCleared());
        // 같은 자리로 가는 길이 여럿이면 동작이 가장 적은 길: 한 번 세우고(5열) 오른쪽 4칸
        assertEquals(1, plan.rotations());
        assertEquals(4, plan.shift());
    }

    @Test
    void leavesNoHoleOnEmptyBoardWhenPossible() {
        for (Tetromino type : List.of(Tetromino.O, Tetromino.I, Tetromino.T, Tetromino.L, Tetromino.J)) {
            AiGrid empty = grid();
            AiPlan plan = planner(PLAIN).plan(empty, Block.spawn(type, Board.WIDTH), Tetromino.O, null, false);

            assertEquals(0, empty.lock(plan.landing()).grid().holes(), type + " → " + plan);
        }
    }

    @Test
    void handlesShapeThatDoesNotRotate() {
        // 아이템 모드의 특수 블럭처럼 모양이 정해진 블럭은 회전해도 그대로라 회전 없이 놓는다
        Block special = Block.special(List.of(new Cell(0, 0), new Cell(0, 1), new Cell(0, 2)), Board.WIDTH);
        AiPlan plan = planner(PLAIN).plan(grid(), special, Tetromino.O, null, false);

        assertFalse(plan.hold());
        assertEquals(0, plan.rotations());
    }

    // ----- 홀드 -----

    @Test
    void holdsWhenHeldPieceFitsMuchBetter() {
        Block s = Block.spawn(Tetromino.S, Board.WIDTH);

        AiPlan withHold = planner(FULL).plan(wellAtColumn9(), s, Tetromino.O, Tetromino.I, true);
        assertTrue(withHold.hold());
        assertEquals(List.of(GameAction.HOLD), withHold.actions());

        // 이번 블럭에서 이미 홀드했으면 홀드하지 않는다
        assertFalse(planner(FULL).plan(wellAtColumn9(), s, Tetromino.O, Tetromino.I, false).hold());
        // 홀드를 쓰지 않는 세기(Easy)도 홀드하지 않는다
        assertFalse(planner(PLAIN).plan(wellAtColumn9(), s, Tetromino.O, Tetromino.I, true).hold());
    }

    // ----- 실수 -----

    @Test
    void mistakeNeverPicksTheBestSpot() {
        AiGrid grid = wellAtColumn9();
        Block t = Block.spawn(Tetromino.T, Board.WIDTH);
        Set<Cell> best = Set.copyOf(planner(PLAIN).plan(grid, t, Tetromino.O, null, false).landing().cells());

        AiPlanner clumsy = new AiPlanner(new AiProfile(100L, 1.0, false, false),
                AiPlanner.Weights.DEFAULT, new Random(3));
        for (int i = 0; i < 30; i++) {
            Set<Cell> chosen = Set.copyOf(clumsy.plan(grid, t, Tetromino.O, null, false).landing().cells());
            assertNotEquals(best, chosen);
        }
    }

    // ----- 실제 게임과 맞는지 -----

    @Test
    void planMatchesRealGameDuringPlay() {
        // 실제 게임에서 계획대로 눌렀을 때 모든 동작이 성공하고, 계획한 자리에 정확히 떨어지는지 본다
        for (long seed = 1; seed <= 10; seed++) {
            playFollowingPlans(seed, HOLD, 300);
        }
    }

    @Test
    void lookaheadPlanAlsoMatchesRealGame() {
        // 다음 블럭까지 보는 계산은 한 번에 몇 ms 걸려서 짧게만 돌린다
        for (long seed = 1; seed <= 2; seed++) {
            playFollowingPlans(seed, FULL, 100);
        }
    }

    @Test
    void planMatchesRealGameOnMessyBoards() {
        // 블럭이 높이 쌓인 판에서 회전하면 벽 킥이 자주 일어난다. 그래도 계획과 실제가 같은지 본다
        Random random = new Random(11);
        Tetromino[] types = Tetromino.values();
        AiPlanner planner = planner(PLAIN);
        int kicked = 0;

        for (int trial = 0; trial < 400; trial++) {
            Random pieces = new Random(trial);
            Board board = new Board();
            GameManager game = new GameManager(board, () -> types[pieces.nextInt(types.length)], Difficulty.NORMAL);
            game.start();

            // 지금 블럭 자리만 피해서 2~9행부터 아래로 칸을 무작위로 채운다
            Set<Cell> spawnCells = Set.copyOf(game.getCurrent().cells());
            int top = 2 + random.nextInt(8);
            double density = 0.25 + random.nextDouble() * 0.35;
            for (int row = top; row < board.height(); row++) {
                for (int col = 0; col < board.width(); col++) {
                    if (!spawnCells.contains(new Cell(row, col)) && random.nextDouble() < density) {
                        board.fillCell(row, col, Tetromino.Z, null);
                    }
                }
            }

            // 블럭이 몇 칸 내려온 상태에서도 맞는지 본다
            int falls = random.nextInt(4);
            for (int i = 0; i < falls && !game.isGameOver(); i++) {
                game.tick();
                if (game.isClearing()) {
                    game.finishLineClear();
                }
            }
            if (game.isGameOver()) {
                continue;
            }

            AiPlan plan = planner.plan(game).orElseThrow();
            if (usesWallKick(AiGrid.from(board), game.getCurrent(), plan.rotations())) {
                kicked++;
            }
            follow(game, plan);
        }

        // 이 테스트가 벽 킥이 일어나는 경우를 실제로 다뤘는지 확인한다
        assertTrue(kicked > 0, "벽 킥을 쓴 계획이 하나도 없음");
    }

    @Test
    void survivesLongGameWithoutMistakes() {
        GameManager game = BattleManager.createPlayer(BattleMode.NORMAL, Difficulty.NORMAL, 42L);
        game.start();
        AiPlanner planner = planner(HOLD);

        int placed = 0;
        while (!game.isGameOver() && placed < 500) {
            AiPlan plan = planner.plan(game).orElseThrow();
            follow(game, plan);
            if (!plan.hold()) {
                placed++;
            }
        }

        assertFalse(game.isGameOver(), "블럭 " + placed + "개째에서 게임오버");
        assertTrue(game.getLines() >= 180, "지운 줄: " + game.getLines());
    }

    @Test
    void returnsNothingWhileNoBlockToControl() {
        AiPlanner planner = planner(PLAIN);

        // 줄 삭제 중: O가 들어갈 4~5열만 빼고 맨 아래 줄을 채운 뒤 하드드롭
        Board board = new Board();
        GameManager game = new GameManager(board, () -> Tetromino.O, Difficulty.NORMAL);
        game.start();
        for (int col = 0; col < board.width(); col++) {
            if (col != 4 && col != 5) {
                board.fillCell(board.height() - 1, col, Tetromino.T, null);
            }
        }
        game.hardDrop();
        assertTrue(game.isClearing());
        assertTrue(planner.plan(game).isEmpty());

        game.finishLineClear();
        assertTrue(planner.plan(game).isPresent());

        // 일시정지 중
        game.togglePause();
        assertTrue(planner.plan(game).isEmpty());
        game.togglePause();
        assertTrue(planner.plan(game).isPresent());

        // 게임오버: O 바로 아래를 막아 버퍼 행에 고정되게 만든다 (락 아웃)
        Board blocked = new Board();
        GameManager over = new GameManager(blocked, () -> Tetromino.O, Difficulty.NORMAL);
        over.start();
        blocked.fillCell(Board.BUFFER_ROWS, 4, Tetromino.T, null);
        blocked.fillCell(Board.BUFFER_ROWS, 5, Tetromino.T, null);
        over.hardDrop();
        assertTrue(over.isGameOver());
        assertTrue(planner.plan(over).isEmpty());
    }

    // ----- 동작 순서 -----

    @Test
    void actionsAreRotateThenMoveThenDrop() {
        Block landing = new Block(Tetromino.T, 2, 18, 1);

        assertEquals(List.of(GameAction.ROTATE_CW, GameAction.ROTATE_CW,
                        GameAction.MOVE_LEFT, GameAction.MOVE_LEFT, GameAction.MOVE_LEFT, GameAction.HARD_DROP),
                AiPlan.place(2, -3, landing).actions());
        assertEquals(List.of(GameAction.MOVE_RIGHT, GameAction.HARD_DROP), AiPlan.place(0, 1, landing).actions());
        assertEquals(List.of(GameAction.HOLD), AiPlan.holdFirst().actions());
    }

    /** seed로 만든 게임에서 블럭 count개를 계획대로 놓는다 (게임오버가 되면 거기서 멈춘다). */
    private static void playFollowingPlans(long seed, AiProfile profile, int count) {
        GameManager game = BattleManager.createPlayer(BattleMode.NORMAL, Difficulty.NORMAL, seed);
        game.start();
        AiPlanner planner = planner(profile);

        int placed = 0;
        while (!game.isGameOver() && placed < count) {
            AiPlan plan = planner.plan(game).orElseThrow();
            follow(game, plan);
            if (!plan.hold()) {
                placed++;
            }
        }
    }

    /** start에서 rotations번 회전하는 동안 한 번이라도 제자리가 아닌 벽 킥으로 옮겨졌는가 */
    private static boolean usesWallKick(AiGrid grid, Block start, int rotations) {
        Block block = start;
        for (int i = 0; i < rotations; i++) {
            Block inPlace = block.rotate();
            block = AiPlanner.rotateLikeGame(grid, block);
            if (!inPlace.equals(block)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 계획대로 실제 게임을 조작한다. 모든 동작이 성공해야 하고, 하드드롭 직전 고스트 위치가 계획한 자리와 같아야 한다.
     * 줄 삭제 연출은 기다리지 않고 바로 끝낸다.
     */
    private static void follow(GameManager game, AiPlan plan) {
        for (GameAction action : plan.actions()) {
            switch (action) {
                case HOLD -> assertTrue(game.hold(), "홀드 실패: " + plan);
                case ROTATE_CW -> assertTrue(game.rotateClockwise(), "회전 실패: " + plan);
                case MOVE_LEFT -> assertTrue(game.moveLeft(), "왼쪽 이동 실패: " + plan);
                case MOVE_RIGHT -> assertTrue(game.moveRight(), "오른쪽 이동 실패: " + plan);
                case HARD_DROP -> {
                    assertEquals(Set.copyOf(plan.landing().cells()), Set.copyOf(game.getGhost().cells()),
                            "떨어질 자리가 다름: " + plan);
                    game.hardDrop();
                }
                default -> fail("계획에 없어야 할 동작: " + action);
            }
        }
        if (game.isClearing()) {
            game.finishLineClear();
        }
    }
}
