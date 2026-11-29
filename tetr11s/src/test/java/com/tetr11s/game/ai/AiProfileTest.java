package com.tetr11s.game.ai;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.tetr11s.game.Difficulty;

class AiProfileTest {

    @Test
    void harderDifficultyMeansStrongerBot() {
        AiProfile easy = AiProfile.forDifficulty(Difficulty.EASY);
        AiProfile normal = AiProfile.forDifficulty(Difficulty.NORMAL);
        AiProfile hard = AiProfile.forDifficulty(Difficulty.HARD);

        // 손이 점점 빨라지고
        assertTrue(easy.actionIntervalMs() > normal.actionIntervalMs());
        assertTrue(normal.actionIntervalMs() > hard.actionIntervalMs());
        // 실수가 점점 줄고
        assertTrue(easy.mistakeRate() > normal.mistakeRate());
        assertTrue(normal.mistakeRate() >= hard.mistakeRate());
        // Easy는 홀드를 안 쓰고, 다음 블럭까지 보는 건 Hard뿐
        assertFalse(easy.useHold());
        assertTrue(hard.useHold());
        assertFalse(normal.lookahead());
        assertTrue(hard.lookahead());
    }

    @Test
    void everyLevelHasItsOwnDescription() {
        java.util.Set<String> descriptions = new java.util.HashSet<>();
        for (Difficulty level : Difficulty.values()) {
            String description = AiProfile.descriptionFor(level);
            assertFalse(description.isBlank(), level + " 설명이 비어 있음");
            descriptions.add(description);
        }
        assertTrue(descriptions.size() == Difficulty.values().length, "난이도마다 설명이 달라야 함");
    }

    @Test
    void rejectsInvalidValues() {
        assertThrows(IllegalArgumentException.class, () -> new AiProfile(0L, 0.1, false, false));
        assertThrows(IllegalArgumentException.class, () -> new AiProfile(100L, -0.1, false, false));
        assertThrows(IllegalArgumentException.class, () -> new AiProfile(100L, 1.5, false, false));
        assertThrows(IllegalArgumentException.class, () -> new AiProfile(100L, Double.NaN, false, false));
    }
}
