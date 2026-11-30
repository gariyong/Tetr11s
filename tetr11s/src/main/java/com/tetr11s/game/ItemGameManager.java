package com.tetr11s.game;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.Supplier;

import com.tetr11s.game.battle.AttackCalculator;
import com.tetr11s.game.battle.GarbageLine;
import com.tetr11s.game.item.Item;
import com.tetr11s.game.tetromino.Block;
import com.tetr11s.game.tetromino.Cell;
import com.tetr11s.game.tetromino.RouletteWheelGenerator;
import com.tetr11s.game.tetromino.Tetromino;

/**
 * 일반 낙하 규칙을 공유하면서, 아이템(L, W, H, O, M, H2O) 생성·효과를 처리한다.
 */
public class ItemGameManager extends GameManager {
    private static final List<Cell> METEOR_SHAPE = List.of(new Cell(0, 0));
    private static final List<Cell> WEIGHT_SHAPE = List.of(
            new Cell(0, 1), new Cell(0, 2),
            new Cell(1, 0), new Cell(1, 1),
            new Cell(1, 2), new Cell(1, 3));
    private static final int H2_EXPLOSION_RADIUS = 3;
    private static final int METEOR_DESTROY_RADIUS = 2;
    private static final int METEOR_SIDE_OFFSET = METEOR_DESTROY_RADIUS + 1;
    private static final int WATER_FILL_COUNT = 5;
    private static final long WATER_STEP_DELAY_MS = 90L;
    public static final long WATER_RISE_DURATION_MS = 260L;
    public static final long METEOR_SCATTER_DURATION_MS = 320L;
    public static final long METEOR_IMPACT_DURATION_MS = 300L;
    public static final long EXPLOSION_DURATION_MS = 360L;
    public static final long SCREEN_SHAKE_DURATION_MS = 360L;

    /** 메테오 충돌 후 대각선으로 비산하는 파편 연출용 정보 (H/O는 아이템 표시까지 유지) */
    public record MeteorFragment(Cell from, Cell peak, Cell to, Tetromino type, Item item, long startMs) {
    }

    /** 메테오 5x5 충돌 충격파 연출용 정보 */
    public record MeteorImpact(int row, int col, long startMs) {
    }

    /** 수소폭탄(H2) 7x7 폭발 연출용 정보 */
    public record ExplosionEffect(int row, int col, long startMs) {
    }

    private final Random random = new Random();
    private Item pendingItem;
    private List<Integer> pendingItemIndices = List.of();
    private Item currentItem;
    private List<Integer> currentItemIndices = List.of();
    // 홀드 칸 블럭에 붙은 아이템과 그 칸 번호 (아이템이 없으면 null / 빈 목록)
    private Item heldItem;
    private List<Integer> heldItemIndices = List.of();
    // hold() 도중 홀드 칸에서 꺼내는 블럭의 아이템 (spawnFromHold에서 쓴다)
    private Item itemFromHold;
    private List<Integer> itemIndicesFromHold = List.of();
    private int linesAtLastItem;
    private final boolean bugMode;
    private int locksSinceItem;
    private boolean weightCrushing;
    private final List<MeteorFragment> meteorFragments = new ArrayList<>();
    private final List<MeteorImpact> meteorImpacts = new ArrayList<>();
    private final List<ExplosionEffect> explosions = new ArrayList<>();
    private long itemEffectUntilMs;
    private boolean pendingMeteorChemistry;
    private long meteorChemistryReadyAtMs;
    private Block suspendedCurrentAfterClear;
    private Item suspendedCurrentItem;
    private List<Integer> suspendedCurrentItemIndices = List.of();
    private boolean suspendedWeightCrushing;
    private long shakeStartMs;
    private double shakeIntensity;
    private int nextItemGroupId = 1;

    public ItemGameManager() {
        this(Difficulty.DEFAULT);
    }

    public ItemGameManager(Difficulty difficulty) {
        this(difficulty, false);
    }

    public ItemGameManager(Difficulty difficulty, boolean bugMode) {
        this(difficulty, bugMode,
                new RouletteWheelGenerator(RouletteWheelGenerator.weightsWithI(difficulty.iBlockWeight())));
    }

    /**
     * 블럭 생성기를 직접 정한다.
     * 대전 모드에서 두 플레이어에게 같은 블럭 순서를 주려고 쓴다 (같은 seed의 생성기).
     */
    public ItemGameManager(Difficulty difficulty, boolean bugMode, Supplier<Tetromino> nextType) {
        super(new Board(), nextType, difficulty, true);
        this.bugMode = bugMode;
    }

    @Override
    public void start() {
        pendingItem = null;
        pendingItemIndices = List.of();
        currentItem = null;
        currentItemIndices = List.of();
        heldItem = null;
        heldItemIndices = List.of();
        itemFromHold = null;
        itemIndicesFromHold = List.of();
        linesAtLastItem = 0;
        locksSinceItem = 0;
        weightCrushing = false;
        meteorFragments.clear();
        meteorImpacts.clear();
        explosions.clear();
        itemEffectUntilMs = 0L;
        pendingMeteorChemistry = false;
        meteorChemistryReadyAtMs = 0L;
        suspendedCurrentAfterClear = null;
        suspendedCurrentItem = null;
        suspendedCurrentItemIndices = List.of();
        suspendedWeightCrushing = false;
        shakeStartMs = 0L;
        shakeIntensity = 0.0;
        nextItemGroupId = 1;
        super.start();
    }

    // ----- 무게추(W) 전용 조작 오버라이드 -----

    @Override
    public boolean moveLeft() {
        if (currentItem == Item.W && weightCrushing) {
            return false;
        }
        return super.moveLeft();
    }

    @Override
    public boolean moveRight() {
        if (currentItem == Item.W && weightCrushing) {
            return false;
        }
        return super.moveRight();
    }

    @Override
    public boolean rotateClockwise() {
        if (currentItem == Item.W || currentItem == Item.M) {
            return false;
        }
        return super.rotateClockwise();
    }

    @Override
    public boolean softDrop() {
        if (currentItem == Item.W) {
            if (!canAct()) {
                return false;
            }
            return stepWeightDown(); // 무게추는 점수 없이 하강
        }
        return super.softDrop();
    }

