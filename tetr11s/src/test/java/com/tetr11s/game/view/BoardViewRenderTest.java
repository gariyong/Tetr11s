package com.tetr11s.game.view;

import static com.tetr11s.fx.FxTestSupport.callFx;
import static com.tetr11s.fx.FxTestSupport.find;
import static com.tetr11s.fx.FxTestSupport.runFx;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.tetr11s.fx.FxTestBase;
import com.tetr11s.game.Board;
import com.tetr11s.game.BoardSnapshot;
import com.tetr11s.game.Difficulty;
import com.tetr11s.game.GameManager;
import com.tetr11s.game.ItemGameManager;
import com.tetr11s.game.ItemTestSupport;
import com.tetr11s.game.battle.GarbageLine;
import com.tetr11s.game.item.Item;
import com.tetr11s.game.tetromino.Cell;
import com.tetr11s.game.tetromino.Tetromino;
import com.tetr11s.settings.DefaultPalette;

import javafx.scene.SnapshotParameters;
import javafx.scene.canvas.Canvas;
import javafx.scene.image.Image;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;

/**
 * 보드 그림: 캔버스를 사진으로 찍어(snapshot) 칸마다 의도한 색이 칠해졌는지 픽셀로 확인한다.
 * 칸 (보이는 줄 r, 열 c)의 왼쪽 위는 x = 2 + c*30, y = 버퍼 높이 + 2 + r*30 이고 크기는 29픽셀이다
 */
class BoardViewRenderTest extends FxTestBase {

    private static final Color BACKGROUND = Color.rgb(17, 17, 17);
    private static final Color GARBAGE = Color.rgb(120, 120, 120);
    private static final int BOTTOM = Board.HEIGHT - 1;

    private DefaultPalette palette;
    /** 무늬가 없는 I 블럭 색 (칸 가운데 픽셀이 이 색 그대로 나온다) */
    private Color iColor;

    @BeforeEach
    void initPalette() {
        palette = new DefaultPalette();
        iColor = palette.getColor(Tetromino.I);
    }

    private static GameManager iGame(Board board) {
        GameManager game = new GameManager(board, () -> Tetromino.I, Difficulty.NORMAL);
        game.start();
        return game;
    }

    /** 바닥 두 줄을 가운데 2칸만 남기고 채운다. O 블럭을 떨어뜨리면 두 줄이 지워진다 */
    private static void fillTwoRowsExceptMiddle(Board board) {
        for (int col = 0; col < Board.WIDTH; col++) {
            if (col != 4 && col != 5) {
                board.fillCell(BOTTOM, col, Tetromino.I, null);
                board.fillCell(BOTTOM - 1, col, Tetromino.I, null);
            }
        }
    }

    private static List<GarbageLine> garbageWithHole(int hole) {
        boolean[] filled = new boolean[Board.WIDTH];
        Arrays.fill(filled, true);
        filled[hole] = false;
        return List.of(new GarbageLine(filled));
    }

    private BoardView newView() {
        return callFx(() -> new BoardView(palette, Board.WIDTH, Board.VISIBLE_HEIGHT));
    }

    /** 캔버스를 투명 바탕으로 찍는다 (버퍼 줄의 빈칸이 투명한지 보려고) */
    private static Image shot(Canvas canvas) {
        return callFx(() -> {
            SnapshotParameters params = new SnapshotParameters();
            params.setFill(Color.TRANSPARENT);
            return canvas.snapshot(params, null);
        });
    }

    private static Image render(BoardView view, GameManager game, boolean flash) {
        runFx(() -> view.render(game, flash));
        return shot(view);
    }

    /** 보드 행(버퍼 포함 0~21)·열 칸 안쪽의 한 점. dx, dy는 칸 왼쪽 위에서 떨어진 거리 */
    private static Color pixel(Image image, int boardRow, int col, double dx, double dy) {
        int r = boardRow - Board.BUFFER_ROWS;
        int x = (int) (2 + col * BoardView.CELL_SIZE + dx);
        int y = (int) (BoardView.BUFFER_HEIGHT + 2 + r * BoardView.CELL_SIZE + dy);
        return image.getPixelReader().getColor(x, y);
    }

    private static Color center(Image image, int boardRow, int col) {
        return pixel(image, boardRow, col, 14, 14);
    }

