package com.tetr11s.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;

import com.tetr11s.game.ai.AiDriver;
import com.tetr11s.game.ai.AiPlanner;
import com.tetr11s.game.ai.AiProfile;
import com.tetr11s.game.battle.BattleManager;
import com.tetr11s.game.battle.BattleMode;
import com.tetr11s.game.battle.GarbageLine;
import com.tetr11s.game.controller.PlayerRunner;
import com.tetr11s.game.item.Item;
import com.tetr11s.game.tetromino.Block;
import com.tetr11s.game.tetromino.Cell;
import com.tetr11s.game.tetromino.RouletteWheelGenerator;
import com.tetr11s.game.tetromino.Tetromino;

/**
 * 아이템 판정·저장·이동·물 공격 구멍·메테오 지연 화학·AI 아이템 대전 전수 검증 테스트.
 */
class ItemIntegrityAndBattleAuditTest {

    private static final int BOTTOM = Board.HEIGHT - 1;

    private static ItemGameManager startWithItem(Item item, Tetromino type, long seed) {
        ItemGameManager game = new ItemGameManager(Difficulty.NORMAL, false, () -> type);
        game.setRandomSeed(seed);
        game.start();
        game.forceNextItem(item);
        game.hardDrop();
        if (game.isClearing()) {
            game.finishLineClear();
        }
        game.getBoard().clear();
        assertEquals(item, game.getCurrentItem());
        return game;
    }