    @Override
    public int hardDrop() {
        if (!canAct()) {
            return 0;
        }
        if (pendingMeteorChemistry) {
            flushMeteorChemistry(System.currentTimeMillis(), true);
            if (!canAct()) {
                return 0;
            }
        }
        if (currentItem == Item.W) {
            int distance = 0;
            while (stepWeightDown()) {
                distance++;
            }
            // 무게추는 지나가는 행을 점수 없이 밀어버림 (score.addDrop 호출 안 함)
            lockAndSpawn();
            return distance;
        }
        return super.hardDrop();
    }

    @Override
    public boolean tick() {
        if (!canAct()) {
            return false;
        }
        if (currentItem == Item.W) {
            if (stepWeightDown()) {
                return true; // 무게추는 점수 없이 하강
            }
            if (pendingMeteorChemistry) {
                flushMeteorChemistry(System.currentTimeMillis(), true);
                if (!canAct()) {
                    return false;
                }
            }
            lockAndSpawn();
            return false;
        }
        if (pendingMeteorChemistry && !board.canPlace(current.move(1, 0))) {
            flushMeteorChemistry(System.currentTimeMillis(), true);
            if (!canAct()) {
                return false;
            }
        }
        return super.tick();
    }

    @Override
    public Block getGhost() {
        if (current == null) {
            return null;
        }
        if (currentItem == Item.W) {
            Block ghost = current;
            while (isWithinBottom(ghost.move(1, 0))) {
                ghost = ghost.move(1, 0);
            }
            return ghost;
        }
        return super.getGhost();
    }

    // ----- 홀드: 아이템도 블럭과 함께 홀드 칸에 들어갔다가 그대로 다시 나온다 -----

    @Override
    public boolean hold() {
        if (!canHold()) {
            return false;
        }
        // 꺼낼 블럭의 아이템과 넣을 블럭의 아이템을 맞바꾼다
        itemFromHold = heldItem;
        itemIndicesFromHold = heldItemIndices;
        heldItem = currentItem;
        heldItemIndices = currentItem == null ? List.of() : currentItemIndices;
        try {
            return super.hold();
        } finally {
            itemFromHold = null;
            itemIndicesFromHold = List.of();
        }
    }

    /** 무게추가 이미 블럭을 부수기 시작했으면 홀드할 수 없다 (부순 칸을 되돌릴 수 없으므로) */
    @Override
    public boolean canHold() {
        if (currentItem == Item.W && weightCrushing) {
            return false;
        }
        return super.canHold();
    }

    @Override
    protected void spawnFromHold(Tetromino type) {
        weightCrushing = false;
        if (itemFromHold == Item.M) {
            current = spawnMeteor();
            if (!board.canPlace(current)) {
                gameOver = true;
            }
        } else if (itemFromHold == Item.W) {
            current = Block.special(WEIGHT_SHAPE, board.width());
            if (!board.canPlace(current)) {
                gameOver = true;
            }
        } else {
            super.spawnFromHold(type);
        }
        // 같은 블럭 모양이 회전 0으로 다시 나오므로 아이템이 붙은 칸 번호도 그대로 쓸 수 있다
        currentItem = itemFromHold;
        currentItemIndices = currentItem == null ? List.of() : itemIndicesFromHold;
        itemFromHold = null;
        itemIndicesFromHold = List.of();
    }

    private boolean stepWeightDown() {
        Block candidate = current.move(1, 0);
        if (!isWithinBottom(candidate)) {
            return false;
        }
        for (Cell c : candidate.cells()) {
            if (board.isInside(c) && board.get(c.row(), c.col()) != null) {
                weightCrushing = true;
                board.clearCell(c.row(), c.col());
            }
        }
        current = candidate;
        return true;
    }

    private boolean isWithinBottom(Block block) {
        return block.cells().stream().allMatch(c -> c.row() < board.height());
    }

    // ----- 스폰 / 고정 / 아이템 효과 -----

    @Override
    protected void spawnNext() {
        weightCrushing = false;
        Item itemToSpawn = pendingItem;
        List<Integer> indicesToSpawn = pendingItemIndices;
        pendingItem = null;
        pendingItemIndices = List.of();

        if (itemToSpawn == Item.M) {
            // 1x1 단일 셀 메테오는 버퍼 행(0~1)에서 시작하면 2틱 동안 숨어 있으므로,
            // 보이는 최상단 행(Board.BUFFER_ROWS)부터 배치해 스폰 즉시 화면에 나타나게 한다.
            current = spawnMeteor();
            if (!board.canPlace(current)) {
                gameOver = true;
            }
        } else if (itemToSpawn == Item.W) {
            current = Block.special(WEIGHT_SHAPE, board.width());
            if (!board.canPlace(current)) {
                gameOver = true;
            }
        } else {
            super.spawnNext();
        }
        currentItem = itemToSpawn;
        if (currentItem == null) {
            currentItemIndices = List.of();
        } else if (currentItem == Item.M || currentItem == Item.W || indicesToSpawn.isEmpty()) {
            currentItemIndices = itemIndices(current, currentItem);
        } else {
            currentItemIndices = indicesToSpawn;
        }
        if (itemToSpawn != null) {
            locksSinceItem = 0;
        }

        // 다음 턴(NEXT 미리보기)에 대기할 아이템을 스폰 직후 예약해
        // 현재 블록을 조작하는 동안 NEXT 창에 대기 중인 아이템이 표시되도록 한다.
        scheduleNextPreviewItem();
    }

    private Block spawnMeteor() {
        Block base = Block.special(METEOR_SHAPE, board.width());
        for (int row = Board.BUFFER_ROWS; row >= 0; row--) {
            Block candidate = base.move(row, 0);
            if (board.canPlace(candidate)) {
                return candidate;
            }
        }
        return base;
    }

    private void clearActiveItemState() {
        currentItem = null;
        currentItemIndices = List.of();
        weightCrushing = false;
    }

