package com.tetr11s.game.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import com.tetr11s.game.controller.GameAction;
import com.tetr11s.game.tetromino.Block;
import com.tetr11s.game.tetromino.Tetromino;

/**
 * 두뇌(AiPlanner)가 정한 이번 블럭의 계획.
 *
 * 두 가지 중 하나다.
 * - 홀드 계획: 홀드만 한다. 홀드하면 블럭이 바뀌므로, 새로 나온 블럭으로 다시 계획한다.
 * - 놓기 계획: 시계 방향 회전 rotations번 → 좌우로 shift칸(음수는 왼쪽) → 하드드롭.
 *   landing은 이 순서대로 눌렀을 때 블럭이 고정될 자리다.
 *
 * @param hold      홀드 계획인가
 * @param rotations 시계 방향 회전 횟수 (0~3)
 * @param shift     좌우 이동 칸 수 (음수는 왼쪽, 양수는 오른쪽)
 * @param landing   하드드롭으로 고정될 자리 (홀드 계획이면 null)
 */
public record AiPlan(boolean hold, int rotations, int shift, Block landing) {

    public AiPlan {
        if (hold) {
            if (rotations != 0 || shift != 0 || landing != null) {
                throw new IllegalArgumentException("홀드 계획에는 회전·이동·도착 자리가 없어야 함");
            }
        } else {
            Objects.requireNonNull(landing, "landing");
            if (rotations < 0 || rotations >= Tetromino.ROTATION_COUNT) {
                throw new IllegalArgumentException("회전 횟수는 0~3: " + rotations);
            }
        }
    }

    /** 홀드만 하고, 새로 나온 블럭으로 다시 계획한다. */
    static AiPlan holdFirst() {
        return new AiPlan(true, 0, 0, null);
    }

    /** 회전 → 좌우 이동 → 하드드롭 */
    static AiPlan place(int rotations, int shift, Block landing) {
        return new AiPlan(false, rotations, shift, landing);
    }

    /** 이 계획대로 누를 동작 순서 */
    public List<GameAction> actions() {
        if (hold) {
            return List.of(GameAction.HOLD);
        }
        List<GameAction> actions = new ArrayList<>();
        for (int i = 0; i < rotations; i++) {
            actions.add(GameAction.ROTATE_CW);
        }
        GameAction move = shift < 0 ? GameAction.MOVE_LEFT : GameAction.MOVE_RIGHT;
        for (int i = 0; i < Math.abs(shift); i++) {
            actions.add(move);
        }
        actions.add(GameAction.HARD_DROP);
        return List.copyOf(actions);
    }
}
