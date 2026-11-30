package com.tetr11s.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.tetr11s.game.tetromino.Block;
import com.tetr11s.game.tetromino.Tetromino;

/**
 * GameManager의 T스핀 판정, 퍼펙트 클리어 판정, 하드 드롭 점수 테스트.
 * 같은 패키지라서 current를 직접 놓고 시작한다.
 */
class GameManagerTSpinTest {

    private static final int BOTTOM = Board.HEIGHT - 1;   // 21행

    private Board board;
    private GameManager game;

    @BeforeEach
    void setUp() {
        board = new Board();
        game = new GameManager(board, () -> Tetromino.O);
        game.start();
    }

    /**
     * T스핀 더블 자리:
     * 21행은 4열만 비우고, 20행은 3~5열을 비우고, 19행 3열에 지붕을 둔다.
     * T를 오른쪽을 향하게(회전 1) 넣은 뒤 시계 방향으로 돌리면 아래를 향해(회전 2) 쏙 들어간다.
     */
    private void buildTSpinDoubleSlot() {
        for (int c = 0; c < board.width(); c++) {
            if (c != 4) {
                board.fillCell(BOTTOM, c, Tetromino.I, null);
            }
            if (c < 3 || c > 5) {
                board.fillCell(BOTTOM - 1, c, Tetromino.I, null);
            }
        }
        board.fillCell(BOTTOM - 2, 3, Tetromino.I, null);
        game.current = new Block(Tetromino.T, 1, BOTTOM - 2, 3);
    }

    @Test
    void 회전해서_넣으면_T스핀_더블() {
        buildTSpinDoubleSlot();
        assertTrue(game.rotateClockwise());
        int before = game.getScore();

        game.hardDrop();

        ClearResult result = game.getLastClear();
        assertEquals(TSpin.FULL, result.tSpin());
        assertEquals(2, result.lines());
        assertEquals(List.of("T-SPIN DOUBLE"), result.labels());
        assertEquals(before + 1200, game.getScore());
    }

    @Test
    void 같은_자리라도_회전하지_않고_넣으면_T스핀이_아니다() {
        buildTSpinDoubleSlot();
        game.current = new Block(Tetromino.T, 2, BOTTOM - 2, 3);   // 회전 없이 바로 그 자리에

        game.hardDrop();

        ClearResult result = game.getLastClear();
        assertEquals(TSpin.NONE, result.tSpin());
        assertEquals(List.of("DOUBLE"), result.labels());
    }

    /**
     * T스핀 미니 자리: T가 위를 향해(회전 0) 왼쪽 바닥에 놓인다.
     * 아래 모서리 2곳(21행 0, 2열)과 왼쪽 위 모서리(19행 0열)만 막혀 있다.
     */
    private void buildTSpinMiniSlot() {
        board.fillCell(BOTTOM, 0, Tetromino.I, null);
        board.fillCell(BOTTOM, 2, Tetromino.I, null);
        board.fillCell(BOTTOM - 2, 0, Tetromino.I, null);
        game.current = new Block(Tetromino.T, 3, BOTTOM - 2, 0);
    }

    @Test
    void 앞쪽_모서리가_하나만_막혀_있으면_T스핀_미니() {
        buildTSpinMiniSlot();
        assertTrue(game.rotateClockwise());
        int before = game.getScore();

        game.hardDrop();

        ClearResult result = game.getLastClear();
        assertEquals(TSpin.MINI, result.tSpin());
        assertEquals(0, result.lines());
        assertTrue(result.isNotable());
        assertEquals(before + 100, game.getScore());
    }

    @Test
    void 회전_뒤에_좌우로_움직였으면_T스핀이_아니다() {
        buildTSpinMiniSlot();
        game.rotateClockwise();
        assertTrue(game.moveRight());
        assertTrue(game.moveLeft());

        game.hardDrop();

        assertEquals(TSpin.NONE, game.getLastClear().tSpin());
        assertFalse(game.getLastClear().isNotable());
    }

    @Test
    void T가_아니면_T스핀이_아니다() {
        game.current = new Block(Tetromino.L, 0, BOTTOM - 2, 0);
        game.lastActionRotation = true;
        assertEquals(TSpin.NONE, game.detectTSpin(game.current));
        assertEquals(TSpin.NONE, game.detectTSpin(null));
    }

    @Test
    void 모서리가_2곳만_막혀_있으면_T스핀이_아니다() {
        board.fillCell(BOTTOM, 0, Tetromino.I, null);
        board.fillCell(BOTTOM, 2, Tetromino.I, null);
        game.current = new Block(Tetromino.T, 0, BOTTOM - 2, 0);
        game.lastActionRotation = true;
        assertEquals(TSpin.NONE, game.detectTSpin(game.current));
    }

    @Test
    void 마지막_킥으로_회전했으면_미니가_아니라_FULL() {
        buildTSpinMiniSlot();
        game.current = new Block(Tetromino.T, 0, BOTTOM - 2, 0);
        game.lastActionRotation = true;
        game.lastKickIndex = 4;
        assertEquals(TSpin.FULL, game.detectTSpin(game.current));
    }

    @Test
    void 지우고_나서_보드가_비면_퍼펙트_클리어() {
        for (int c = 0; c < board.width(); c++) {
            board.fillCell(BOTTOM, c, Tetromino.I, null);
        }
        game.current = null;
        assertTrue(game.isPerfectClearAfter(List.of(BOTTOM)));

        board.fillCell(BOTTOM - 1, 0, Tetromino.I, null);
        assertFalse(game.isPerfectClearAfter(List.of(BOTTOM)));
    }

    @Test
    void 퍼펙트_클리어하면_알림에_뜬다() {
        // 21행을 8~9열만 남기고 채운 뒤, 20행도 8~9열만 남기고 채워 O로 두 줄을 비운다
        for (int c = 0; c < 8; c++) {
            board.fillCell(BOTTOM, c, Tetromino.I, null);
            board.fillCell(BOTTOM - 1, c, Tetromino.I, null);
        }
        for (int i = 0; i < 4; i++) {
            game.moveRight();
        }
        game.hardDrop();

        ClearResult result = game.getLastClear();
        assertTrue(result.perfectClear());
        assertEquals(List.of("DOUBLE", "PERFECT CLEAR"), result.labels());
    }

    @Test
    void 하드_드롭은_칸당_2점() {
        int distance = game.hardDrop();
        assertEquals(20, distance);
        assertEquals(40, game.getScore());
    }

    @Test
    void 줄을_연속으로_지우면_콤보가_보인다() {
        for (int c = 0; c < 8; c++) {
            board.fillCell(BOTTOM, c, Tetromino.I, null);
            board.fillCell(BOTTOM - 2, c, Tetromino.I, null);
        }
        board.fillCell(BOTTOM - 1, 0, Tetromino.I, null);   // 퍼펙트 클리어가 되지 않게 남겨 둘 칸
        // 첫 O: 21행을 채움 (O는 20~21행) → 21행 삭제, O 윗칸은 21행으로 내려옴
        for (int i = 0; i < 4; i++) {
            game.moveRight();
        }
        game.hardDrop();
        game.finishLineClear();
        assertEquals(0, game.getCombo());

        // 두 번째 O: 19행이었던 줄(지금 20행)을 채움
        for (int i = 0; i < 4; i++) {
            game.moveRight();
        }
        game.hardDrop();
        assertEquals(1, game.getLastClear().lines());
        assertEquals(1, game.getCombo());
        assertTrue(game.getLastClear().labels().contains("1 COMBO"));
    }
}