    @Override
    public void finishLineClear() {
        if (!isClearing()) {
            return;
        }
        if (suspendedCurrentAfterClear != null) {
            board.clearRows(clearingRows);
            clearingRows = List.of();
            if (handlePostLineClear()) {
                return;
            }
            Block resume = suspendedCurrentAfterClear;
            Item resumeItem = suspendedCurrentItem;
            List<Integer> resumeIndices = suspendedCurrentItemIndices;
            boolean resumeWeightCrushing = suspendedWeightCrushing;
            suspendedCurrentAfterClear = null;
            suspendedCurrentItem = null;
            suspendedCurrentItemIndices = List.of();
            suspendedWeightCrushing = false;
            if (board.canPlace(resume)) {
                current = resume;
                currentItem = resumeItem;
                currentItemIndices = resumeItem == null ? List.of() : resumeIndices;
                weightCrushing = resumeItem == Item.W && resumeWeightCrushing;
            } else {
                addGarbageThenSpawn();
                if (current == null) {
                    clearActiveItemState();
                }
            }
            return;
        }
        super.finishLineClear();
        if (current == null) {
            clearActiveItemState();
        }
    }

    @Override
    protected boolean handlePostLineClear() {
        List<Cell> filledWater = resolveBoardChemistry(System.currentTimeMillis(), Set.of());
        List<Integer> full = board.fullRows();
        if (full.isEmpty()) {
            return false;
        }
        startAttackRecord(filledWater);
        recordClearedRows(full);
        sendAttack();
        score.addLineClear(full.size());
        clearingRows = full;
        current = null;
        clearActiveItemState();
        return true;
    }

    /**
     * 줄 삭제 후 위 블록이 내려오거나 메테오 비산이 착지한 뒤 보드 위에서 새로 완성된 H2O / H2 반응을 처리한다.
     * 반응으로 채워진 물 셀 목록을 반환한다.
     */
    private List<Cell> resolveBoardChemistry(long nowMs, Set<Cell> forbiddenWaterCells) {
        List<Cell> filledWater = new ArrayList<>();
        // 1) H2O(물) 반응을 먼저 검사: 8방향 인접으로 이어진 O + H 2개면 폭발 대신 물 생성
        for (int r = 0; r < board.height(); r++) {
            for (int c = 0; c < board.width(); c++) {
                if (board.getItem(r, c) == Item.O) {
                    filledWater.addAll(tryReactOxygen(new Cell(r, c), nowMs, forbiddenWaterCells));
                }
            }
        }

        // 2) 남은 H 중 인접한 다른 H가 있으면 H2 폭발 검사 (8방향)
        List<Cell> exploding = new ArrayList<>();
        for (int r = 0; r < board.height(); r++) {
            for (int c = 0; c < board.width(); c++) {
                if (board.getItem(r, c) == Item.H && touchesOtherHydrogen(new Cell(r, c))) {
                    exploding.add(new Cell(r, c));
                }
            }
        }
        for (Cell center : exploding) {
            if (board.getItem(center.row(), center.col()) == Item.H) {
                explode(center.row(), center.col(), nowMs);
            }
        }
        return filledWater;
    }

    /** 메테오 비산 파편이 착지 완료된 시점에 지연해 둔 화학 반응(H2O/H2)을 실행한다. */
    void flushMeteorChemistry(long nowMs, boolean force) {
        if (!pendingMeteorChemistry) {
            return;
        }
        if (!force && nowMs < meteorChemistryReadyAtMs) {
            return;
        }
        pendingMeteorChemistry = false;
        meteorChemistryReadyAtMs = 0L;
        if (isClearing()) {
            return;
        }
        Set<Cell> activeCells = current != null ? Set.copyOf(current.cells()) : Set.of();
        List<Cell> filledWater = resolveBoardChemistry(nowMs, activeCells);
        List<Integer> full = board.fullRows();
        if (!full.isEmpty()) {
            startAttackRecord(filledWater);
            recordClearedRows(full);
            sendAttack();
            score.addLineClear(full.size());
            suspendedCurrentAfterClear = current;
            suspendedCurrentItem = currentItem;
            suspendedCurrentItemIndices = currentItemIndices;
            suspendedWeightCrushing = weightCrushing;
            clearingRows = full;
            current = null;
            clearActiveItemState();
        }
    }

    @Override
    protected void lockAndSpawn() {
        flushMeteorChemistry(System.currentTimeMillis(), true);
        if (current == null || isClearing()) {
            return;
        }
        if (bugMode) {
            locksSinceItem++;
        }
        if (currentItem == Item.M) {
            // 메테오는 보드에 쌓이는 블록이 아니라 충돌 즉시 파괴·비산 후 소멸하므로
            // board.lock(current)을 거치지 않고 전용 충돌 경로로 처리한다.
            Block meteor = current;
            List<Cell> scattered = handleMeteorLocked(meteor);
            List<Integer> full = board.fullRows();
            startAttackRecord(scattered);
            recordClearedRows(full);
            sendAttack();
            lastActionRotation = false;
            // 줄을 안 지웠어도 고정이므로 점수 계산을 거친다 (콤보가 끊긴다)
            score.addLock(full.size(), TSpin.NONE, false);
            if (full.isEmpty()) {
                addGarbageThenSpawn();
                if (current == null) {
                    clearActiveItemState();
                }
            } else {
                clearingRows = full;
                current = null;
                clearActiveItemState();
            }
            return;
        }
        super.lockAndSpawn();
        if (current == null) {
            clearActiveItemState();
        }
    }

    @Override
    protected List<Integer> extraRowsToClear(Block locked) {
        if (currentItem != Item.L || locked == null) {
            return List.of(); // L 아이템이 아니면 추가로 지울 줄 없음 (빈 리스트 반환)
        }
        List<Integer> rows = new ArrayList<>();
        for (Cell cell : getItemCells(locked)) {
            if (board.isInside(cell)
                    && board.get(cell.row(), cell.col()) != null
                    && board.getItem(cell.row(), cell.col()) == Item.L
                    && !rows.contains(cell.row())) {
                rows.add(cell.row());
            }
        }
        return rows;
    }

    @Override
    protected boolean shouldSendAttackOnLock(Block locked) {
        // 무게추(W)는 블럭/줄을 지워도 상대에게 공격 줄을 보내지 않는다
        return currentItem != Item.W;
    }

