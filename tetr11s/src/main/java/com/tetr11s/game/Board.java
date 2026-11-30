package com.tetr11s.game;

import java.util.ArrayList;
import java.util.List;

import com.tetr11s.game.tetromino.Block;
import com.tetr11s.game.tetromino.Cell;
import com.tetr11s.game.tetromino.Tetromino;
import com.tetr11s.game.battle.GarbageLine;
import com.tetr11s.game.item.Item;

/**
 * 블럭이 쌓이는 격자.
 *
 * 좌표는 Cell과 같은 (row, col)이고 0행이 맨 위다.
 * 위쪽 BUFFER_ROWS줄은 블럭이 생성되는 숨겨진 영역이라 화면에 그리지 않는다.
 * 각 칸에는 그 칸을 채운 블럭 종류를 저장하고, 빈 칸은 null이다.
 *
 * 화면, 타이머, 점수는 모른다. 놓을 수 있는지 검사, 고정, 줄 삭제만 한다.
 */
public class Board{
    public static final int WIDTH = 10;
    public static final int VISIBLE_HEIGHT = 20;
    public static final int BUFFER_ROWS = 2;
    public static final int HEIGHT = VISIBLE_HEIGHT + BUFFER_ROWS;
    // todo: 가비지 플레이스홀더 지금 I임
    public static final Tetromino GARBAGE_PLACEHOLDER = Tetromino.I;

    private final int width;
    private final int height;
    private final Tetromino[][] grid;
    private final Item[][] items;
    private final int[][] itemGroup;
    private final boolean[][] garbage;
    private final boolean[][] water;
    private final long[][] waterStartMs;

    // 기본 보드(너비 10, 보이는 20줄 + 버퍼 2줄)
    public Board(){
        this(WIDTH, HEIGHT);
    }

    public Board(int width, int height){
        if(width <= 0 || height <= 0){
            throw new IllegalArgumentException("보드 크기는 1 이상이어야 함: " + width + "x" + height);
        }

        this.width = width;
        this.height = height;
        this.grid = new Tetromino[height][width];
        this.items = new Item[height][width];
        this.itemGroup = new int[height][width];
        this.garbage = new boolean[height][width];
        this.water = new boolean[height][width];
        this.waterStartMs = new long[height][width];
    }

    // 보드의 너비와 높이 반환
    public int width(){
        return width;
    }

    public int height(){
        return height;
    }

    /**
     * ④ 공격 줄을 보드 맨 아래에 추가하고, 기존 블럭은 그만큼 위로 민다.
     * lines의 순서는 위에서 아래: 마지막 줄이 보드의 맨 아래 줄이 된다.
     *
     * @return 밀린 블럭이 보드 맨 위를 넘어가 사라졌으면 true (top out)
     */
    public boolean addGarbageLine(List<GarbageLine> lines){
        // lines가 비어있으면 아무것도 하지 않는다
        if(lines.isEmpty()){
            return false;
        }

        for(GarbageLine line : lines){
            if(line.width() != width){
                throw new IllegalArgumentException(
                    "공격 줄 너비가 보드와 다름: 보드 " + width + ", 줄 " + line.width());
            }
        }

        int n = lines.size();
        if(n > height){
            throw new IllegalArgumentException(
                "공격 줄이 보드 높이보다 많음: " + n
            );
        }

        // top out 판정: 맨 위 n줄은 밀려서 보드 밖으로 나간다.
        // 거기에 블럭이 하나라도 있으면 사라지는 것이므로 top out
        boolean toppedOut = false;
        for(int row = 0; row < n; row++){
            if(!isRowEmpty(row)){
                toppedOut = true;
                break;
            }
        }

        // 기존 줄을 n칸 위로 올린다 (위에서부터 내려가며 복사)
        // row행 자리에 row+n행을 가져온다
        for(int row = 0; row < height - n; row++){
            moveRow(row, row + n);
        }

        // n줄을 공격 줄로 새로 채운다
        for(int i = 0; i < n; i++){
            int row = height - n + i;
            GarbageLine line = lines.get(i);

            resetRow(row);

            for (int col = 0; col < width; col++) {
                if (line.isFilled(col)) {
                    grid[row][col] = GARBAGE_PLACEHOLDER;   // "차 있음" 표시
                    garbage[row][col] = true;               // 공격 줄 칸 표시
                }
            }
        }    
        
        return toppedOut;
    }