    private static void assertColor(Color expected, Color actual, String message) {
        double tolerance = 2.0 / 255;
        boolean same = Math.abs(expected.getRed() - actual.getRed()) <= tolerance
                && Math.abs(expected.getGreen() - actual.getGreen()) <= tolerance
                && Math.abs(expected.getBlue() - actual.getBlue()) <= tolerance
                && Math.abs(expected.getOpacity() - actual.getOpacity()) <= tolerance;
        assertTrue(same, message + " (기대 " + expected + ", 실제 " + actual + ")");
    }

    private static void assertBluish(Color color, String message) {
        assertTrue(color.getBlue() > color.getRed() + 0.3, message + ": " + color);
    }

    @Test
    void 캔버스는_보이는_20줄에_버퍼_2줄_높이를_더한_크기다() {
        BoardView view = newView();
        assertEquals(Board.WIDTH * 30 + 4, callFx(view::getWidth));
        assertEquals(BoardView.BUFFER_HEIGHT + Board.VISIBLE_HEIGHT * 30 + 4, callFx(view::getHeight));
        assertEquals(Board.BUFFER_ROWS * 30, BoardView.BUFFER_HEIGHT);
    }

    @Test
    void 빈_보드는_어두운_바탕이고_버퍼_줄은_투명하다() {
        Board board = new Board();
        GameManager game = iGame(board);
        runFx(game::hardDrop);
        board.clear();

        Image image = render(newView(), game, false);

        assertColor(BACKGROUND, center(image, 10, 0), "보이는 줄의 빈칸");
        assertEquals(0.0, image.getPixelReader().getColor(5, 5).getOpacity(), 0.01, "버퍼 줄 빈칸은 투명");
    }

    @Test
    void 쌓인_블럭은_팔레트_색이고_버퍼_줄의_블럭도_테두리_위에_그린다() {
        Board board = new Board();
        GameManager game = iGame(board);
        board.fillCell(BOTTOM, 0, Tetromino.I, null);
        board.fillCell(0, 9, Tetromino.I, null);   // 버퍼 맨 윗줄

        Image image = render(newView(), game, false);

        assertColor(iColor, center(image, BOTTOM, 0), "바닥에 쌓인 I 블럭");
        assertColor(iColor, center(image, 0, 9), "버퍼 줄의 블럭도 보여야 한다");
    }

    @Test
    void 현재_블럭은_채워서_고스트는_테두리만_그린다() {
        GameManager game = iGame(new Board());
        Image image = render(newView(), game, false);

        for (Cell cell : game.getCurrent().cells()) {
            assertColor(iColor, center(image, cell.row(), cell.col()), "현재 블럭 칸 " + cell);
        }
        for (Cell cell : game.getGhost().cells()) {
            assertColor(BACKGROUND, center(image, cell.row(), cell.col()), "고스트 안쪽은 바탕색");
            Color edge = pixel(image, cell.row(), cell.col(), 1, 14);
            assertTrue(edge.getGreen() > 0.5 && edge.getBlue() > 0.5, "고스트 테두리는 I 블럭 색 계열: " + edge);
        }
    }

    @Test
    void 게임오버_보드도_고스트_없이_그려진다() {
        Board board = new Board();
        GameManager game = iGame(board);
        for (int row = Board.BUFFER_ROWS; row < board.height(); row++) {
            for (int col = 3; col <= 6; col++) {
                board.fillCell(row, col, Tetromino.T, null);
            }
        }
        runFx(game::hardDrop);
        assertTrue(game.isGameOver());

        Image image = render(newView(), game, false);
        assertColor(BACKGROUND, center(image, BOTTOM, 0), "막히지 않은 열은 빈칸 그대로");
    }

    @Test
    void 공격으로_받은_줄은_회색이고_구멍은_비어_있다() {
        Board board = new Board();
        GameManager game = iGame(board);
        board.addGarbageLine(garbageWithHole(3));

        Image image = render(newView(), game, false);

        assertColor(GARBAGE, center(image, BOTTOM, 0), "공격 줄 칸");
        assertColor(BACKGROUND, center(image, BOTTOM, 3), "공격 줄의 구멍");
    }