    @Override
    protected List<GarbageLine> attackLinesFor(List<Integer> rows) {
        if (currentItem != Item.L || current == null) {
            return super.attackLinesFor(rows);
        }
        // L 아이템으로 지운 줄은 기존 보드 빈칸 모양 대신 테트로미노 자리만 구멍 낸 깔끔한 공격 줄을 만든다
        Set<Integer> lineClearItemRows = new HashSet<>(extraRowsToClear(current));
        List<GarbageLine> result = new ArrayList<>();
        for (int row : rows) {
            if (lineClearItemRows.contains(row)) {
                boolean[] filled = new boolean[board.width()];
                boolean any = false;
                for (int col = 0; col < board.width(); col++) {
                    boolean hole = isLockedCell(row, col);
                    filled[col] = !hole;
                    any |= filled[col];
                }
                if (any) {
                    result.add(new GarbageLine(filled));
                }
            } else {
                result.addAll(AttackCalculator.linesOf(board, List.of(row), getLockedCells()));
            }
        }
        return List.copyOf(result);
    }

    @Override
    protected void onBlockLocked(Block locked) {
        // board.lock(current)로 빈 칸 메타데이터를 정리하고 블럭을 고정한 직후에만 아이템을 주입한다.
        // Item.W는 stepWeightDown()으로 바닥까지 밀어낸 뒤 6칸 무게추 모양과 W 표시가 바닥에 그대로 남는다.
        // Item.M은 lockAndSpawn()에서 board.lock 없이 전용 충돌 경로로 처리된다.
        if (currentItem != null) {
            inject(locked, currentItem);
        }
        if (currentItem == Item.H) {
            handleHydrogenLocked(locked);
        } else if (currentItem == Item.O || currentItem == Item.H2O) {
            handleOxygenLocked(locked);
        }
    }

    // ----- 3. 수소(H) 처리 (주변 O와 물 반응 최우선, 남은 H가 2개 이상이거나 기존 H와 8방향 접촉 시 7x7 H2 폭발) -----

    private void handleHydrogenLocked(Block locked) {
        List<Cell> newHCells = new ArrayList<>(new LinkedHashSet<>(getItemCells(locked)));

        // 1) H가 1개든 2개 이상이든 주변(최대 2칸 8방향 연결)의 기존 O와 이어져 물(H2O)이 완성되면 물 우선 발동
        Set<Cell> checkedO = new HashSet<>();
        List<Cell> filledWater = new ArrayList<>();
        for (Cell hCell : newHCells) {
            for (int r = hCell.row() - 2; r <= hCell.row() + 2; r++) {
                for (int c = hCell.col() - 2; c <= hCell.col() + 2; c++) {
                    Cell candidate = new Cell(r, c);
                    if (board.isInside(candidate)
                            && board.getItem(r, c) == Item.O
                            && checkedO.add(candidate)) {
                        filledWater.addAll(tryReactOxygen(candidate));
                    }
                }
            }
        }
        addAttackExcludedCells(filledWater);

        // 물 반응에 소모되지 않고 남아있는 새 H 셀만 추린다
        List<Cell> remainingNewH = new ArrayList<>();
        for (Cell hCell : newHCells) {
            if (board.isInside(hCell) && board.getItem(hCell.row(), hCell.col()) == Item.H) {
                remainingNewH.add(hCell);
            }
        }

        // 2) 물에 쓰이지 않고 H가 2개 이상 남아 있는 테트로미노는 lock 상태가 되면 그대로 H2 폭발 발동
        if (remainingNewH.size() >= 2) {
            int sumRow = 0;
            int sumCol = 0;
            for (Cell c : remainingNewH) {
                sumRow += c.row();
                sumCol += c.col();
            }
            explode(sumRow / remainingNewH.size(), sumCol / remainingNewH.size());
            return;
        }

        // 3) 남은 단일 H가 보드의 다른 H와 8방향으로 접하면 H2 폭발 발동
        List<Cell> exploding = new ArrayList<>();
        for (Cell hCell : remainingNewH) {
            if (touchesOtherHydrogen(hCell)) {
                exploding.add(hCell);
            }
        }
        for (Cell center : exploding) {
            if (board.getItem(center.row(), center.col()) == Item.H) {
                explode(center.row(), center.col());
            }
        }
    }

    /** 대각선 포함 8방향에 다른 H 셀이 있는지 검사 */
    private boolean touchesOtherHydrogen(Cell hCell) {
        for (int r = hCell.row() - 1; r <= hCell.row() + 1; r++) {
            for (int c = hCell.col() - 1; c <= hCell.col() + 1; c++) {
                if (r == hCell.row() && c == hCell.col()) {
                    continue;
                }
                Cell neighbor = new Cell(r, c);
                if (board.isInside(neighbor) && board.getItem(r, c) == Item.H) {
                    return true;
                }
            }
        }
        return false;
    }

    private void explode(int row, int col) {
        explode(row, col, System.currentTimeMillis());
    }

    private void explode(int row, int col, long nowMs) {
        for (int r = row - H2_EXPLOSION_RADIUS; r <= row + H2_EXPLOSION_RADIUS; r++) {
            for (int c = col - H2_EXPLOSION_RADIUS; c <= col + H2_EXPLOSION_RADIUS; c++) {
                board.clearCell(r, c);
            }
        }
        explosions.add(new ExplosionEffect(row, col, nowMs));
        extendItemEffect(nowMs + EXPLOSION_DURATION_MS);
    }

    // ----- 4. 산소(O) 및 물(H2O) 처리 (물 차오름) -----

    private void handleOxygenLocked(Block locked) {
        List<Cell> filledWater = new ArrayList<>();
        for (Cell oCell : getItemCells(locked)) {
            if (board.isInside(oCell) && board.getItem(oCell.row(), oCell.col()) == Item.O) {
                filledWater.addAll(tryReactOxygen(oCell));
            }
        }
        addAttackExcludedCells(filledWater);
    }

    private List<Cell> tryReactOxygen(Cell oCell) {
        return tryReactOxygen(oCell, System.currentTimeMillis(), Set.of());
    }