    // 줄에 블럭이 하나도 없으면 true (isRowFull의 반대)
    private boolean isRowEmpty(int row) {
        for (Tetromino t : grid[row]) {
            if (t != null) {
                return false;
            }
        }
        return true;
    }

    // 공격 줄인지 확인
    public boolean isGarbage(int row, int col){
        checkInside(row, col);

        return garbage[row][col];
    }

    // 칸이 보드 범위 안에 있는가
    public boolean isInside(Cell cell){
        return cell.row() >= 0 && cell.row() < height && cell.col() >= 0 && cell.col() < width;
    }

    // 보드 밖의 칸이면 예외
    private void checkInside(int row, int col){
        if(!isInside(new Cell(row, col))){
            throw new IllegalArgumentException("보드 밖의 칸: (" + row + ", " + col + ")");
        }
    }

    // 해당 칸의 블럭 종류, 빈칸이면 null
    public Tetromino get(int row, int col){
        checkInside(row, col);

        return grid[row][col];
    }

    public Item getItem(int row, int col) {
        checkInside(row, col);
        return grid[row][col] == null ? null : items[row][col];
    }

    public void setItem(int row, int col, Item item) {
        setItem(row, col, item, 0);
    }

    public void setItem(int row, int col, Item item, int groupId) {
        checkInside(row, col);
        if (item == null || grid[row][col] == null) {
            items[row][col] = null;
            itemGroup[row][col] = 0;
            return;
        }
        items[row][col] = item;
        itemGroup[row][col] = groupId;
    }

    public int getItemGroup(int row, int col) {
        checkInside(row, col);
        return (grid[row][col] == null || items[row][col] == null) ? 0 : itemGroup[row][col];
    }

    public void fillCell(int row, int col, Tetromino type, Item item) {
        if (type == null || !isInside(new Cell(row, col)) || grid[row][col] != null) {
            return;
        }
        grid[row][col] = type;
        items[row][col] = item;
        itemGroup[row][col] = 0;
        garbage[row][col] = false;
        water[row][col] = false;
        waterStartMs[row][col] = 0L;
    }

    /** 물 블록으로 칸을 채운다. startAtMs는 화면에서 차오르기 시작할 시각(System.currentTimeMillis 기준). */
    public void fillWaterCell(int row, int col, Tetromino type, long startAtMs) {
        if (type == null || !isInside(new Cell(row, col)) || grid[row][col] != null) {
            return;
        }
        grid[row][col] = type;
        items[row][col] = null;
        itemGroup[row][col] = 0;
        garbage[row][col] = false;
        water[row][col] = true;
        waterStartMs[row][col] = startAtMs;
    }

    /** 모든 셀 메타데이터(아이템·그룹·공격줄·물 상태)를 함께 채운다 (메테오 비산·칸 이동용). */
    void fillCellWithMeta(int row, int col, Tetromino type, Item item, int groupId,
                          boolean isGarbage, boolean isWater, long waterStart) {
        if (type == null || !isInside(new Cell(row, col)) || grid[row][col] != null) {
            return;
        }
        grid[row][col] = type;
        items[row][col] = item;
        itemGroup[row][col] = item == null ? 0 : groupId;
        garbage[row][col] = isGarbage;
        water[row][col] = isWater;
        waterStartMs[row][col] = isWater ? waterStart : 0L;
    }

    public boolean isWater(int row, int col) {
        checkInside(row, col);
        return water[row][col];
    }

    public long getWaterStartMs(int row, int col) {
        checkInside(row, col);
        return waterStartMs[row][col];
    }

    public boolean hasWater() {
        for (int r = 0; r < height; r++) {
            for (int c = 0; c < width; c++) {
                if (water[r][c]) {
                    return true;
                }
            }
        }
        return false;
    }

    public void moveItem(int fromRow, int fromCol, int toRow, int toCol) {
        if (!isInside(new Cell(fromRow, fromCol)) || !isInside(new Cell(toRow, toCol))
                || grid[fromRow][fromCol] == null || grid[toRow][toCol] != null) {
            return;
        }
        Tetromino type = grid[fromRow][fromCol];
        Item item = items[fromRow][fromCol];
        int group = itemGroup[fromRow][fromCol];
        boolean isGarbage = garbage[fromRow][fromCol];
        boolean isWater = water[fromRow][fromCol];
        long waterStart = waterStartMs[fromRow][fromCol];
        clearCell(fromRow, fromCol);
        fillCellWithMeta(toRow, toCol, type, item, group, isGarbage, isWater, waterStart);
    }