    @Test
    void 줄_삭제_중에는_반짝임_차례에만_지울_줄을_흰색으로_덮는다() {
        Board board = new Board();
        GameManager game = new GameManager(board, () -> Tetromino.O, Difficulty.NORMAL);
        game.start();
        fillTwoRowsExceptMiddle(board);
        runFx(game::hardDrop);
        assertTrue(game.isClearing());
        BoardView view = newView();

        assertColor(Color.WHITE, center(render(view, game, true), BOTTOM, 0), "반짝임 차례");
        assertColor(iColor, center(render(view, game, false), BOTTOM, 0), "꺼진 차례에는 원래 블럭");
    }

    @Test
    void 아이템_칸은_아이템_색으로_덮고_물은_파랗게_차오른다() {
        Board board = new Board();
        GameManager game = iGame(board);
        long now = System.currentTimeMillis();
        board.fillCell(BOTTOM, 0, Tetromino.T, Item.L);
        board.fillCell(BOTTOM, 1, Tetromino.T, Item.M);
        board.fillWaterCell(BOTTOM, 8, Tetromino.I, now - 1000);
        board.fillWaterCell(BOTTOM - 1, 8, Tetromino.I, now - 1000);
        board.fillWaterCell(BOTTOM, 9, Tetromino.I, now + 60_000);   // 아직 차오르기 전

        Image image = render(newView(), game, false);

        assertBluish(pixel(image, BOTTOM, 0, 3, 3), "L 아이템은 파란색");
        Color meteor = pixel(image, BOTTOM, 1, 2, 2);
        assertTrue(meteor.getRed() > 0.8 && meteor.getBlue() < 0.3, "메테오 칸 가장자리는 붉은색: " + meteor);
        assertBluish(pixel(image, BOTTOM, 8, 14, 24), "물 칸은 파란색");
        assertColor(BACKGROUND, center(image, BOTTOM, 9), "시작 전인 물 칸은 아직 비어 보인다");
    }

    @Test
    void 아이템_블럭은_현재_블럭_위에_아이템_칸을_그린다() {
        ItemGameManager game = ItemTestSupport.startWithItem(Item.L, Tetromino.I, 1L);
        Image image = render(newView(), game, false);

        List<Cell> itemCells = game.getCurrentItemCells();
        assertFalse(itemCells.isEmpty());
        Cell cell = itemCells.get(0);
        assertBluish(pixel(image, cell.row(), cell.col(), 3, 3), "현재 블럭의 L 아이템 칸");
    }

    @Test
    void 메테오와_수소_폭발_연출도_그릴_수_있다() {
        ItemGameManager meteorGame = ItemTestSupport.startWithItem(Item.M, Tetromino.O, 42L);
        Board board = meteorGame.getBoard();
        board.fillCell(BOTTOM, 1, Tetromino.L, null);
        board.fillCell(BOTTOM, 7, Tetromino.J, Item.H);
        BoardView view = newView();
        runFx(() -> {
            meteorGame.hardDrop();
            long now = System.currentTimeMillis();
            assertFalse(meteorGame.getActiveMeteorImpacts(now).isEmpty(), "메테오 충격파");
            assertFalse(meteorGame.getActiveMeteorFragments(now).isEmpty(), "메테오 파편");
            view.render(meteorGame, false);
        });

        ItemGameManager bombGame = ItemTestSupport.startWithDoubleHydrogen();
        runFx(() -> {
            bombGame.hardDrop();
            assertFalse(bombGame.getActiveExplosions(System.currentTimeMillis()).isEmpty(), "수소 폭발");
            view.render(bombGame, false);
        });
    }

    @Test
    void 대전_상대_보드는_스냅샷으로_같은_그림을_그린다() {
        Board board = new Board();
        GameManager game = iGame(board);
        board.addGarbageLine(garbageWithHole(0));
        board.fillCell(BOTTOM - 1, 0, Tetromino.I, Item.L);

        BoardView view = newView();
        runFx(() -> view.render(BoardSnapshot.of(game), false));
        Image image = shot(view);

        assertColor(GARBAGE, center(image, BOTTOM, 5), "스냅샷의 공격 줄");
        assertColor(BACKGROUND, center(image, BOTTOM, 0), "스냅샷의 빈칸");
        assertBluish(pixel(image, BOTTOM - 1, 0, 3, 3), "스냅샷의 아이템 칸");
        for (Cell cell : game.getCurrent().cells()) {
            if (cell.row() >= Board.BUFFER_ROWS) {
                assertColor(iColor, center(image, cell.row(), cell.col()), "스냅샷의 현재 블럭");
            }
        }

        runFx(() -> view.render((BoardSnapshot) null, true));
        assertColor(BACKGROUND, center(shot(view), BOTTOM, 5), "스냅샷이 아직 없으면 빈 보드");
    }

