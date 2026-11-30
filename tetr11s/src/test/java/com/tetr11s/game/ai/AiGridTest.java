package com.tetr11s.game.ai;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;

import org.junit.jupiter.api.Test;

import com.tetr11s.game.Board;
import com.tetr11s.game.tetromino.Block;
import com.tetr11s.game.tetromino.Tetromino;

class AiGridTest {

    /**
     * 테스트용 10x22 판. 아래쪽 줄만 위에서 아래 순서로 적는다 ('X' 찬 칸, '.' 빈 칸).
     * 적지 않은 위쪽 줄은 모두 비어 있다.
     */
    static AiGrid grid(String... bottomRows) {
        boolean[][] cells = new boolean[Board.HEIGHT][Board.WIDTH];
        int firstRow = Board.HEIGHT - bottomRows.length;
        for (int i = 0; i < bottomRows.length; i++) {
            String line = bottomRows[i];
            if (line.length() != Board.WIDTH) {
                throw new IllegalArgumentException("줄 길이는 10이어야 함: " + line);
            }
            for (int col = 0; col < Board.WIDTH; col++) {
                cells[firstRow + i][col] = line.charAt(col) == 'X';
            }
        }
        return AiGrid.copyOf(cells);
    }

    @Test
    void copiesFilledCellsFromBoard() {
        Board board = new Board();
        board.fillCell(21, 0, Tetromino.T, null);
        board.fillCell(20, 7, Tetromino.I, null);

        AiGrid grid = AiGrid.from(board);

        assertEquals(board.width(), grid.width());
        assertEquals(board.height(), grid.height());
        assertTrue(grid.isFilled(21, 0));
        assertTrue(grid.isFilled(20, 7));
        assertFalse(grid.isFilled(21, 1));
        assertFalse(grid.isFilled(0, 0));
    }

    @Test
    void canPlaceGivesSameAnswerAsBoard() {
        Random random = new Random(7);
        Tetromino[] types = Tetromino.values();

        for (int trial = 0; trial < 200; trial++) {
            Board board = new Board();
            for (int row = 4; row < board.height(); row++) {
                for (int col = 0; col < board.width(); col++) {
                    if (random.nextDouble() < 0.3) {
                        board.fillCell(row, col, Tetromino.Z, null);
                    }
                }
            }
            AiGrid grid = AiGrid.from(board);

            // 판 밖으로 조금 나가는 위치까지 섞어서 확인한다
            for (int i = 0; i < 50; i++) {
                Block block = new Block(types[random.nextInt(types.length)], random.nextInt(4),
                        random.nextInt(board.height() + 2) - 2, random.nextInt(board.width() + 3) - 2);
                assertEquals(board.canPlace(block), grid.canPlace(block), "trial " + trial + ", " + block);
            }
        }
    }

    @Test
    void dropStopsOnTopOfStack() {
        AiGrid grid = grid(
                "..........",
                "...X......");
        // T 0˚는 위로 튀어나온 모양이고 납작한 아랫면이 상자 1행에 있다 (2~4열을 차지)
        Block landed = grid.drop(new Block(Tetromino.T, 0, 0, 2));

        // 아랫면이 21행 3열 칸에 걸려서 20행에 놓인다 (상자 맨 윗줄은 19행)
        assertEquals(19, landed.row());
        assertTrue(landed.cells().stream().anyMatch(c -> c.row() == 20 && c.col() == 3));
    }

    @Test
    void lockClearsFullRowsAndKeepsOriginal() {
        AiGrid grid = grid(
                ".....X....",
                "....XXXXXX");
        Block flatI = grid.drop(new Block(Tetromino.I, 0, 0, 0));   // 맨 아래 0~3열

        AiGrid.Locked after = grid.lock(flatI);

        assertEquals(1, after.linesCleared());
        // 지워진 줄 위에 있던 칸(20행 5열)이 한 줄 내려온다
        assertTrue(after.grid().isFilled(21, 5));
        assertFalse(after.grid().isFilled(21, 4));
        assertFalse(after.grid().isFilled(20, 5));
        // 원래 판은 그대로
        assertFalse(grid.isFilled(21, 0));
        assertTrue(grid.isFilled(21, 4));
    }

    @Test
    void measuresHeightHolesAndBumpiness() {
        AiGrid grid = grid(
                ".X........",
                "XX.X......",
                "X.XX......");

        assertArrayEquals(new int[]{2, 3, 1, 2, 0, 0, 0, 0, 0, 0}, grid.columnHeights());
        assertEquals(8, grid.aggregateHeight());
        assertEquals(1, grid.holes());   // 1열 맨 아래 칸
        assertEquals(6, grid.bumpiness());   // |2-3| + |3-1| + |1-2| + |2-0|
    }
}
