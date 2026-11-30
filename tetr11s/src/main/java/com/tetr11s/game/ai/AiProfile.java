package com.tetr11s.game.ai;

import java.util.Objects;

import com.tetr11s.game.Difficulty;

/**
 * AI의 세기. 설정의 난이도(Easy / Normal / Hard)를 따라간다.
 *
 * 지금 값은 출발값이고, 직접 플레이해 보면서 조정한다.
 * 참고: 중력·공격 줄 없이 혼자 1000개를 놓게 하면, 실수 30%·홀드 없음은 평균 140개 만에 혼자 무너졌다.
 * 그래서 Easy도 혼자서는 꽤 버티게 두고, 손 빠르기 차이로 사람이 이길 수 있게 했다.
 *
 * @param actionIntervalMs 동작 하나를 누르는 간격(ms). 작을수록 손이 빠르다 (조작 담당이 쓴다)
 * @param mistakeRate      가장 좋은 자리 대신 2~3등 자리를 고를 확률 (0~1)
 * @param useHold          홀드를 쓸지
 * @param lookahead        다음 블럭까지 놓아 보고 고를지
 */
public record AiProfile(long actionIntervalMs, double mistakeRate, boolean useHold, boolean lookahead) {

    public AiProfile {
        if (actionIntervalMs <= 0) {
            throw new IllegalArgumentException("동작 간격은 0보다 커야 함: " + actionIntervalMs);
        }
        if (!(mistakeRate >= 0.0 && mistakeRate <= 1.0)) {
            throw new IllegalArgumentException("실수 비율은 0~1: " + mistakeRate);
        }
    }

    /** 난이도에 맞는 AI 세기 */
    public static AiProfile forDifficulty(Difficulty difficulty) {
        Objects.requireNonNull(difficulty, "difficulty");
        return switch (difficulty) {
            case EASY -> new AiProfile(300L, 0.25, false, false);
            case NORMAL -> new AiProfile(250L, 0.18, true, false);
            case HARD -> new AiProfile(200L, 0.12, true, true);
        };
    }

    /** AI 난이도 메뉴에 보여 줄 설명. forDifficulty의 값을 바꾸면 이 설명도 같이 맞춘다 */
    public static String descriptionFor(Difficulty difficulty) {
        Objects.requireNonNull(difficulty, "difficulty");
        return switch (difficulty) {
            case EASY -> "손이 느리고 가끔 실수합니다. 홀드를 쓰지 않습니다.";
            case NORMAL -> "보통 빠르기로 두고, 홀드를 씁니다.";
            case HARD -> "빠르고 실수하지 않으며, 다음 블럭까지 보고 둡니다.";
        };
    }
}
