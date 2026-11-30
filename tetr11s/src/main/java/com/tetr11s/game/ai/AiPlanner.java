package com.tetr11s.game.ai;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

import com.tetr11s.game.Board;
import com.tetr11s.game.GameManager;
import com.tetr11s.game.ItemGameManager;
import com.tetr11s.game.item.Item;
import com.tetr11s.game.tetromino.Block;
import com.tetr11s.game.tetromino.Cell;
import com.tetr11s.game.tetromino.Tetromino;
import com.tetr11s.game.tetromino.WallKick;

/**
 * AI 대전 봇의 두뇌: 지금 블럭을 어디에 놓을지 고른다.
 *
 * 지금 블럭을 0~3번 회전하고, 좌우로 갈 수 있는 모든 칸까지 옮겨서 하드드롭한 결과를 전부 계산한다.
 * 결과 판마다 점수를 매겨 가장 좋은 자리를 고른다.
 * - 좋은 점: 지운 줄 수
 * - 나쁜 점: 전체 높이, 구멍 수, 울퉁불퉁함
 *
 * 회전은 실제 게임(GameManager.rotateClockwise)과 같은 벽 킥 순서로, 이동은 한 칸씩 막힘을 확인하며 계산한다.
 * 그래서 고른 자리는 "회전 → 좌우 이동 → 하드드롭" 순서로 누르면 실제로 도착하는 자리다.
 *
 * 계산은 판 복사본(AiGrid)에서만 하므로 실제 게임에 영향을 주지 않고, JavaFX도 쓰지 않는다.
 * 언제 계산하고 어떤 간격으로 누를지는 조작 담당이 정한다.
 */
public final class AiPlanner {

    /**
     * 점수 가중치. 판 점수 = 높이 × 전체 높이 + 줄 × 지운 줄 + 구멍 × 구멍 수 + 울퉁불퉁 × 울퉁불퉁함
     * 기본값은 널리 쓰이는 휴리스틱 테트리스 AI의 출발값이다.
     */
    public record Weights(double height, double lines, double holes, double bumpiness) {

        public static final Weights DEFAULT = new Weights(-0.210066, 1.560666, -0.35663, -0.184483);

        double score(AiGrid grid, int linesCleared) {
            return height * grid.aggregateHeight()
                    + lines * linesCleared
                    + holes * grid.holes()
                    + bumpiness * grid.bumpiness();
        }
    }

    /** 실수할 때는 2등부터 이 순위까지 중에서 고른다. */
    static final int MISTAKE_RANK_LIMIT = 3;

    // 게임오버가 되는 자리의 점수
    private static final double GAME_OVER = Double.NEGATIVE_INFINITY;

    private final AiProfile profile;
    private final Weights weights;
    private final Random random;

    public AiPlanner(AiProfile profile) {
        this(profile, Weights.DEFAULT, new Random());
    }

    /**
     * @param random 실수할지와 몇 등을 고를지 정한다. 테스트에서는 seed를 정한 Random을 넘긴다
     */
    public AiPlanner(AiProfile profile, Weights weights, Random random) {
        this.profile = Objects.requireNonNull(profile, "profile");
        this.weights = Objects.requireNonNull(weights, "weights");
        this.random = Objects.requireNonNull(random, "random");
    }

    /**
     * 지금 블럭의 계획을 세운다.
     *
     * @return 조작할 블럭이 없으면(게임오버, 일시정지, 줄 삭제 중) 빈 값
     */
    public Optional<AiPlan> plan(GameManager game) {
        Block current = game.getCurrent();
        if (game.isGameOver() || game.isPaused() || game.isClearing() || current == null) {
            return Optional.empty();
        }
        AiGrid grid = AiGrid.from(game.getBoard());
        boolean canHold = game.canHold();
        if (canHold && game instanceof ItemGameManager itemGame) {
            Item currentItem = itemGame.getCurrentItem();
            Item swappedItem = game.getHeld() != null ? itemGame.getHeldItemType() : itemGame.getNextItemType();
            // 특수 형태(무게추 W / 메테오 M)는 일반 2x2 O블럭과 모양·물리가 달라 홀드 시뮬레이션 오판을 막는다
            if (isSpecialShapeItem(currentItem) || isSpecialShapeItem(swappedItem)) {
                canHold = false;
            }
        }
        return Optional.of(plan(grid, current, game.getNext(), game.getHeld(), canHold));
    }

    private static boolean isSpecialShapeItem(Item item) {
        return item == Item.W || item == Item.M;
    }

    /**
     * 판 복사본으로 계획을 세운다 (테스트에서 직접 부른다).
     *
     * @param current 지금 조작 중인 블럭 (이미 몇 칸 내려와 있어도 된다)
     * @param next    다음 블럭
     * @param held    홀드 칸의 블럭 (비어 있으면 null)
     * @param canHold 지금 홀드할 수 있는가
     */
    AiPlan plan(AiGrid grid, Block current, Tetromino next, Tetromino held, boolean canHold) {
        boolean considerHold = profile.useHold() && canHold && next != null;

        // 홀드 칸이 비어 있으면 홀드한 뒤에 올 블럭을 알 수 없다.
        // 두 쪽을 같은 조건으로 비교하려고 이번에는 둘 다 한 수만 본다.
        boolean lookahead = profile.lookahead() && !(considerHold && held == null);

        List<Candidate> mine = candidates(grid, current, next, lookahead);

        if (considerHold) {
            Tetromino swapped = held != null ? held : next;
            Tetromino afterSwap = held != null ? next : null;
            Block swappedBlock = Block.spawn(swapped, grid.width());
            if (grid.canPlace(swappedBlock)) {
                List<Candidate> theirs = candidates(grid, swappedBlock, afterSwap, lookahead);
                if (bestScore(theirs) > bestScore(mine)) {
                    return AiPlan.holdFirst();
                }
            }
        }
        return choose(grid, current, mine);
    }