    private static boolean hasHole(GarbageLine line) {
        for (int c = 0; c < line.width(); c++) {
            if (!line.isFilled(c)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasFilled(GarbageLine line) {
        for (int c = 0; c < line.width(); c++) {
            if (line.isFilled(c)) {
                return true;
            }
        }
        return false;
    }

    // ---------- 1. 물 블록 공격 시 물로 채워진 칸도 구멍으로 비워지는지 검증 ----------

    @Test
    void 물블록_H2O로_2줄_완성_공격시_물로_채워진_칸도_비워져_꽉찬_가비지줄이_생기지_않는다() {
        ItemGameManager game = startWithItem(Item.H2O, Tetromino.O, 1L);
        List<List<GarbageLine>> attacks = new ArrayList<>();
        game.setOnAttack(attacks::add);
        Board board = game.getBoard();

        // 18행에 받침대(col 4~5)를 두고 H2O(O블록)를 16~17행에 고정 -> 테트로미노는 20~21행에 전혀 닿지 않음
        board.fillCell(18, 4, Tetromino.T, null);
        board.fillCell(18, 5, Tetromino.T, null);

        // 21행: 3칸(col 0,1,2) 비워둠 / 20행: 2칸(col 7,8) 비워둠 -> 물 5칸이 21행 3칸 + 20행 2칸을 채워 2줄 완성!
        for (int c = 0; c < board.width(); c++) {
            if (c != 0 && c != 1 && c != 2) {
                board.fillCell(BOTTOM, c, Tetromino.J, null);
            }
            if (c != 7 && c != 8) {
                board.fillCell(BOTTOM - 1, c, Tetromino.L, null);
            }
        }

        game.hardDrop();

        assertTrue(game.isClearing());
        assertEquals(List.of(BOTTOM - 1, BOTTOM), game.getClearingRows());
        assertEquals(1, attacks.size(), "2줄 삭제로 공격이 1회 전송되어야 함");
        List<GarbageLine> sent = attacks.get(0);
        assertEquals(2, sent.size());

        // 위쪽 줄(20행): 물로 채워진 col 7, 8은 반드시 비어(false) 있어야 함
        GarbageLine row20Attack = sent.get(0);
        assertTrue(hasHole(row20Attack), "물로 완성된 20행 가비지가 꽉 찬 줄이면 안 됨: " + row20Attack);
        assertFalse(row20Attack.isFilled(7), "물 칸(20,7)은 구멍이어야 함");
        assertFalse(row20Attack.isFilled(8), "물 칸(20,8)은 구멍이어야 함");
        assertTrue(row20Attack.isFilled(0), "기존 블럭(20,0)은 채워져 있어야 함");

        // 아래쪽 줄(21행): 물로 채워진 col 0, 1, 2는 반드시 비어(false) 있어야 함
        GarbageLine row21Attack = sent.get(1);
        assertTrue(hasHole(row21Attack), "물로 완성된 21행 가비지가 꽉 찬 줄이면 안 됨: " + row21Attack);
        assertFalse(row21Attack.isFilled(0), "물 칸(21,0)은 구멍이어야 함");
        assertFalse(row21Attack.isFilled(1), "물 칸(21,1)은 구멍이어야 함");
        assertFalse(row21Attack.isFilled(2), "물 칸(21,2)은 구멍이어야 함");
        assertTrue(row21Attack.isFilled(9), "기존 블럭(21,9)은 채워져 있어야 함");
    }

    @Test
    void 테트로미노와_물블록이_함께_줄을_완성해_공격하면_둘다_구멍으로_비워진다() {
        ItemGameManager game = startWithItem(Item.H2O, Tetromino.O, 2L);
        List<List<GarbageLine>> attacks = new ArrayList<>();
        game.setOnAttack(attacks::add);
        Board board = game.getBoard();

        // O블록이 20~21행 col 4~5에 착지
        // 21행: col 0, 4, 5, 9만 비움 -> O블록(4,5) + 물(0,9)로 완성
        // 20행: col 1, 2, 4, 5, 8만 비움 -> O블록(4,5) + 물(1,2,8)로 완성 (총 물 5칸!)
        for (int c = 0; c < board.width(); c++) {
            if (c != 0 && c != 4 && c != 5 && c != 9) {
                board.fillCell(BOTTOM, c, Tetromino.T, null);
            }
            if (c != 1 && c != 2 && c != 4 && c != 5 && c != 8) {
                board.fillCell(BOTTOM - 1, c, Tetromino.Z, null);
            }
        }

        game.hardDrop();

        assertEquals(1, attacks.size());
        List<GarbageLine> sent = attacks.get(0);
        assertEquals(2, sent.size());

        GarbageLine row20Attack = sent.get(0);
        for (int hole : new int[] {1, 2, 4, 5, 8}) {
            assertFalse(row20Attack.isFilled(hole), "20행 테트로미노/물 칸 " + hole + "은 비어 있어야 함: " + row20Attack);
        }
        GarbageLine row21Attack = sent.get(1);
        for (int hole : new int[] {0, 4, 5, 9}) {
            assertFalse(row21Attack.isFilled(hole), "21행 테트로미노/물 칸 " + hole + "은 비어 있어야 함: " + row21Attack);
        }
    }

    @Test
    void 수소가_기존_산소와_반응해_물로_공격할_때도_물_칸이_구멍으로_비워진다() {
        ItemGameManager game = null;
        for (long seed = 0; seed < 100; seed++) {
            ItemGameManager candidate = startWithItem(Item.H, Tetromino.O, seed);
            if (candidate.getCurrentItemCells().size() == 1) {
                game = candidate;
                break;
            }
        }
        assertNotNull(game);
        List<List<GarbageLine>> attacks = new ArrayList<>();
        game.setOnAttack(attacks::add);
        Board board = game.getBoard();

        // 18행 받침대 위에 O블록(H 1개)이 16~17행에 착지하도록 구성
        for (int c = 3; c <= 6; c++) {
            board.fillCell(18, c, Tetromino.T, null);
        }
        Cell hCell = game.getCurrentItemCells().get(0);
        if (hCell.col() == 4) {
            game.moveRight();
            hCell = game.getCurrentItemCells().get(0);
        }
        int landedRow = 16 + hCell.row();
        int landedCol = hCell.col();
        board.fillCell(landedRow, landedCol + 1, Tetromino.L, Item.O);
        board.fillCell(landedRow, landedCol + 2, Tetromino.J, Item.H);

        // 바닥 2줄에 물 5칸(21행 2칸 + 20행 3칸)으로 채워질 구멍 배치
        for (int c = 0; c < board.width(); c++) {
            if (c != 0 && c != 9) {
                board.fillCell(BOTTOM, c, Tetromino.S, null);
            }
            if (c != 1 && c != 2 && c != 3) {
                board.fillCell(BOTTOM - 1, c, Tetromino.Z, null);
            }
        }

        game.hardDrop();

        assertEquals(1, attacks.size());
        for (GarbageLine line : attacks.get(0)) {
            assertTrue(hasHole(line), "H->O 물 반응으로 만든 가비지도 구멍이 있어야 함: " + line);
        }
        assertFalse(attacks.get(0).get(1).isFilled(0));
        assertFalse(attacks.get(0).get(1).isFilled(9));
    }

    // ---------- 2. 보드 저장·이동·판정 불변식 및 헛 L 방지 ----------

    @Test
    void 빈_칸에는_아이템이_저장되지_않고_moveItem은_모든_메타데이터를_보존한다() {
        Board board = new Board();
        // 빈 칸에 setItem을 시도해도 고아 아이템이 생기면 안 됨
        board.setItem(10, 4, Item.L, 99);
        assertNull(board.getItem(10, 4));
        assertEquals(0, board.getItemGroup(10, 4));

        // 블럭 고정 시에도 빈 칸에 아이템/물/가비지가 묻어나지 않음
        board.lock(new Block(Tetromino.O, 0, 10, 4));
        assertNull(board.getItem(10, 4));
        assertFalse(board.isGarbage(10, 4));
        assertFalse(board.isWater(10, 4));

        // moveItem은 itemGroup까지 보존
        board.setItem(10, 4, Item.H, 42);
        board.moveItem(10, 4, 15, 7);
        assertNull(board.get(10, 4));
        assertNull(board.getItem(10, 4));
        assertEquals(0, board.getItemGroup(10, 4));
        assertEquals(Item.H, board.getItem(15, 7));
        assertEquals(42, board.getItemGroup(15, 7));
    }

    @Test
    void L_아이템_고정후_줄삭제중에는_currentItem이_비워지고_일반블럭에_헛_L이_발동하지_않는다() {
        ItemGameManager game = startWithItem(Item.L, Tetromino.T, 3L);
        Cell lCellBefore = game.getCurrentItemCells().get(0);
        assertEquals(1, game.getCurrentItemCells().size());

        // 회전해도 아이템 셀 개수는 정확히 1칸 유지
        game.rotateClockwise();
        assertEquals(1, game.getCurrentItemCells().size());
        assertNotNull(lCellBefore);

        game.hardDrop();
        assertTrue(game.isClearing(), "L 아이템은 자기 행을 지워야 함");
        assertNull(game.getCurrent(), "줄 삭제 중에는 current가 null");
        assertNull(game.getCurrentItem(), "줄 삭제 중에는 currentItem도 비워져야 함");
        assertTrue(game.getCurrentItemCells().isEmpty());

        game.finishLineClear();
        assertFalse(game.isClearing());
        assertNull(game.getCurrentItem(), "다음 일반 블럭에는 아이템이 없어야 함");

        // 보드 어디에도 L 아이템이 남아 있으면 안 됨
        Board board = game.getBoard();
        for (int r = 0; r < board.height(); r++) {
            for (int c = 0; c < board.width(); c++) {
                assertFalse(board.getItem(r, c) == Item.L, "줄 삭제 후 보드에 L이 남아 있음: (" + r + "," + c + ")");
            }
        }

        // 다음 일반 블럭을 바닥에 놓아도 꽉 찬 줄이 없으면 절대 줄 삭제가 발동하지 않음
        game.hardDrop();
        assertFalse(game.isClearing(), "일반 블럭 고정 시 헛 L 줄 삭제가 발동하면 안 됨");
    }

    @Test
    void L_아이템으로_지운_줄은_테트로미노_자리만_구멍을_뚫어_공격한다() {
        ItemGameManager game = startWithItem(Item.L, Tetromino.O, 1L);
        List<List<GarbageLine>> attacks = new ArrayList<>();
        game.setOnAttack(attacks::add);
        Board board = game.getBoard();

        Cell lCell = game.getCurrentItemCells().get(0);
        int lRow = BOTTOM - (1 - lCell.row());
        int fullRow = (lRow == BOTTOM) ? BOTTOM - 1 : BOTTOM;

        // fullRow는 O블럭(4,5열)이 착지하면 꽉 차도록 채움
        for (int c = 0; c < board.width(); c++) {
            if (c != 4 && c != 5) {
                board.fillCell(fullRow, c, Tetromino.T, null);
            }
        }
        // lRow는 듬성듬성 2칸(0열, 8열)만 채워둠 -> 기존 방식이면 "X.......X." 같은 어려운 치즈 줄이 되었을 상황
        board.fillCell(lRow, 0, Tetromino.Z, null);
        board.fillCell(lRow, 8, Tetromino.S, null);

        game.hardDrop();

        assertEquals(1, attacks.size());
        List<GarbageLine> sent = attacks.get(0);
        assertEquals(2, sent.size());
        // L 줄과 꽉 찬 줄 모두 O블럭 자리(4,5열)만 비고 나머지가 찬 깔끔한 공격 줄이어야 함
        assertEquals("XXXX..XXXX", sent.get(0).toString());
        assertEquals("XXXX..XXXX", sent.get(1).toString());
    }

    @Test
    void 무게추는_블럭이나_줄을_지워도_공격을_보내지_않는다() {
        ItemGameManager game = startWithItem(Item.W, Tetromino.O, 1L);
        List<List<GarbageLine>> attacks = new ArrayList<>();
        game.setOnAttack(attacks::add);
        Board board = game.getBoard();

        // 무게추 경로(3~6열)와 좌우(0~2, 7~9열)를 채워 무게추가 10줄 이상 밀며 바닥까지 관통하도록 구성
        for (int r = 10; r <= BOTTOM; r++) {
            for (int c = 0; c < board.width(); c++) {
                if (c != 3 || r >= 15) {
                    board.fillCell(r, c, Tetromino.T, null);
                }
            }
        }

        game.hardDrop();
        if (game.isClearing()) {
            game.finishLineClear();
        }

        assertTrue(attacks.isEmpty(), "무게추(W)는 블럭이나 줄을 지워도 공격 줄을 보내면 안 됨");
    }

    @Test
    void 무게추와_메테오는_회전할_수_없다() {
        ItemGameManager weightGame = startWithItem(Item.W, Tetromino.O, 1L);
        assertFalse(weightGame.rotateClockwise(), "무게추(W)는 회전 불가");

        ItemGameManager meteorGame = startWithItem(Item.M, Tetromino.O, 1L);
        assertFalse(meteorGame.rotateClockwise(), "메테오(M)는 회전 불가");
    }

    @Test
    void 메테오_직후_지연_화학반응_전에_즉시_하드드롭해도_공중고정이나_예외가_발생하지_않는다() {
        ItemGameManager game = startWithItem(Item.M, Tetromino.O, 42L);
        Board board = game.getBoard();

        // 메테오가 col 4에 충돌 -> col 1의 H가 col 0으로 날아가 바닥 기존 H와 인접 (320ms 뒤 H2 폭발 예정)
        board.fillCell(BOTTOM, 4, Tetromino.T, null);
        board.fillCell(BOTTOM, 1, Tetromino.I, Item.H);
        board.fillCell(BOTTOM, 0, Tetromino.L, Item.H);
        // col 2~3 바닥에도 스택을 쌓아두어, H2(7x7) 폭발 시 파괴되도록 구성
        board.fillCell(BOTTOM, 2, Tetromino.S, null);
        board.fillCell(BOTTOM, 3, Tetromino.Z, null);
        board.fillCell(BOTTOM - 1, 2, Tetromino.S, null);
        board.fillCell(BOTTOM - 1, 3, Tetromino.Z, null);

        game.hardDrop(); // 메테오 충돌 -> pendingMeteorChemistry=true, 다음 O블럭 스폰

        // 320ms가 지나기 전에 곧바로 왼쪽으로 옮겨 하드드롭!
        game.moveLeft();
        game.moveLeft();
        game.hardDrop(); // 먼저 화학 반응(H2 폭발)을 플러시한 뒤 바닥까지 안전하게 낙하해야 함

        assertFalse(game.isGameOver());
        // H2 폭발이 col 2~3을 비웠으므로, O블록은 공중에 뜨지 않고 바닥(BOTTOM)에 닿아 있어야 함
        assertNotNull(board.get(BOTTOM, 2), "폭발로 비워진 바닥(21,2)까지 내려와 고정되어야 함");
        assertNotNull(board.get(BOTTOM, 3), "폭발로 비워진 바닥(21,3)까지 내려와 고정되어야 함");
    }

    // ---------- 3. AI 아이템 대전 대규모 불변식 스트레스 테스트 ----------

    @Test
    void AI_아이템_대전_대규모_시뮬레이션에서_아이템_불변식과_가비지_구멍이_항상_유지된다() {
        Difficulty[] aiLevels = {Difficulty.EASY, Difficulty.NORMAL, Difficulty.HARD};
        long[] seeds = {1L, 7L, 19L, 42L, 99L};

        for (boolean bugMode : new boolean[] {false, true}) {
            for (int idx = 0; idx < seeds.length; idx++) {
                long seed = seeds[idx];
                Difficulty ai1Level = aiLevels[idx % aiLevels.length];
                Difficulty ai2Level = aiLevels[(idx + 1) % aiLevels.length];

                Supplier<Tetromino> gen1 = new RouletteWheelGenerator(
                        RouletteWheelGenerator.weightsWithI(Difficulty.NORMAL.iBlockWeight()), new Random(seed));
                Supplier<Tetromino> gen2 = new RouletteWheelGenerator(
                        RouletteWheelGenerator.weightsWithI(Difficulty.NORMAL.iBlockWeight()), new Random(seed));
                ItemGameManager p1 = new ItemGameManager(Difficulty.NORMAL, bugMode, gen1);
                ItemGameManager p2 = new ItemGameManager(Difficulty.NORMAL, bugMode, gen2);
                p1.setRandomSeed(seed * 31 + 1);
                p2.setRandomSeed(seed * 31 + 2);

                BattleManager battle = new BattleManager(BattleMode.ITEM, p1, p2, BattleManager.DEFAULT_TIME_LIMIT_MS);
                // 공격 콜백을 가로채 모든 공격 줄에 구멍이 있는지 전수 검사
                p1.setOnAttack(lines -> {
                    assertValidAttackLines("P1(seed=" + seed + ", bug=" + bugMode + ")", lines);
                    p2.receiveGarbage(lines);
                });
                p2.setOnAttack(lines -> {
                    assertValidAttackLines("P2(seed=" + seed + ", bug=" + bugMode + ")", lines);
                    p1.receiveGarbage(lines);
                });

                battle.start();
                PlayerRunner r1 = new PlayerRunner(p1);
                PlayerRunner r2 = new PlayerRunner(p2);
                AiProfile prof1 = AiProfile.forDifficulty(ai1Level);
                AiProfile prof2 = AiProfile.forDifficulty(ai2Level);
                AiDriver d1 = new AiDriver(r1, new AiPlanner(prof1, AiPlanner.Weights.DEFAULT, new Random(seed + 10)),
                        prof1.actionIntervalMs());
                AiDriver d2 = new AiDriver(r2, new AiPlanner(prof2, AiPlanner.Weights.DEFAULT, new Random(seed + 20)),
                        prof2.actionIntervalMs());
                r1.reset(0L);
                r2.reset(0L);
                d1.reset(0L);
                d2.reset(0L);

                for (long now = 0L; now <= 90_000L && !battle.isFinished(); now += 32L) {
                    d1.step(now);
                    d2.step(now);
                    r1.step(now, 32L);
                    r2.step(now, 32L);
                    battle.update(32L);

                    assertItemInvariants("P1@" + now, p1);
                    assertItemInvariants("P2@" + now, p2);
                }
            }
        }
    }

    private static void assertValidAttackLines(String ctx, List<GarbageLine> lines) {
        for (GarbageLine line : lines) {
            assertTrue(hasFilled(line), ctx + ": 빈 공격 줄 전송됨: " + line);
            assertTrue(hasHole(line), ctx + ": 구멍 없는 꽉 찬 공격 줄 전송됨: " + line);
        }
    }

    private static void assertItemInvariants(String ctx, ItemGameManager game) {
        Board board = game.getBoard();
        for (int r = 0; r < board.height(); r++) {
            for (int c = 0; c < board.width(); c++) {
                Tetromino cellType = board.get(r, c);
                Item cellItem = board.getItem(r, c);
                if (cellType == null) {
                    assertNull(cellItem, ctx + ": 빈 칸에 고아 아이템 존재 (" + r + "," + c + ")");
                    assertEquals(0, board.getItemGroup(r, c), ctx + ": 빈 칸에 itemGroup 잔존 (" + r + "," + c + ")");
                    assertFalse(board.isWater(r, c), ctx + ": 빈 칸에 water 잔존 (" + r + "," + c + ")");
                    assertFalse(board.isGarbage(r, c), ctx + ": 빈 칸에 garbage 잔존 (" + r + "," + c + ")");
                } else if (!game.isClearing() && !game.isGameOver()) {
                    assertFalse(cellItem == Item.L, ctx + ": 줄 삭제가 끝난 보드에 L 아이템 잔존 (" + r + "," + c + ")");
                    assertFalse(cellItem == Item.M, ctx + ": 보드에 M 아이템 잔존 (" + r + "," + c + ")");
                    assertFalse(cellItem == Item.H2O, ctx + ": 보드에 미분해 H2O 잔존 (" + r + "," + c + ")");
                }
            }
        }

        Block current = game.getCurrent();
        Item currentItem = game.getCurrentItem();
        List<Cell> currentItemCells = game.getCurrentItemCells();
        if (current == null) {
            assertNull(currentItem, ctx + ": current가 null인데 currentItem이 남아있음: " + currentItem);
            assertTrue(currentItemCells.isEmpty(), ctx + ": current가 null인데 itemCells가 비어있지 않음");
        } else if (currentItem == null) {
            assertTrue(current.shape().isEmpty(), ctx + ": 일반 블럭인데 특수 shape 보유: " + current);
            assertTrue(currentItemCells.isEmpty(), ctx + ": 일반 블럭인데 itemCells 존재");
        } else {
            switch (currentItem) {
                case W -> {
                    assertEquals(6, current.cells().size(), ctx + ": W는 6칸이어야 함");
                    assertEquals(6, currentItemCells.size(), ctx + ": W 아이템 칸은 6칸이어야 함");
                }
                case M -> {
                    assertEquals(1, current.cells().size(), ctx + ": M은 1칸이어야 함");
                    assertEquals(1, currentItemCells.size(), ctx + ": M 아이템 칸은 1칸이어야 함");
                }
                case L -> {
                    assertEquals(4, current.cells().size(), ctx + ": L은 4칸이어야 함");
                    assertEquals(1, currentItemCells.size(), ctx + ": L 아이템 칸은 1칸이어야 함");
                }
                case H2O -> {
                    assertEquals(4, current.cells().size(), ctx + ": H2O는 4칸이어야 함");
                    assertEquals(3, currentItemCells.size(), ctx + ": H2O 아이템 칸은 3칸이어야 함");
                }
                case H, O -> {
                    assertEquals(4, current.cells().size(), ctx + ": H/O는 4칸이어야 함");
                    assertTrue(currentItemCells.size() >= 1 && currentItemCells.size() <= 4,
                            ctx + ": H/O 아이템 칸 수 범위 초과: " + currentItemCells.size());
                }
            }
        }

        if (game.getHeld() == null) {
            assertNull(game.getHeldItemType(), ctx + ": held가 null인데 heldItem이 존재");
            assertTrue(game.getHeldItemIndices().isEmpty(), ctx + ": held가 null인데 heldItemIndices 존재");
        }
    }
}