    private List<Cell> tryReactOxygen(Cell oCell, long nowMs, Set<Cell> forbiddenWaterCells) {
        List<Cell> connectedHydrogens = findConnectedHydrogensForWater(oCell);
        if (connectedHydrogens.size() < 2) {
            return List.of();
        }
        // 반응에 사용된 O와 H 2개의 아이템 속성을 소모 (무한 재반응 방지)
        board.setItem(oCell.row(), oCell.col(), null);
        for (int i = 0; i < 2; i++) {
            Cell h = connectedHydrogens.get(i);
            board.setItem(h.row(), h.col(), null);
        }
        return fillWaterDownward(oCell, nowMs, forbiddenWaterCells);
    }

    /**
     * 산소(O)를 기준으로 상하좌우·대각선(8방향) 인접으로 이어서 그릴 수 있는 수소(H) 2개를 찾는다.
     * H-O-H뿐 아니라 O-H-H(예: 3x3에서 7-5-3, 7-5-9)도 모두 인식하며,
     * H2O 아이템 블록처럼 같은 그룹의 H 2개가 이어져 있으면 반드시 자기 그룹을 우선 소모한다.
     */
    private List<Cell> findConnectedHydrogensForWater(Cell oCell) {
        int oGroup = board.getItemGroup(oCell.row(), oCell.col());
        if (oGroup > 0) {
            List<Cell> sameGroupPair = findConnectedHydrogens(oCell, oGroup, true);
            if (sameGroupPair.size() >= 2) {
                return sameGroupPair;
            }
        }
        return findConnectedHydrogens(oCell, oGroup, false);
    }

    private List<Cell> findConnectedHydrogens(Cell oCell, int preferredGroup, boolean requireSameGroup) {
        List<Cell> direct = findAdjacentHydrogens(oCell, preferredGroup, requireSameGroup);
        if (direct.size() >= 2) {
            return List.of(direct.get(0), direct.get(1));
        }
        if (direct.size() == 1) {
            Cell firstH = direct.get(0);
            for (Cell secondH : findAdjacentHydrogens(firstH, preferredGroup, requireSameGroup)) {
                if (!secondH.equals(oCell) && !secondH.equals(firstH)) {
                    return List.of(firstH, secondH);
                }
            }
        }
        return List.of();
    }

    private List<Cell> findAdjacentHydrogens(Cell origin, int preferredGroup, boolean requireSameGroup) {
        List<Cell> hydrogens = new ArrayList<>();
        for (int r = origin.row() - 1; r <= origin.row() + 1; r++) {
            for (int c = origin.col() - 1; c <= origin.col() + 1; c++) {
                if (r == origin.row() && c == origin.col()) {
                    continue;
                }
                Cell target = new Cell(r, c);
                if (board.isInside(target) && board.getItem(r, c) == Item.H) {
                    if (!requireSameGroup || board.getItemGroup(r, c) == preferredGroup) {
                        hydrogens.add(target);
                    }
                }
            }
        }
        if (!requireSameGroup && preferredGroup > 0 && hydrogens.size() > 1) {
            hydrogens.sort((a, b) -> {
                boolean aSame = board.getItemGroup(a.row(), a.col()) == preferredGroup;
                boolean bSame = board.getItemGroup(b.row(), b.col()) == preferredGroup;
                return Boolean.compare(bSame, aSame);
            });
        }
        return hydrogens;
    }

    private List<Cell> fillWaterDownward(Cell origin, long nowMs, Set<Cell> forbiddenCells) {
        // 보드 맨 아래 행의 빈 칸부터 위로 올라가며 최대 WATER_FILL_COUNT칸을 물로 채운다.
        List<Cell> candidates = new ArrayList<>();
        for (int r = board.height() - 1; r >= Board.BUFFER_ROWS; r--) {
            for (int c = 0; c < board.width(); c++) {
                if (board.get(r, c) == null) {
                    Cell cell = new Cell(r, c);
                    if (!forbiddenCells.contains(cell)) {
                        candidates.add(cell);
                    }
                }
            }
        }

        candidates.sort((left, right) -> {
            int rowCmp = Integer.compare(right.row(), left.row()); // 보드 맨 밑 행부터 차오름
            if (rowCmp != 0) {
                return rowCmp;
            }
            int distCmp = Integer.compare(Math.abs(left.col() - origin.col()), Math.abs(right.col() - origin.col()));
            if (distCmp != 0) {
                return distCmp;
            }
            return Integer.compare(left.col(), right.col());
        });

        List<Cell> filled = new ArrayList<>();
        int count = Math.min(WATER_FILL_COUNT, candidates.size());
        for (int i = 0; i < count; i++) {
            Cell cell = candidates.get(i);
            board.fillWaterCell(cell.row(), cell.col(), Tetromino.I, nowMs + i * WATER_STEP_DELAY_MS);
            filled.add(cell);
        }
        if (count > 0) {
            extendItemEffect(nowMs + (count - 1) * WATER_STEP_DELAY_MS + WATER_RISE_DURATION_MS);
        }
        return filled;
    }

    // ----- 5. 메테오(M) 처리 (충돌 지점 중심 5x5 파괴 + 좌우 ±3열 바깥쪽 비산 + H/O 무조건 생존 비산 + 충격파/흔들림) -----

    private record ScatteredCell(Cell source, Tetromino type, Item item, int itemGroup,
                                 boolean garbage, boolean water, long waterStartMs, int pushDir) {
    }

