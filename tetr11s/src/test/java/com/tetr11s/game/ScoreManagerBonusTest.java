package com.tetr11s.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 낙하 점수, T스핀, B2B, 콤보, 퍼펙트 클리어 점수 테스트.
 * 레벨 1에서 계산하므로 레벨 배율은 1이다.
 */
class ScoreManagerBonusTest {

    private ScoreManager score;

    @BeforeEach
    void setUp() {
        score = new ScoreManager();
    }

    @Test
    void 자동_낙하와_소프트_드롭은_칸당_1점() {
        score.addDrop(3);
        assertEquals(3, score.score());
    }

    @Test
    void 하드_드롭은_칸당_2점() {
        score.addHardDrop(10);
        assertEquals(20, score.score());
        score.addHardDrop(0);
        assertEquals(20, score.score());
    }

    @Test
    void 레벨이_오르면_낙하_점수도_레벨배가_된다() {
        for (int i = 0; i < 10; i++) {
            score.addLock(1, TSpin.NONE, false);   // 10줄 → 레벨 2
            score.addLock(0, TSpin.NONE, false);   // 콤보 끊기
        }
        assertEquals(2, score.level());
        int before = score.score();
        score.addDrop(1);
        score.addHardDrop(1);
        assertEquals(before + 2 + 4, score.score());
    }

    @Test
    void 일반_줄_삭제_점수() {
        assertEquals(100, score.addLock(1, TSpin.NONE, false).points());
        score.addLock(0, TSpin.NONE, false);
        assertEquals(300, score.addLock(2, TSpin.NONE, false).points());
        score.addLock(0, TSpin.NONE, false);
        assertEquals(500, score.addLock(3, TSpin.NONE, false).points());
        score.addLock(0, TSpin.NONE, false);
        assertEquals(800, score.addLock(4, TSpin.NONE, false).points());
    }

    @Test
    void T스핀_점수() {
        assertEquals(400, score.addLock(0, TSpin.FULL, false).points());
        assertEquals(800, score.addLock(1, TSpin.FULL, false).points());
        score.addLock(0, TSpin.NONE, false);
        score = new ScoreManager();
        assertEquals(1200, score.addLock(2, TSpin.FULL, false).points());
        score = new ScoreManager();
        assertEquals(1600, score.addLock(3, TSpin.FULL, false).points());
    }

    @Test
    void T스핀_미니_점수() {
        assertEquals(100, score.addLock(0, TSpin.MINI, false).points());
        assertEquals(200, score.addLock(1, TSpin.MINI, false).points());
        score = new ScoreManager();
        assertEquals(400, score.addLock(2, TSpin.MINI, false).points());
    }

    @Test
    void 콤보는_줄을_연속으로_지울_때마다_50씩_늘어난다() {
        assertEquals(0, score.addLock(1, TSpin.NONE, false).combo());
        ClearResult second = score.addLock(1, TSpin.NONE, false);
        assertEquals(1, second.combo());
        assertEquals(100 + 50, second.points());
        ClearResult third = score.addLock(1, TSpin.NONE, false);
        assertEquals(2, third.combo());
        assertEquals(100 + 100, third.points());
        assertEquals(2, score.combo());
    }

    @Test
    void 줄을_안_지운_고정이_나오면_콤보가_끊긴다() {
        score.addLock(1, TSpin.NONE, false);
        score.addLock(1, TSpin.NONE, false);
        score.addLock(0, TSpin.NONE, false);
        assertEquals(0, score.combo());
        assertEquals(0, score.addLock(1, TSpin.NONE, false).combo());
    }

    @Test
    void QUAD를_연속으로_하면_B2B로_1_5배() {
        ClearResult first = score.addLock(4, TSpin.NONE, false);
        assertFalse(first.backToBack());
        score.addLock(0, TSpin.NONE, false);   // 줄 없는 고정은 B2B를 끊지 않는다

        ClearResult second = score.addLock(4, TSpin.NONE, false);
        assertTrue(second.backToBack());
        assertEquals(1200, second.points());
    }

