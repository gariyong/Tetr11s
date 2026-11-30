package com.tetr11s.game;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.tetr11s.game.battle.AttackCalculator;
import com.tetr11s.game.battle.GarbageLine;
import com.tetr11s.game.battle.GarbageQueue;
import com.tetr11s.game.item.Item;
import com.tetr11s.game.tetromino.Block;
import com.tetr11s.game.tetromino.Cell;
import com.tetr11s.game.tetromino.RouletteWheelGenerator;
import com.tetr11s.game.tetromino.Tetromino;
import com.tetr11s.game.tetromino.WallKick;

/**
 * 테트리스 한 판의 규칙을 담당
 * 이동, 회전(SRS 벽 킥), 한 칸 낙하, 하드 드롭, 고정, 다음 블럭 생성, 게임오버 판정을 함
 *
 * 대전 모드 (1인 게임에서는 아무 영향 없음):
 * - 2줄 이상 지우면 setOnAttack()으로 등록한 곳에 공격 줄을 보낸다
 * - receiveGarbage()로 받은 공격 줄은 대기열에 있다가, 블럭을 처리한 뒤 다음 블럭이 생성되기 전에 보드 아래에 추가된다
 * - 공격 줄 때문에 블럭이 보드 맨 위를 넘으면 게임오버 (top out)
 */
public class GameManager {

    protected final boolean mode;
    protected final Board board;
    protected final Supplier<Tetromino> nextType;
    protected final Difficulty difficulty;
    protected final ScoreManager score;

    protected Block current;
    protected Tetromino next;
    protected boolean gameOver;
    protected boolean paused;
    // 홀드 칸에 넣어 둔 블럭 (비어 있으면 null)
    protected Tetromino held;
    // 지금 블럭으로 이미 홀드했는지 (블럭 하나당 한 번만 홀드할 수 있다)
    protected boolean holdUsed;
    // 지금 지우는 중인 줄 (비어 있으면 줄 삭제 중이 아님)
    protected List<Integer> clearingRows = List.of();
    // T스핀 판정용: 지금 블럭의 마지막 동작이 회전이었는가, 그때 쓴 벽 킥 순번 (0 = 제자리 회전)
    protected boolean lastActionRotation;
    protected int lastKickIndex;

    // ----- 대전 -----
    // 상대에게 받아서 아직 보드에 넣지 않은 공격 줄
    protected final GarbageQueue incomingGarbage;
    // 공격 줄을 보낼 곳 (1인 게임에서는 아무것도 하지 않음)
    private Consumer<List<GarbageLine>> onAttack = lines -> { };
    // 이번 고정에서 모은 공격 줄과 지운 줄 수 (줄 삭제 아이템 + 꽉 찬 줄을 합쳐서 판단)
    private final List<GarbageLine> pendingAttack = new ArrayList<>();
    private int clearedThisLock;
    // 마지막에 고정한 블럭의 칸 (줄이 지워지면 함께 내려간 위치로 갱신)
    private List<Cell> lockedCells = List.of();

    // 기본 게임: Normal 난이도
    public GameManager() {
        this(Difficulty.DEFAULT);
    }

    /**
     * 난이도에 맞춘 게임: 10x22 보드(버퍼 행 2개 포함), 룰렛 휠 블럭 생성
     * 난이도가 정하는 것: I 블럭 가중치(블럭 생성), 레벨이 오를 때 빨라지는 정도(ScoreManager)
     */
    public GameManager(Difficulty difficulty) {
        this(new Board(),
                new RouletteWheelGenerator(RouletteWheelGenerator.weightsWithI(difficulty.iBlockWeight())),
                difficulty, false);
    }

    /**
     * @param board    블럭이 쌓일 보드
     * @param nextType 다음 블럭 종류를 하나씩 꺼내 주는 함수 (게임에서는 RouletteWheelGenerator, 테스트에서는 정해진 순서)
     */
    public GameManager(Board board, Supplier<Tetromino> nextType) {
        this(board, nextType, Difficulty.DEFAULT);
    }

    public GameManager(Board board, Supplier<Tetromino> nextType, Difficulty difficulty) {
        this(board, nextType, difficulty, false);
    }

    protected GameManager(Board board, Supplier<Tetromino> nextType, Difficulty difficulty, boolean itemMode) {
        this.board = board;
        this.nextType = nextType;
        this.difficulty = difficulty;
        this.mode = itemMode;
        this.score = new ScoreManager(difficulty, itemMode);
        this.incomingGarbage = new GarbageQueue(board.width());
    }