    // ----- 후보 만들기 -----

    /** 이 판에서 start 블럭이 갈 수 있는 모든 자리와 점수. 도착 자리가 같으면 동작이 적은 쪽만 남긴다. */
    private List<Candidate> candidates(AiGrid grid, Block start, Tetromino following, boolean lookahead) {
        Map<Set<Cell>, Candidate> byLanding = new LinkedHashMap<>();

        Block turned = start;
        for (int rotations = 0; rotations < Tetromino.ROTATION_COUNT; rotations++) {
            if (rotations > 0) {
                turned = rotateLikeGame(grid, turned);
                if (turned == null) {
                    break;   // 이번 회전이 막히면 그다음 회전도 할 수 없다
                }
            }
            consider(grid, turned, rotations, 0, following, lookahead, byLanding);

            // 왼쪽(-1), 오른쪽(+1)으로 한 칸씩 가 보다가 막히면 멈춘다
            for (int dir = -1; dir <= 1; dir += 2) {
                Block moved = turned;
                for (int shift = dir; ; shift += dir) {
                    moved = moved.move(0, dir);
                    if (!grid.canPlace(moved)) {
                        break;
                    }
                    consider(grid, moved, rotations, shift, following, lookahead, byLanding);
                }
            }
        }
        return new ArrayList<>(byLanding.values());
    }

    private void consider(AiGrid grid, Block block, int rotations, int shift,
                          Tetromino following, boolean lookahead, Map<Set<Cell>, Candidate> byLanding) {
        Block landing = grid.drop(block);
        Set<Cell> key = Set.copyOf(landing.cells());
        int cost = rotations + Math.abs(shift);

        Candidate existing = byLanding.get(key);
        if (existing != null && existing.cost() <= cost) {
            return;
        }
        double score = evaluate(grid, landing, following, lookahead);
        if (score == GAME_OVER) {
            return;
        }
        byLanding.put(key, new Candidate(rotations, shift, landing, score));
    }

    /** GameManager.rotateClockwise와 같은 순서로 벽 킥을 시도한다. 회전할 수 없으면 null */
    static Block rotateLikeGame(AiGrid grid, Block block) {
        Block rotated = block.rotate();
        for (Cell kick : WallKick.offsets(block.type(), block.rotation())) {
            Block candidate = rotated.move(kick.row(), kick.col());
            if (grid.canPlace(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    // ----- 평가 -----

    /**
     * landing 자리에 고정한 결과의 점수.
     *
     * @param following 이 블럭 다음에 나올 블럭 (모르면 null)
     * @param lookahead following까지 놓아 보고 평가할지
     */
    private double evaluate(AiGrid grid, Block landing, Tetromino following, boolean lookahead) {
        // 락 아웃: 블럭 전체가 버퍼 행에 고정되면 게임오버 (GameManager.lockAndSpawn과 같은 규칙)
        boolean allInBuffer = landing.cells().stream().allMatch(c -> c.row() < Board.BUFFER_ROWS);
        if (allInBuffer) {
            return GAME_OVER;
        }

        AiGrid.Locked after = grid.lock(landing);
        if (following == null) {
            return weights.score(after.grid(), after.linesCleared());
        }

        // 블럭 아웃: 다음 블럭이 나올 자리가 막히면 게임오버
        Block nextSpawn = Block.spawn(following, grid.width());
        if (!after.grid().canPlace(nextSpawn)) {
            return GAME_OVER;
        }
        if (!lookahead) {
            return weights.score(after.grid(), after.linesCleared());
        }

        // 다음 블럭까지 놓아 본 가장 좋은 결과로 평가한다.
        // 두 번째 블럭의 점수에는 두 번째에 지운 줄만 들어 있으므로, 첫 번째에 지운 줄 점수를 더한다.
        double best = bestScore(candidates(after.grid(), nextSpawn, null, false));
        if (best == GAME_OVER) {
            return GAME_OVER;
        }
        return best + weights.lines() * after.linesCleared();
    }

    private static double bestScore(List<Candidate> candidates) {
        double best = GAME_OVER;
        for (Candidate c : candidates) {
            best = Math.max(best, c.score());
        }
        return best;
    }

    // ----- 고르기 -----

    private AiPlan choose(AiGrid grid, Block current, List<Candidate> candidates) {
        if (candidates.isEmpty()) {
            // 어디에 놓아도 게임오버: 그 자리에서 그대로 떨어뜨린다
            return AiPlan.place(0, 0, grid.drop(current));
        }

        List<Candidate> ranked = new ArrayList<>(candidates);
        ranked.sort(Comparator.comparingDouble(Candidate::score).reversed()
                .thenComparingInt(Candidate::cost));

        int pick = 0;
        if (profile.mistakeRate() > 0 && ranked.size() > 1 && random.nextDouble() < profile.mistakeRate()) {
            int limit = Math.min(MISTAKE_RANK_LIMIT, ranked.size());
            pick = 1 + random.nextInt(limit - 1);
        }

        Candidate chosen = ranked.get(pick);
        return AiPlan.place(chosen.rotations(), chosen.shift(), chosen.landing());
    }

    /** 갈 수 있는 자리 하나: 거기까지의 동작과 고정한 뒤의 점수 */
    private record Candidate(int rotations, int shift, Block landing, double score) {
        int cost() {
            return rotations + Math.abs(shift);
        }
    }
}