    @Test
    void T스핀과_QUAD도_서로_B2B로_이어진다() {
        score.addLock(4, TSpin.NONE, false);
        score.addLock(0, TSpin.NONE, false);
        ClearResult tsd = score.addLock(2, TSpin.FULL, false);
        assertTrue(tsd.backToBack());
        assertEquals(1800, tsd.points());
    }

    @Test
    void 일반_줄_삭제가_끼면_B2B가_끊긴다() {
        score.addLock(4, TSpin.NONE, false);
        score.addLock(0, TSpin.NONE, false);
        score.addLock(1, TSpin.NONE, false);
        score.addLock(0, TSpin.NONE, false);
        assertFalse(score.addLock(4, TSpin.NONE, false).backToBack());
    }

    @Test
    void 줄_없는_T스핀은_B2B를_끊지도_잇지도_않는다() {
        score.addLock(4, TSpin.NONE, false);
        ClearResult spin = score.addLock(0, TSpin.FULL, false);
        assertFalse(spin.backToBack());
        assertTrue(score.addLock(4, TSpin.NONE, false).backToBack());
    }

    @Test
    void 퍼펙트_클리어_추가_점수() {
        ClearResult pc = score.addLock(4, TSpin.NONE, true);
        assertTrue(pc.perfectClear());
        assertEquals(800 + 2000, pc.points());
    }

    @Test
    void 줄을_안_지웠으면_퍼펙트_클리어가_아니다() {
        assertFalse(score.addLock(0, TSpin.NONE, true).perfectClear());
    }

    @Test
    void 연쇄_줄_삭제는_콤보를_잇는다() {
        score.addLock(1, TSpin.NONE, false);
        score.addLineClear(2);
        assertEquals(1, score.combo());
        score.addLineClear(0);   // 0은 아무 일도 없음
        assertEquals(1, score.combo());
    }

    @Test
    void 점수는_지우기_전_레벨로_계산한다() {
        for (int i = 0; i < 9; i++) {
            score.addLock(1, TSpin.NONE, false);
            score.addLock(0, TSpin.NONE, false);
        }
        assertEquals(1, score.level());
        assertEquals(100, score.addLock(1, TSpin.NONE, false).points());   // 10줄째, 레벨 1 기준
        assertEquals(2, score.level());
    }

    @Test
    void lastClear는_마지막_고정_결과() {
        assertSame(ClearResult.NONE, score.lastClear());
        ClearResult result = score.addLock(2, TSpin.FULL, false);
        assertSame(result, score.lastClear());
        score.reset();
        assertSame(ClearResult.NONE, score.lastClear());
        assertEquals(0, score.combo());
    }

    @Test
    void null_T스핀은_NONE으로_본다() {
        assertEquals(TSpin.NONE, score.addLock(1, null, false).tSpin());
    }

    // ----- 알림 문구 -----

    @Test
    void 알림_문구() {
        assertEquals(List.of(), ClearResult.NONE.labels());
        assertEquals(List.of("SINGLE"), new ClearResult(1, TSpin.NONE, false, 0, false, 0).labels());
        assertEquals(List.of("TRIPLE"), new ClearResult(3, TSpin.NONE, false, 0, false, 0).labels());
        assertEquals(List.of("T-SPIN"), new ClearResult(0, TSpin.FULL, false, 0, false, 0).labels());
        assertEquals(List.of("T-SPIN MINI"), new ClearResult(0, TSpin.MINI, false, 0, false, 0).labels());
        assertEquals(List.of("T-SPIN MINI SINGLE"), new ClearResult(1, TSpin.MINI, false, 0, false, 0).labels());
        assertEquals(List.of("B2B", "T-SPIN DOUBLE", "3 COMBO", "PERFECT CLEAR"),
                new ClearResult(2, TSpin.FULL, true, 3, true, 0).labels());
        assertEquals(List.of("QUAD"), new ClearResult(4, TSpin.NONE, false, 0, false, 0).labels());
    }

    @Test
    void 줄도_T스핀도_없으면_알릴_것이_없다() {
        assertFalse(ClearResult.NONE.isNotable());
        assertTrue(new ClearResult(0, TSpin.MINI, false, 0, false, 0).isNotable());
        assertTrue(new ClearResult(1, TSpin.NONE, false, 0, false, 0).isNotable());
    }
}