    // 새 게임 시작: 보드를 비우고 첫 블럭을 생성
    public void start() {
        board.clear();
        score.reset();
        gameOver = false;
        paused = false;
        clearingRows = List.of();
        incomingGarbage.reset();
        pendingAttack.clear();
        clearedThisLock = 0;
        lockedCells = List.of();
        held = null;
        holdUsed = false;
        lastActionRotation = false;
        lastKickIndex = 0;
        next = nextType.get();
        spawnNext();
    }

    // ----- 조작 -----

    public boolean moveLeft() {
        return tryMove(0, -1);
    }

    public boolean moveRight() {
        return tryMove(0, 1);
    }

    /** 한 칸 아래로. 막혀 있으면 아무 일도 하지 않는다 (고정은 tick이 담당). */
    public boolean softDrop() {
        if(tryMove(1, 0)){
            score.addDrop(1);

            return true;
        }

        return false;
    }

    /** 시계 방향으로 90도 회전. 막혀 있으면 SRS 벽 킥을 차례로 시도한다. */
    public boolean rotateClockwise() {
        if (!canAct()) {
            return false;
        }

        Block rotated = current.rotate();
        List<Cell> kicks = WallKick.offsets(current.type(), current.rotation());
        for (int i = 0; i < kicks.size(); i++) {
            Cell kick = kicks.get(i);
            Block candidate = rotated.move(kick.row(), kick.col());
            if (board.canPlace(candidate)) {
                current = candidate;
                lastActionRotation = true;
                lastKickIndex = i;
                return true;
            }
        }
        return false;
    }

    /**
     * 지금 블럭을 홀드 칸에 넣는다.
     * 홀드 칸이 비어 있으면 다음 블럭을 꺼내고, 차 있으면 홀드 칸의 블럭과 맞바꾼다.
     * 꺼낸 블럭은 생성 위치에서 회전 0으로 다시 시작한다.
     * 블럭 하나당 한 번만 쓸 수 있고, 블럭이 고정되면 다시 쓸 수 있다.
     * 블럭을 고정하는 게 아니므로 점수도 없고, 받은 공격 줄도 이때는 들어오지 않는다.
     *
     * @return 홀드했으면 true
     */
    public boolean hold() {
        if (!canHold()) {
            return false;
        }
        Tetromino fromHold = held;
        held = current.type();
        lastActionRotation = false;
        if (fromHold == null) {
            spawnNext();
        } else {
            spawnFromHold(fromHold);
        }
        holdUsed = true;
        return true;
    }

    /** 지금 홀드할 수 있는가 (이번 블럭에서 아직 홀드하지 않았고, 조작할 수 있는 상태) */
    public boolean canHold() {
        return canAct() && current != null && !holdUsed;
    }

    /**
     * 바닥까지 한 번에 떨어뜨리고 고정한다.
     *
     * @return 떨어진 칸 수 (게임오버 상태면 0)
     */
    public int hardDrop() {
        if (!canAct()) {
            return 0;
        }
        int distance = 0;
        while (tryMove(1, 0)) {
            distance++;
        }

        score.addHardDrop(distance);
        lockAndSpawn();
        return distance;
    }

    /**
     * 시간이 한 칸만큼 흘렀을 때 호출한다 (자동 낙하).
     * 내려갈 수 있으면 한 칸 내리고, 막혀 있으면 고정 후 다음 블럭을 생성한다.
     *
     * @return 한 칸 내려갔으면 true, 고정됐으면 false
     */
    public boolean tick() {
        if (!canAct()) {
            return false;
        }
        if (tryMove(1, 0)) {
            score.addDrop(1);
            return true;
        }
        
        lockAndSpawn();
        return false;
    }

    /**
     * 줄 삭제 연출이 끝났을 때 호출한다.
     * 꽉 찬 줄을 실제로 지우고 다음 블럭을 생성한다.
     * 줄 삭제 중이 아니면 아무 일도 하지 않는다.
     */
    public void finishLineClear() {
        if (!isClearing()) {
            return;
        }
        board.clearRows(clearingRows);
        clearingRows = List.of();
        if (handlePostLineClear()) {
            return;
        }
        addGarbageThenSpawn();
    }

    /** 줄 삭제 직후 연쇄 아이템 반응 등으로 다시 지울 줄이 생겼으면 true를 반환한다. */
    protected boolean handlePostLineClear() {
        return false;
    }