    private List<Cell> handleMeteorLocked(Block locked) {
        List<Cell> meteorCells = getItemCells(locked);
        Cell center = meteorCells.isEmpty() ? locked.cells().get(0) : meteorCells.get(0);
        // 메테오는 블록 바로 위 빈 칸에서 멈추므로, 실제 부딪힌 바로 아래 블록 행을 파괴 중심으로 삼아 스택 깊숙이 파낸다.
        int impactRow = Math.min(board.height() - 1, center.row() + 1);
        int impactCol = center.col();
        long now = System.currentTimeMillis();
        List<ScatteredCell> cellsToScatter = new ArrayList<>();

        // 1. 파괴존 (충돌 중심 5x5 박스): 일반 셀은 완전 파괴, H/O 셀은 무조건 살려서 바깥쪽 비산 목록에 보존
        for (int r = impactRow - METEOR_DESTROY_RADIUS; r <= impactRow + METEOR_DESTROY_RADIUS; r++) {
            for (int c = impactCol - METEOR_DESTROY_RADIUS; c <= impactCol + METEOR_DESTROY_RADIUS; c++) {
                Cell target = new Cell(r, c);
                if (!board.isInside(target)) {
                    continue;
                }
                if (board.get(r, c) != null) {
                    Item itemOnBoard = board.getItem(r, c);
                    if (itemOnBoard == Item.H || itemOnBoard == Item.O) {
                        int pushDir = c < impactCol ? -1 : (c > impactCol ? 1 : (random.nextBoolean() ? -1 : 1));
                        cellsToScatter.add(new ScatteredCell(
                                target, board.get(r, c), itemOnBoard, board.getItemGroup(r, c),
                                board.isGarbage(r, c), board.isWater(r, c), board.getWaterStartMs(r, c), pushDir));
                    }
                }
                board.clearCell(r, c);
            }
        }

        // 2. 비산존 (5x5 박스의 바로 좌우 옆 라인): 일반 셀과 H/O 셀 모두 바깥쪽 대각선 비산 대상에 추가
        int[] sideCols = {impactCol - METEOR_SIDE_OFFSET, impactCol + METEOR_SIDE_OFFSET};
        for (int sideCol : sideCols) {
            int pushDir = sideCol < impactCol ? -1 : 1;
            for (int r = impactRow - METEOR_DESTROY_RADIUS; r <= impactRow + METEOR_DESTROY_RADIUS; r++) {
                Cell target = new Cell(r, sideCol);
                if (!board.isInside(target) || board.get(r, sideCol) == null) {
                    continue;
                }
                Item itemOnBoard = board.getItem(r, sideCol);
                Tetromino blockType = board.get(r, sideCol);
                int group = board.getItemGroup(r, sideCol);
                boolean isGarbage = board.isGarbage(r, sideCol);
                boolean isWater = board.isWater(r, sideCol);
                long waterStart = board.getWaterStartMs(r, sideCol);
                board.clearCell(r, sideCol);
                cellsToScatter.add(new ScatteredCell(
                        target, blockType, itemOnBoard, group, isGarbage, isWater, waterStart, pushDir));
            }
        }

        // 3. 비산 대상 셀들을 오직 바깥 방향(pushDir)으로만 대각선 비산 후 중력 낙하
        List<Cell> landedCells = new ArrayList<>();
        for (ScatteredCell cell : cellsToScatter) {
            Cell dest = scatterCellAndFall(cell, impactCol, now);
            if (dest != null) {
                landedCells.add(dest);
            }
        }

        // 4. 비산되어 착지한 H/O의 연쇄 화학 반응은 파편이 실제로 착지 완료된 시점에 처리 (충돌 시점 조기 H2 발동 방지)
        if (!landedCells.isEmpty()) {
            pendingMeteorChemistry = true;
            meteorChemistryReadyAtMs = now + METEOR_SCATTER_DURATION_MS;
        }

        // 5. 메테오 5x5 충격파 연출 및 화면 흔들림 발동 (강도 11px)
        meteorImpacts.add(new MeteorImpact(impactRow, impactCol, now));
        extendItemEffect(now + METEOR_IMPACT_DURATION_MS);
        triggerScreenShake(11.0, now);
        return landedCells;
    }

    /**
     * 셀을 오직 바깥 방향(pushDir) 위쪽 포물선으로만 튕겨낸 뒤 중력으로 낙하시킨다.
     * 절대로 메테오 크레이터 안쪽(-pushDir)으로 되튀어 돌아오지 않는다.
     * 벽에 막혀 바깥 칸이 없으면 일반 셀은 소멸하고, H/O 셀은 크레이터 바깥 빈 칸 우선으로 대피 생존한다.
     */
    private Cell scatterCellAndFall(ScatteredCell cell, int impactCol, long nowMs) {
        int dir = cell.pushDir();
        List<Integer> outsideCraterCols = new ArrayList<>();
        List<Integer> otherOutwardCols = new ArrayList<>();

        // 선호 비산 거리(2, 1, 3, ...) 순으로 바깥 방향 열을 수집하되 크레이터 바깥 열을 우선한다.
        int[] preferredDists = {2, 1, 3, 4, 5, 6, 7, 8, 9};
        for (int dist : preferredDists) {
            int destCol = cell.source().col() + dir * dist;
            if (destCol < 0 || destCol >= board.width()) {
                continue;
            }
            if (Math.abs(destCol - impactCol) > METEOR_DESTROY_RADIUS) {
                outsideCraterCols.add(destCol);
            } else {
                otherOutwardCols.add(destCol);
            }
        }

        for (int destCol : outsideCraterCols) {
            Cell peak = findOutwardPeak(cell.source().row(), destCol);
            if (peak != null) {
                return landScatteredCell(cell, peak, nowMs);
            }
        }
        for (int destCol : otherOutwardCols) {
            Cell peak = findOutwardPeak(cell.source().row(), destCol);
            if (peak != null) {
                return landScatteredCell(cell, peak, nowMs);
            }
        }

        // H, O는 무조건 살린 채 비산: 벽에 막혀 바깥 열이 없으면 자기 열 위쪽(크레이터 밖일 때) -> 크레이터 바깥 빈 칸 -> 전체 빈 칸 순으로 대피
        if (cell.item() == Item.H || cell.item() == Item.O) {
            if (Math.abs(cell.source().col() - impactCol) > METEOR_DESTROY_RADIUS) {
                Cell straightUp = findOutwardPeak(cell.source().row(), cell.source().col());
                if (straightUp != null) {
                    return landScatteredCell(cell, straightUp, nowMs);
                }
            }
            Cell fallbackPeak = findNearestEmptyCell(cell.source(), impactCol);
            if (fallbackPeak != null) {
                return landScatteredCell(cell, fallbackPeak, nowMs);
            }
        }
        return null;
    }

