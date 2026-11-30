package com.tetr11s.game.ai;

import com.tetr11s.game.Board;
import com.tetr11s.game.tetromino.Block;
import com.tetr11s.game.tetromino.Cell;

/**
 * AI가 수를 계산할 때 쓰는 판 복사본. 각 칸이 찼는지만 기억한다.
 *
 * Board.canPlace는 "판 안에 있고 빈 칸인가"만 보므로, 칸 정보만 베껴도 놓을 수 있는지 판정이 같다.
 * 아이템·물·공격 줄 표시 같은 상태는 가져오지 않는다. 블럭을 고정하면 새 복사본을 만들기 때문에
 * 아무리 많이 계산해도 실제 게임 판은 바뀌지 않는다.
 */
final class AiGrid {

    private final int width;
    private final int height;
    private final boolean[][] filled;   // [row][col], row 0이 맨 위(버퍼 행)

    // 넘겨받은 배열을 그대로 쓴다 (복사는 부르는 쪽이 책임진다)
    private AiGrid(boolean[][] filled) {
        this.height = filled.length;
        this.width = height == 0 ? 0 : filled[0].length;
        this.filled = filled;
    }

    /** 실제 보드에서 칸이 찼는지만 베낀다. */
    static AiGrid from(Board board) {
        boolean[][] cells = new boolean[board.height()][board.width()];
        for (int row = 0; row < board.height(); row++) {
            for (int col = 0; col < board.width(); col++) {
                cells[row][col] = board.get(row, col) != null;
            }
        }
        return new AiGrid(cells);
    }

    /** 테스트용: 배열을 복사해서 판을 만든다. 모든 줄의 너비가 같아야 한다. */
    static AiGrid copyOf(boolean[][] cells) {
        boolean[][] copy = new boolean[cells.length][];
        for (int row = 0; row < cells.length; row++) {
            if (cells[row].length != cells[0].length) {
                throw new IllegalArgumentException("모든 줄의 너비가 같아야 함");
            }
            copy[row] = cells[row].clone();
        }
        return new AiGrid(copy);
    }

    int width() {
        return width;
    }

    int height() {
        return height;
    }

    boolean isFilled(int row, int col) {
        return filled[row][col];
    }

    /** Board.canPlace와 같은 규칙: 블럭의 모든 칸이 판 안에 있고 비어 있어야 한다. */
    boolean canPlace(Block block) {
        for (Cell c : block.cells()) {
            if (c.row() < 0 || c.row() >= height || c.col() < 0 || c.col() >= width
                    || filled[c.row()][c.col()]) {
                return false;
            }
        }
        return true;
    }

    /** 바닥이나 다른 블럭에 닿을 때까지 떨어뜨린 위치 (하드드롭과 같다). */
    Block drop(Block block) {
        Block landed = block;
        while (canPlace(landed.move(1, 0))) {
            landed = landed.move(1, 0);
        }
        return landed;
    }

    /** 블럭을 고정하고 꽉 찬 줄을 지운 결과. 이 판은 그대로 둔다. */
    Locked lock(Block block) {
        boolean[][] next = new boolean[height][];
        for (int row = 0; row < height; row++) {
            next[row] = filled[row].clone();
        }
        for (Cell c : block.cells()) {
            next[c.row()][c.col()] = true;
        }

        // 아래 줄부터 보면서 꽉 찬 줄은 건너뛰고 나머지를 아래로 차곡차곡 내린다
        boolean[][] packed = new boolean[height][];
        int write = height - 1;
        int cleared = 0;
        for (int row = height - 1; row >= 0; row--) {
            if (isFull(next[row])) {
                cleared++;
            } else {
                packed[write--] = next[row];
            }
        }
        while (write >= 0) {
            packed[write--] = new boolean[width];
        }
        return new Locked(new AiGrid(packed), cleared);
    }

    /** 블럭을 고정한 뒤의 판과 그때 지워진 줄 수 */
    record Locked(AiGrid grid, int linesCleared) {
    }

    /** 열마다 쌓인 높이: 바닥에서 그 열의 가장 높은 칸까지 (빈 열은 0) */
    int[] columnHeights() {
        int[] heights = new int[width];
        for (int col = 0; col < width; col++) {
            for (int row = 0; row < height; row++) {
                if (filled[row][col]) {
                    heights[col] = height - row;
                    break;
                }
            }
        }
        return heights;
    }

    /** 모든 열 높이의 합 */
    int aggregateHeight() {
        int sum = 0;
        for (int h : columnHeights()) {
            sum += h;
        }
        return sum;
    }

    /** 구멍 수: 위에 칸이 있는데 비어 있는 칸 */
    int holes() {
        int holes = 0;
        for (int col = 0; col < width; col++) {
            boolean covered = false;
            for (int row = 0; row < height; row++) {
                if (filled[row][col]) {
                    covered = true;
                } else if (covered) {
                    holes++;
                }
            }
        }
        return holes;
    }

    /** 울퉁불퉁함: 이웃한 열끼리 높이 차이의 합 */
    int bumpiness() {
        int[] heights = columnHeights();
        int sum = 0;
        for (int col = 0; col + 1 < width; col++) {
            sum += Math.abs(heights[col] - heights[col + 1]);
        }
        return sum;
    }

    private static boolean isFull(boolean[] row) {
        for (boolean cell : row) {
            if (!cell) {
                return false;
            }
        }
        return true;
    }
}