    // 일시정지 ↔ 재개. 게임오버 상태에서는 아무 일도 하지 않는다.
    public void togglePause() {
        if (gameOver) {
            return;
        }
        paused = !paused;
    }

    // ----- 대전 -----

    /**
     * 공격 줄을 보낼 곳을 정한다. 2줄 이상 지울 때마다 호출된다.
     * 대전에서는 상대의 receiveGarbage로 연결한다.
     */
    public void setOnAttack(Consumer<List<GarbageLine>> onAttack) {
        this.onAttack = Objects.requireNonNull(onAttack, "onAttack");
    }

    /**
     * 상대가 보낸 공격 줄을 받는다. 바로 보드에 넣지 않고 대기열에 쌓는다.
     *
     * @return 실제로 대기열에 들어간 줄 수 (10줄 제한으로 무시되거나 잘린 줄은 빠짐)
     */
    public int receiveGarbage(List<GarbageLine> lines) {
        return incomingGarbage.receiveAttack(lines);
    }

    /** 받아서 대기 중인 공격 줄 (화면의 "넘어간 블럭 표시 부분"용, 위에서 아래 순서) */
    public List<GarbageLine> getIncomingGarbage() {
        return incomingGarbage.lines();
    }

    // ----- 상태 조회 (화면, 테스트용) -----

    public Board getBoard() {
        return board;
    }

    public Block getCurrent() {
        return current;
    }

    public Tetromino getNext() {
        return next;
    }

    /** 홀드 칸의 블럭 (비어 있으면 null) */
    public Tetromino getHeld() {
        return held;
    }

    /** 지금 블럭으로 이미 홀드했는가 (화면에서 홀드 칸을 흐리게 그릴 때 쓴다) */
    public boolean isHoldUsed() {
        return holdUsed;
    }

    /** 홀드 칸 블럭에 붙은 아이템 (일반 게임은 항상 null) */
    public Item getHeldItemType() {
        return null;
    }

    public Item getNextItemType() {
        return null;
    }

    public boolean isGameOver() {
        return gameOver;
    }

    public boolean isPaused() {
        return paused;
    }

    // 꽉 찬 줄을 보여 주는 중이라 아직 지우지 않은 상태인가
    public boolean isClearing() {
        return !clearingRows.isEmpty();
    }

    // 지우는 중인 줄의 행 번호 (위에서 아래 순서, 보드 기준 = 버퍼 행 포함)
    public List<Integer> getClearingRows() {
        return clearingRows;
    }

    public int getScore(){
        return score.score();
    }

    public Difficulty getDifficulty(){
        return difficulty;
    }

    public int getLevel(){
        return score.level();
    }

    public int getLines(){
        return score.lines();
    }

    /** 마지막으로 블럭을 고정했을 때의 점수 내역 (T스핀, 콤보, B2B 등 화면 알림용) */
    public ClearResult getLastClear() {
        return score.lastClear();
    }

    /** 지금 이어지고 있는 콤보 수 (콤보가 없으면 0) */
    public int getCombo() {
        return score.combo();
    }

    // 현재 레벨의 자동 낙하 속도
    public long getDropIntervalMillis(){
        return score.dropIntervalMillis();
    }

    // 현재 블럭이 떨어질 위치 (고스트 블럭). 현재 블럭이 없으면(줄 삭제 중, 게임오버) null
    public Block getGhost() {
        if (current == null) {
            return null;
        }
        Block ghost = current;
        while (board.canPlace(ghost.move(1, 0))) {
            ghost = ghost.move(1, 0);
        }
        return ghost;
    }

    // ----- 내부 처리 -----

    // 게임오버도 일시정지도 아닐 때만 조작할 수 있다.
    protected boolean canAct() {
        return !gameOver && !paused && !isClearing();
    }

    protected boolean tryMove(int dRow, int dCol) {
        if (!canAct()) {
            return false;
        }

        Block candidate = current.move(dRow, dCol);
        if (board.canPlace(candidate)) {
            current = candidate;
            lastActionRotation = false;   // 회전 뒤에 움직이면 T스핀이 아니다
            return true;
        }

        return false;
    }