    /** 대상 열에서 포물선 정점(peak)으로 쓸 빈 공중 칸을 찾는다 (벽에 블록이 쌓여 있어도 그 위 공중으로 넘어감). */
    private Cell findOutwardPeak(int sourceRow, int destCol) {
        int preferredPeak = Math.max(Board.BUFFER_ROWS, sourceRow - 2);
        for (int r = preferredPeak; r >= Board.BUFFER_ROWS; r--) {
            if (board.get(r, destCol) == null) {
                return new Cell(r, destCol);
            }
        }
        return null;
    }

    private Cell landScatteredCell(ScatteredCell cell, Cell peak, long nowMs) {
        int landingRow = peak.row();
        while (landingRow + 1 < board.height() && board.get(landingRow + 1, peak.col()) == null) {
            landingRow++;
        }
        if (board.get(landingRow, peak.col()) != null) {
            return null;
        }
        Cell dest = new Cell(landingRow, peak.col());
        board.fillCellWithMeta(landingRow, peak.col(), cell.type(), cell.item(), cell.itemGroup(),
                cell.garbage(), cell.water(), cell.waterStartMs());
        meteorFragments.add(new MeteorFragment(cell.source(), peak, dest, cell.type(), cell.item(), nowMs));
        extendItemEffect(nowMs + METEOR_SCATTER_DURATION_MS);
        return dest;
    }

    private Cell findNearestEmptyCell(Cell origin, int impactCol) {
        Cell bestOutside = null;
        int bestOutsideDist = Integer.MAX_VALUE;
        Cell bestAny = null;
        int bestAnyDist = Integer.MAX_VALUE;
        for (int r = Board.BUFFER_ROWS; r < board.height(); r++) {
            for (int c = 0; c < board.width(); c++) {
                if (board.get(r, c) == null) {
                    int dist = Math.abs(r - origin.row()) + Math.abs(c - origin.col());
                    if (Math.abs(c - impactCol) > METEOR_DESTROY_RADIUS && dist < bestOutsideDist) {
                        bestOutsideDist = dist;
                        bestOutside = new Cell(r, c);
                    }
                    if (dist < bestAnyDist) {
                        bestAnyDist = dist;
                        bestAny = new Cell(r, c);
                    }
                }
            }
        }
        return bestOutside != null ? bestOutside : bestAny;
    }

    private void triggerScreenShake(double intensity, long nowMs) {
        this.shakeStartMs = nowMs;
        this.shakeIntensity = Math.max(this.shakeIntensity, intensity);
    }

    /** 현재 시각 기준 화면 흔들림 오프셋(dx, dy)을 반환한다. 종료 시 (0, 0)으로 리셋된다. */
    public double[] getShakeOffset(long nowMs) {
        if (shakeStartMs == 0L) {
            return new double[] {0.0, 0.0};
        }
        long elapsed = nowMs - shakeStartMs;
        if (elapsed >= SCREEN_SHAKE_DURATION_MS) {
            shakeStartMs = 0L;
            shakeIntensity = 0.0;
            return new double[] {0.0, 0.0};
        }
        double decay = 1.0 - (double) elapsed / SCREEN_SHAKE_DURATION_MS;
        double dx = Math.sin(elapsed * 0.095) * shakeIntensity * decay;
        double dy = Math.cos(elapsed * 0.125) * shakeIntensity * decay * 0.75;
        return new double[] {dx, dy};
    }

    private void extendItemEffect(long untilMs) {
        if (untilMs > itemEffectUntilMs) {
            itemEffectUntilMs = untilMs;
        }
    }

    /** 아이템 효과(물 차오름, 수소폭탄 폭발, 메테오 비산)가 아직 화면에 재생 중인지 여부 */
    public boolean isItemEffectAnimating(long nowMs) {
        flushMeteorChemistry(nowMs, false);
        return nowMs < itemEffectUntilMs || pendingMeteorChemistry;
    }

    /** 현재 진행 중인 메테오 비산 연출 파편 목록 반환 (끝난 항목은 자동 정리) */
    public List<MeteorFragment> getActiveMeteorFragments(long nowMs) {
        flushMeteorChemistry(nowMs, false);
        meteorFragments.removeIf(f -> nowMs - f.startMs() >= METEOR_SCATTER_DURATION_MS);
        return List.copyOf(meteorFragments);
    }

    /** 현재 진행 중인 메테오 5x5 충격파 연출 목록 반환 (끝난 항목은 자동 정리) */
    public List<MeteorImpact> getActiveMeteorImpacts(long nowMs) {
        meteorImpacts.removeIf(m -> nowMs - m.startMs() >= METEOR_IMPACT_DURATION_MS);
        return List.copyOf(meteorImpacts);
    }

    /** 현재 진행 중인 수소폭탄 폭발 연출 목록 반환 (끝난 항목은 자동 정리) */
    public List<ExplosionEffect> getActiveExplosions(long nowMs) {
        flushMeteorChemistry(nowMs, false);
        explosions.removeIf(e -> nowMs - e.startMs() >= EXPLOSION_DURATION_MS);
        return List.copyOf(explosions);
    }

    /** 물 블록이나 아이템 연출/화면 흔들림이 있어 화면을 계속 갱신해야 하는지 여부 */
    public boolean hasActiveVisualEffects() {
        long now = System.currentTimeMillis();
        flushMeteorChemistry(now, false);
        meteorFragments.removeIf(f -> now - f.startMs() >= METEOR_SCATTER_DURATION_MS);
        meteorImpacts.removeIf(m -> now - m.startMs() >= METEOR_IMPACT_DURATION_MS);
        explosions.removeIf(e -> now - e.startMs() >= EXPLOSION_DURATION_MS);
        return !meteorFragments.isEmpty() || !meteorImpacts.isEmpty() || !explosions.isEmpty()
                || pendingMeteorChemistry || shakeStartMs > 0L
                || now < itemEffectUntilMs || board.hasWater();
    }

    // ----- 상태 조회 및 유틸 -----

    public Item getCurrentItem() {
        return currentItem;
    }

    public List<Cell> getCurrentItemCells() {
        if (current == null) {
            return List.of();
        }
        return getItemCells(current);
    }