    public void clearCell(int row, int col) {
        if (!isInside(new Cell(row, col))) {
            return;
        }
        grid[row][col] = null;
        items[row][col] = null;
        itemGroup[row][col] = 0;
        garbage[row][col] = false;
        water[row][col] = false;
        waterStartMs[row][col] = 0L;
    }

    // 블럭의 모든 칸이 보드 안에 있고 비어있으면 true
    public boolean canPlace(Block block){
        for(Cell c : block.cells()){
            if(!isInside(c) || grid[c.row()][c.col()] != null){
                return false;
            }
        }

        return true;
    }

    // 블럭을 보드에 고정(각 칸에 블럭 종류를 기록하고, 빈 칸에 남아 있을 수 있는 메타데이터를 초기화)
    public void lock(Block block){
        if (!canPlace(block)) {
            throw new IllegalStateException("놓을 수 없는 위치에 고정하려 함: " + block);
        }

        for(Cell c : block.cells()){
            int r = c.row();
            int col = c.col();
            grid[r][col] = block.type();
            items[r][col] = null;
            itemGroup[r][col] = 0;
            garbage[r][col] = false;
            water[r][col] = false;
            waterStartMs[r][col] = 0L;
        }
    }

    /**
     * 꽉 찬 줄의 행 번호를 위에서 아래 순서로 돌려준다. 보드는 바꾸지 않는다.
     * (줄 삭제 연출 동안 어느 줄을 반짝일지 알려 주는 용도)
     *
     * @return 꽉 찬 줄이 없으면 빈 리스트
     */
    public List<Integer> fullRows() {
        List<Integer> rows = new ArrayList<>();
        for (int row = 0; row < height; row++) {
            if (isRowFull(row)) {
                rows.add(row);
            }
        }
        return List.copyOf(rows);
    }

    /**
     * 꽉 찬 줄을 모두 지우고, 그 위의 줄들을 아래로 내린다.
     *
     * 아래에서 위로 읽으면서 꽉 차지 않은 줄만 아래쪽부터 다시 채운다.
     * 남은 위쪽 줄은 새 빈 줄로 채운다.
     *
     * @return 지운 줄 수 (0~4)
     */
    public int clearFullLines() {
        int write = height - 1;
        int cleared = 0;

        for (int read = height - 1; read >= 0; read--) {
            if (isRowFull(read)) {
                cleared++;
                continue;
            }

            moveRow(write, read);
            write--;
        }

        // 남은 위쪽 줄은 반드시 새 배열로 (같은 줄 배열을 두 곳이 공유하지 않도록)
        for (; write >= 0; write--) {
            resetRow(write);
        }

        return cleared;
    }

    public void clearRows(List<Integer> rows) {
        boolean[] removed = new boolean[height];
        for (int row : rows) {
            if (row >= 0 && row < height) {
                removed[row] = true;
            }
        }
        int write = height - 1;
        for (int read = height - 1; read >= 0; read--) {
            if (removed[read]) {
                continue;
            }
            moveRow(write, read);
            write--;
        }
        while (write >= 0) {
            resetRow(write);
            write--;
        }
    }

    // 보드 비우기
    public void clear() {
        for (int r = 0; r < height; r++) {
            resetRow(r);
        }
    }

    // from행의 내용(블럭, 아이템, 공격 줄, 물 표시)을 to행으로 옮긴다. from행은 따로 비우거나 덮어써야 한다
    private void moveRow(int to, int from) {
        grid[to] = grid[from];
        items[to] = items[from];
        itemGroup[to] = itemGroup[from];
        garbage[to] = garbage[from];
        water[to] = water[from];
        waterStartMs[to] = waterStartMs[from];
    }

    // row행을 새 빈 줄로 만든다 (다른 줄과 배열을 공유하지 않도록 항상 새로 만든다)
    private void resetRow(int row) {
        grid[row] = new Tetromino[width];
        items[row] = new Item[width];
        itemGroup[row] = new int[width];
        garbage[row] = new boolean[width];
        water[row] = new boolean[width];
        waterStartMs[row] = new long[width];
    }

    private boolean isRowFull(int row) {
        for (Tetromino t : grid[row]) {
            if (t == null) {
                return false;
            }
        }
        return true;
    }
}