    protected void lockAndSpawn() {
        TSpin tSpin = detectTSpin(current);   // 고정하기 전에 주변 칸을 본다
        lastActionRotation = false;
        board.lock(current);
        startAttackRecord(current);
        onBlockLocked(current);

        // 락 아웃: 블럭 전체가 보이지 않는 버퍼 영역에 고정되면 게임오버
        boolean allInBuffer = current.cells().stream()
                .allMatch(c -> c.row() < Board.BUFFER_ROWS);
        if (allInBuffer) {
            gameOver = true;
            return;
        }

        //아이템으로 지울 때도 호환 되도록 꽉찬 줄이 아니라 지울 줄로 바꿈
        List<Integer> toClear = collectRowsToClear(current);
        if (shouldSendAttackOnLock(current)) {
            recordClearedRows(toClear);   // 지우기 전에 공격 줄 모양을 기록
            sendAttack();
        }
        // 줄을 안 지웠어도 점수 계산을 거쳐야 콤보가 끊기고, 줄 없는 T스핀 점수도 들어온다.
        score.addLock(toClear.size(), tSpin, !toClear.isEmpty() && isPerfectClearAfter(toClear));
        if (toClear.isEmpty()) {
            addGarbageThenSpawn();
            return;
        }

        // 지울 줄이 있으면 바로 지우지 않고 '줄 삭제 중' 상태로 멈춘다.
        // 점수는 지금 올리고, 실제 삭제와 다음 블럭 생성은 finishLineClear()에서 한다.
        clearingRows = toClear;
        current = null;   // 방금 블럭은 보드에 고정됐으니 따로 그리지 않는다
    }

    /**
     * T스핀 판정 (3코너 규칙). 블럭을 고정하기 직전에 호출한다.
     * T 블럭이고 마지막 동작이 회전이며, 중심 주변 네 모서리 중 3곳 이상이 막혀 있으면 T스핀이다.
     * T가 향한 쪽 모서리 2곳이 모두 막혀 있거나 마지막 킥(1×2 이동)으로 회전했으면 FULL, 아니면 MINI.
     */
    protected TSpin detectTSpin(Block block) {
        if (block == null || block.type() != Tetromino.T || !block.shape().isEmpty() || !lastActionRotation) {
            return TSpin.NONE;
        }
        // 3×3 상자 안의 모서리: 왼쪽 위, 오른쪽 위, 오른쪽 아래, 왼쪽 아래 (시계 방향)
        int[][] corners = {{0, 0}, {0, 2}, {2, 2}, {2, 0}};
        boolean[] blocked = new boolean[4];
        int count = 0;
        for (int i = 0; i < 4; i++) {
            Cell cell = new Cell(block.row() + corners[i][0], block.col() + corners[i][1]);
            blocked[i] = !board.isInside(cell) || board.get(cell.row(), cell.col()) != null;
            if (blocked[i]) {
                count++;
            }
        }
        if (count < 3) {
            return TSpin.NONE;
        }
        // T가 향한 쪽 모서리: 회전 0(위) → 0,1 / 90(오른쪽) → 1,2 / 180(아래) → 2,3 / 270(왼쪽) → 3,0
        int r = block.rotation();
        boolean frontBlocked = blocked[r] && blocked[(r + 1) % 4];
        boolean lastKick = lastKickIndex == WallKick.offsets(Tetromino.T, 0).size() - 1;
        return frontBlocked || lastKick ? TSpin.FULL : TSpin.MINI;
    }

    /** rows 줄을 지우고 나면 보드에 남는 칸이 하나도 없는가 (퍼펙트 클리어) */
    protected boolean isPerfectClearAfter(List<Integer> rows) {
        for (int r = 0; r < board.height(); r++) {
            if (rows.contains(r)) {
                continue;
            }
            for (int c = 0; c < board.width(); c++) {
                if (board.get(r, c) != null) {
                    return false;
                }
            }
        }
        return true;
    }

    /** 꽉 찬 줄과 서브클래스가 추가로 지울 줄(예: L 아이템)을 위→아래 순서로 중복 없이 합친다. */
    private List<Integer> collectRowsToClear(Block locked) {
        List<Integer> merged = new ArrayList<>(board.fullRows());
        for (int row : extraRowsToClear(locked)) {
            if (row >= 0 && row < board.height() && !merged.contains(row)) {
                merged.add(row);
            }
        }
        merged.sort(Integer::compareTo);
        return List.copyOf(merged);
    }
    
    /** 서브클래스가 꽉 차지 않아도 함께 지울 줄이 있으면 반환한다 (예: 줄 삭제 아이템 L). */
    protected List<Integer> extraRowsToClear(Block locked) {
        return List.of();
    }

    /** 이번 고정으로 지워진 줄을 상대에게 공격으로 보낼지 여부 (무게추 W는 공격하지 않는다). */
    protected boolean shouldSendAttackOnLock(Block locked) {
        return true;
    }