    @Test
    void 스냅샷의_지울_줄은_반짝임_차례에_흰색이다() {
        Board board = new Board();
        GameManager game = new GameManager(board, () -> Tetromino.O, Difficulty.NORMAL);
        game.start();
        fillTwoRowsExceptMiddle(board);
        runFx(game::hardDrop);
        BoardView view = newView();

        runFx(() -> view.render(BoardSnapshot.of(game), true));
        assertColor(Color.WHITE, center(shot(view), BOTTOM, 0), "스냅샷 반짝임");
    }

    // ---------- 다음 블럭 · 홀드 칸 ----------

    private static Color nextPixel(Image image, Cell cell, double dx, double dy) {
        return image.getPixelReader().getColor(
                (int) (2 + cell.col() * BoardView.CELL_SIZE + dx),
                (int) (2 + cell.row() * BoardView.CELL_SIZE + dy));
    }

    @Test
    void 다음_블럭_칸은_블럭_모양대로_색칠한다() {
        NextBlockView next = callFx(() -> new NextBlockView(palette));
        runFx(() -> next.render(Tetromino.I));
        Image image = shot(next);

        for (Cell cell : Tetromino.I.cells(0)) {
            assertColor(iColor, nextPixel(image, cell, 14, 14), "NEXT의 I 블럭 칸 " + cell);
        }

        runFx(() -> next.render(null));
        Cell first = Tetromino.I.cells(0).get(0);
        assertEquals(0.0, nextPixel(shot(next), first, 14, 14).getOpacity(), 0.01, "다음 블럭이 없으면 비운다");
    }

    @Test
    void 다음_블럭_칸은_아이템도_그린다() {
        NextBlockView next = callFx(() -> new NextBlockView(palette));
        List<Cell> tCells = Tetromino.T.cells(0);

        runFx(() -> next.render(Tetromino.T, Item.L));
        assertBluish(nextPixel(shot(next), tCells.get(0), 3, 3), "첫 칸에 L 아이템");

        runFx(() -> next.render(Tetromino.T, Item.H2O));
        Color o = nextPixel(shot(next), tCells.get(0), 3, 3);
        assertTrue(o.getBlue() > 0.6, "물(H2O)은 첫 칸에 O를 그린다: " + o);

        runFx(() -> next.render(Tetromino.T, Item.H, List.of(1, 2)));
        Color h = nextPixel(shot(next), tCells.get(1), 3, 3);
        assertTrue(h.getRed() > 0.85 && h.getGreen() > 0.85, "지정한 칸에 흰 H 아이템: " + h);

        runFx(() -> next.render(null, Item.M));
        runFx(() -> next.render(null, Item.W));
        Color weight = nextPixel(shot(next), new Cell(2, 0), 3, 3);
        assertTrue(weight.getOpacity() > 0.5 && Math.abs(weight.getRed() - weight.getBlue()) < 0.05,
                "무게추는 회색 칸: " + weight);
    }

    @Test
    void 홀드_칸은_이미_쓴_홀드를_흐리게_보인다() {
        GameManager game = iGame(new Board());
        HoldView hold = callFx(() -> new HoldView(palette, Font.font(14), Color.WHITE));
        NextBlockView inner = find(hold, NextBlockView.class, v -> true);

        runFx(() -> hold.render(game));
        assertEquals(1.0, callFx(inner::getOpacity), "홀드 전에는 선명하다");

        runFx(() -> {
            game.hold();
            hold.render(game);
        });
        assertEquals(Tetromino.I, game.getHeld());
        assertEquals(0.35, callFx(inner::getOpacity), 1e-9, "같은 블럭에서 다시 홀드할 수 없으면 흐리게");

        ItemGameManager itemGame = ItemTestSupport.startWithItem(Item.L, Tetromino.T, 1L);
        runFx(() -> {
            itemGame.hold();
            hold.render(itemGame);
        });
        assertEquals(Item.L, itemGame.getHeldItemType());
    }
}
