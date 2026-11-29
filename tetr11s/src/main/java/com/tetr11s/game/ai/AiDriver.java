package com.tetr11s.game.ai;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import com.tetr11s.game.GameManager;
import com.tetr11s.game.controller.GameAction;
import com.tetr11s.game.controller.PlayerRunner;
import com.tetr11s.game.tetromino.Block;

/**
 * AI 대전 봇의 손: 두뇌(AiPlanner)가 고른 자리까지 사람처럼 한 동작씩 누른다.
 *
 * 컨트롤러가 매 프레임 step(now)를 부르면
 * 1. 새 블럭이 나오면 한 간격(actionIntervalMs)만큼 기다린다 (생각하는 시간)
 * 2. 그때의 블럭 위치에서 계획을 세운다 (기다리는 사이 내려온 위치 기준)
 * 3. 계획한 동작을 간격마다 하나씩 누른다. 마지막은 하드드롭이다
 *
 * 누르는 건 PlayerRunner.onPress / onRelease를 그대로 쓴다. 키보드로 누른 것과 똑같이 처리되므로
 * 하드드롭·홀드 뒤 자동 낙하 시계 초기화도 PlayerRunner가 한다. 누르자마자 떼므로 반복 입력은 생기지 않는다.
 *
 * 계획대로 안 될 때
 * - 중력이 먼저 블럭을 고정해서 블럭이 바뀌면: 남은 동작을 버리고 새 블럭으로 처음부터 다시 한다
 * - 동작이 막히면 (무게추 아이템, 내려오는 사이 길이 막힌 경우 등): 지금 위치에서 다시 계획한다.
 *   한 블럭에서 MAX_FAILURES번 막히면 더 계획하지 않고 그 자리에서 하드드롭한다
 *
 * JavaFX를 쓰지 않으므로 가짜 시간으로 테스트할 수 있다.
 */
public final class AiDriver {

    /** 한 블럭에서 동작이 이만큼 막히면 그 자리에서 하드드롭한다. */
    static final int MAX_FAILURES = 2;

    private final PlayerRunner runner;
    private final AiPlanner planner;
    private final long actionIntervalMs;

    private final Deque<GameAction> pending = new ArrayDeque<>();
    private Block lastSeen;      // 마지막으로 본 조작 중인 블럭 (블럭이 바뀌었는지 알아내는 데 쓴다)
    private long lastActionMs;   // 마지막으로 누른 시각. 새 블럭이면 그 블럭을 처음 본 시각
    private int failures;        // 지금 블럭에서 동작이 막힌 횟수

    /** 난이도별 세기로 봇을 만든다. */
    public AiDriver(PlayerRunner runner, AiProfile profile) {
        this(runner, new AiPlanner(profile), profile.actionIntervalMs());
    }

    /**
     * @param runner           봇이 조작할 플레이어 (대전에서는 플레이어 2)
     * @param planner          놓을 자리를 고르는 두뇌
     * @param actionIntervalMs 동작 하나를 누르는 간격(ms)
     */
    public AiDriver(PlayerRunner runner, AiPlanner planner, long actionIntervalMs) {
        this.runner = Objects.requireNonNull(runner, "runner");
        this.planner = Objects.requireNonNull(planner, "planner");
        if (actionIntervalMs <= 0) {
            throw new IllegalArgumentException("동작 간격은 0보다 커야 함: " + actionIntervalMs);
        }
        this.actionIntervalMs = actionIntervalMs;
    }

    /** 대전 시작·재시작·일시정지 해제 때 부른다. 남은 동작을 버리고 지금부터 다시 센다. */
    public void reset(long nowMs) {
        pending.clear();
        lastSeen = null;
        lastActionMs = nowMs;
        failures = 0;
    }

    /**
     * 한 프레임만큼 봇을 진행시킨다. 동작은 한 번에 하나만 누른다.
     *
     * @param nowMs 현재 단조 시각(ms). PlayerRunner.step에 넘기는 시각과 같은 기준이어야 한다
     * @return 동작을 눌러서 게임 상태가 바뀌었으면 true (화면을 다시 그려야 한다)
     */
    public boolean step(long nowMs) {
        GameManager game = runner.game();
        Block current = game.getCurrent();

        // 조작할 블럭이 없다 (줄 삭제 중, 게임오버). 다음 블럭이 나오면 처음부터 다시 한다
        if (game.isGameOver() || game.isPaused() || game.isClearing() || current == null) {
            pending.clear();
            lastSeen = null;
            return false;
        }

        // 내가 누르지 않았는데 블럭이 바뀌었다 = 새 블럭 (처음 보는 블럭, 중력으로 고정된 뒤 나온 블럭)
        if (!isSamePiece(lastSeen, current)) {
            startNewPiece(nowMs);
        }
        lastSeen = current;

        if (nowMs - lastActionMs < actionIntervalMs) {
            return false;
        }

        if (pending.isEmpty()) {
            if (failures >= MAX_FAILURES) {
                pending.add(GameAction.HARD_DROP);   // 계속 막히면 더 고민하지 않고 그 자리에 놓는다
            } else {
                Optional<AiPlan> plan = planner.plan(game);
                if (plan.isEmpty()) {
                    return false;
                }
                pending.addAll(plan.get().actions());
            }
        }

        GameAction action = pending.poll();
        boolean done = press(action, nowMs);
        lastActionMs = nowMs;
        lastSeen = game.getCurrent();   // 내가 움직인 결과는 "블럭이 바뀐 것"으로 치지 않는다

        if (action == GameAction.HARD_DROP || action == GameAction.HOLD) {
            // 블럭이 바뀌었다 (둘 다 계획의 마지막 동작이라 남은 동작은 없다).
            // 홀드 계획은 홀드만 들어 있으므로 다음 차례에 새 블럭으로 다시 계획한다
            failures = 0;
        } else if (!done) {
            // 막혔다: 남은 동작은 이제 맞지 않으니 버리고, 다음 차례에 지금 위치에서 다시 계획한다
            pending.clear();
            failures++;
        }
        return done;
    }

    /** 테스트용: 아직 누르지 않은 동작 */
    List<GameAction> pendingActions() {
        return List.copyOf(pending);
    }

    private void startNewPiece(long nowMs) {
        pending.clear();
        failures = 0;
        lastActionMs = nowMs;   // 새 블럭을 본 순간부터 한 간격 기다린다
    }

    // 키를 눌렀다가 바로 뗀다. 키보드 입력과 같은 길로 처리된다
    private boolean press(GameAction action, long nowMs) {
        boolean done = runner.onPress(action, nowMs);
        runner.onRelease(action, nowMs);
        return done;
    }

    /**
     * 같은 블럭인가. 내가 누르지 않는 동안 블럭이 할 수 있는 건 중력으로 내려가는 것뿐이므로
     * 종류·회전·열·모양이 같고 행만 같거나 커졌으면 같은 블럭으로 본다.
     * 새로 나온 블럭은 맨 위(0행)에서 시작하므로 위로 올라간 것처럼 보인다.
     */
    static boolean isSamePiece(Block before, Block now) {
        return before != null
                && before.type() == now.type()
                && before.rotation() == now.rotation()
                && before.col() == now.col()
                && before.shape().equals(now.shape())
                && now.row() >= before.row();
    }
}