    /**
     * 줄을 지우기 "전에" 호출해서 상대에게 보낼 공격 줄 모양을 기록한다.
     * 줄 삭제 아이템처럼 꽉 차지 않은 줄을 지우는 서브클래스도 지우기 전에 이 메서드를 호출한다.
     *
     * @param rows 지울 줄의 행 번호 (위에서 아래 순서)
     */
    protected void recordClearedRows(List<Integer> rows) {
        if (rows.isEmpty()) {
            return;
        }
        pendingAttack.addAll(attackLinesFor(rows));
        clearedThisLock += rows.size();
        lockedCells = cellsAfterClearing(lockedCells, rows);
    }

    /** 지울 줄을 상대에게 보낼 공격 줄 모양으로 변환한다. */
    protected List<GarbageLine> attackLinesFor(List<Integer> rows) {
        return AttackCalculator.linesOf(board, rows, lockedCells);
    }

    protected List<Cell> getLockedCells() {
        return lockedCells;
    }

    protected boolean isLockedCell(int row, int col) {
        return lockedCells.contains(new Cell(row, col));
    }

    // 블럭을 고정하면 이번 고정의 공격 기록을 새로 시작한다
    private void startAttackRecord(Block locked) {
        startAttackRecord(locked.cells());
    }

    protected void startAttackRecord(List<Cell> cells) {
        pendingAttack.clear();
        clearedThisLock = 0;
        lockedCells = List.copyOf(cells);
    }

    /**
     * 이번 고정에서 추가로 채워진 칸(예: 물 블록)을 공격 줄 구멍 대상(lockedCells)에 합친다.
     * 물로 완성된 줄이 상대에게 꽉 찬 공격 줄로 전송되지 않도록 한다.
     */
    protected void addAttackExcludedCells(List<Cell> extraCells) {
        if (extraCells == null || extraCells.isEmpty()) {
            return;
        }
        List<Cell> merged = new ArrayList<>(lockedCells.size() + extraCells.size());
        merged.addAll(lockedCells);
        for (Cell c : extraCells) {
            if (!merged.contains(c)) {
                merged.add(c);
            }
        }
        lockedCells = List.copyOf(merged);
    }

    // 이번 고정에서 모두 합쳐 2줄 이상 지웠으면 공격 줄을 보낸다
    protected void sendAttack() {
        if (clearedThisLock >= AttackCalculator.MIN_LINES_FOR_ATTACK && !pendingAttack.isEmpty()) {
            onAttack.accept(List.copyOf(pendingAttack));
        }
        pendingAttack.clear();
        clearedThisLock = 0;
    }

    /**
     * 받은 공격 줄을 보드 아래에 넣고 다음 블럭을 생성한다.
     * 블럭을 처리한 뒤 다음 블럭이 생성되기 전에 반드시 이 메서드를 거친다.
     */
    protected void addGarbageThenSpawn() {
        boolean toppedOut = board.addGarbageLine(incomingGarbage.takeAll());
        if (toppedOut) {
            gameOver = true;
            current = null;
            return;
        }
        holdUsed = false;   // 블럭을 고정했으니 새 블럭에서 다시 홀드할 수 있다
        spawnNext();
    }

    /** rows 줄이 지워진 뒤 cells가 옮겨 갈 위치. 지워진 줄의 칸은 빠지고, 그 아래에서 지워진 줄 수만큼 내려간다. */
    static List<Cell> cellsAfterClearing(List<Cell> cells, List<Integer> rows) {
        List<Cell> moved = new ArrayList<>();
        for (Cell c : cells) {
            if (rows.contains(c.row())) {
                continue;
            }
            int below = 0;
            for (int row : rows) {
                if (row > c.row()) {
                    below++;
                }
            }
            moved.add(new Cell(c.row() + below, c.col()));
        }
        return List.copyOf(moved);
    }

    protected void onBlockLocked(Block locked) {
    }

    /** 홀드 칸에서 꺼낸 블럭을 생성 위치에 놓는다. 자리가 막혀 있으면 게임오버 (블럭 아웃) */
    protected void spawnFromHold(Tetromino type) {
        current = Block.spawn(type, board.width());
        if (!board.canPlace(current)) {
            gameOver = true;
        }
    }

    protected void spawnNext() {
        current = Block.spawn(next, board.width());
        next = nextType.get();

        // 블럭 아웃: 생성 위치가 이미 막혀 있으면 게임오버
        if (!board.canPlace(current)) {
            gameOver = true;
        }
    }
}