    /** 현재 떨어지는 블록의 특정 셀에 표시할 아이템을 반환한다 (H2O 블록은 O 1칸 + H 2칸으로 분해 반환). */
    public Item getCurrentItemAt(Cell cell) {
        if (current == null || currentItem == null || cell == null) {
            return null;
        }
        List<Cell> cells = current.cells();
        for (int i = 0; i < currentItemIndices.size(); i++) {
            int idx = currentItemIndices.get(i);
            if (idx >= 0 && idx < cells.size() && cells.get(idx).equals(cell)) {
                return itemAtSlot(currentItem, i);
            }
        }
        return null;
    }

    /** 아이템 블록의 i번째 아이템 슬롯에 표시/주입할 원소(아이템)를 반환한다. */
    public static Item itemAtSlot(Item blockItem, int slotIndex) {
        if (blockItem == Item.H2O) {
            return slotIndex == 0 ? Item.O : Item.H;
        }
        return blockItem;
    }

    @Override
    public Item getNextItemType() {
        return pendingItem;
    }

    @Override
    public Item getHeldItemType() {
        return heldItem;
    }

    /** 홀드 칸 블럭에서 아이템 표시가 붙을 셀 인덱스 목록 */
    public List<Integer> getHeldItemIndices() {
        return heldItemIndices;
    }

    /** NEXT 미리보기 블록에서 아이템 표시가 붙을 셀 인덱스 목록 */
    public List<Integer> getNextItemIndices() {
        return pendingItemIndices;
    }

    /** 테스트용: 난수 시드 고정 및 다음 아이템 지정 */
    void setRandomSeed(long seed) {
        random.setSeed(seed);
    }

    void forceNextItem(Item item) {
        queuePendingItem(item);
    }

    private List<Cell> getItemCells(Block block) {
        List<Cell> cells = block.cells();
        List<Cell> selected = new ArrayList<>();
        for (int index : currentItemIndices) {
            if (index >= 0 && index < cells.size()) {
                selected.add(cells.get(index));
            }
        }
        return List.copyOf(selected);
    }

    private void inject(Block block, Item item) {
        int groupId = nextItemGroupId++;
        List<Cell> cells = block.cells();
        for (int i = 0; i < currentItemIndices.size(); i++) {
            int idx = currentItemIndices.get(i);
            if (idx >= 0 && idx < cells.size()) {
                Cell target = cells.get(idx);
                if (board.isInside(target)) {
                    board.setItem(target.row(), target.col(), itemAtSlot(item, i), groupId);
                }
            }
        }
    }

    private List<Integer> itemIndices(Block block, Item item) {
        if (item == Item.H2O) {
            return waterItemIndices(block.type());
        }
        return itemIndicesForSize(block.cells().size(), item);
    }

    private List<Integer> itemIndicesForTetromino(Tetromino type, Item item) {
        if (item == Item.H2O) {
            return waterItemIndices(type);
        }
        int size = (type == null) ? Tetromino.CELL_COUNT : type.cells(0).size();
        return itemIndicesForSize(size, item);
    }

    /**
     * 물(H2O) 아이템 테트로미노에서 모든 회전 상태에서 8방향으로 이어져 있는 3칸을 고르고,
     * [O 인덱스, H1 인덱스, H2 인덱스] 순서로 반환한다.
     */
    private List<Integer> waterItemIndices(Tetromino type) {
        List<List<Integer>> validTriples = new ArrayList<>();
        int size = (type == null) ? Tetromino.CELL_COUNT : type.cells(0).size();
        for (int omit = 0; omit < size; omit++) {
            List<Integer> triple = new ArrayList<>();
            for (int i = 0; i < size; i++) {
                if (i != omit) {
                    triple.add(i);
                }
            }
            if (type == null || isConnectedInAllRotations(type, triple)) {
                validTriples.add(triple);
            }
        }
        List<Integer> chosen = new ArrayList<>(validTriples.isEmpty()
                ? List.of(0, 1, 2)
                : validTriples.get(random.nextInt(validTriples.size())));
        Collections.shuffle(chosen, random);
        return List.copyOf(chosen);
    }

    private boolean isConnectedInAllRotations(Tetromino type, List<Integer> indices) {
        for (int rot = 0; rot < Tetromino.ROTATION_COUNT; rot++) {
            List<Cell> cells = type.cells(rot);
            Cell a = cells.get(indices.get(0));
            Cell b = cells.get(indices.get(1));
            Cell c = cells.get(indices.get(2));
            boolean ab = isEightAdjacent(a, b);
            boolean bc = isEightAdjacent(b, c);
            boolean ac = isEightAdjacent(a, c);
            int edges = (ab ? 1 : 0) + (bc ? 1 : 0) + (ac ? 1 : 0);
            if (edges < 2) {
                return false;
            }
        }
        return true;
    }

    private static boolean isEightAdjacent(Cell a, Cell b) {
        int dr = Math.abs(a.row() - b.row());
        int dc = Math.abs(a.col() - b.col());
        return (dr > 0 || dc > 0) && dr <= 1 && dc <= 1;
    }

    private List<Integer> itemIndicesForSize(int size, Item item) {
        List<Integer> selected = new ArrayList<>();
        selected.add(random.nextInt(size));
        if (item == Item.W) {
            selected.clear();
            for (int index = 0; index < size; index++) {
                selected.add(index);
            }
        } else if (item == Item.H || item == Item.O) {
            for (int index = 0; index < size; index++) {
                if (!selected.contains(index) && random.nextDouble() < 0.15) {
                    selected.add(index);
                }
            }
        }
        return List.copyOf(selected);
    }

    private Item randomItem() {
        Item[] values = Item.values();
        return values[random.nextInt(values.length)];
    }

    private void queuePendingItem(Item item) {
        pendingItem = item;
        if (item == null || item == Item.M || item == Item.W || next == null) {
            pendingItemIndices = List.of();
        } else {
            pendingItemIndices = itemIndicesForTetromino(next, item);
        }
    }

    private void scheduleNextPreviewItem() {
        if (pendingItem != null) {
            return;
        }
        if (bugMode) {
            if (locksSinceItem >= 4) {
                queuePendingItem(randomItem());
                locksSinceItem = 0;
            }
        } else if (getLines() / 10 > linesAtLastItem / 10) {
            queuePendingItem(randomItem());
            linesAtLastItem = getLines();
        }
    }
}
