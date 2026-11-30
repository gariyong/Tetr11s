package com.tetr11s.game.controller;

import java.util.Objects;
import java.util.Optional;

import com.tetr11s.game.ai.AiDriver;
import com.tetr11s.game.ai.AiProfile;
import com.tetr11s.game.battle.BattleManager;
import com.tetr11s.game.battle.BattleMode;
import com.tetr11s.game.view.BattleView;
import com.tetr11s.settings.KeyBindings;

import javafx.animation.AnimationTimer;
import javafx.application.Platform;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;

/**
 * 로컬 2인 대전의 게임 루프(AnimationTimer 1개)와 2인 키 입력 라우팅을 담당한다.
 *
 * 싱글 모드와 동일하게 대전 중 ESC를 누르면 일시정지(PAUSED)되고,
 * 일시정지 상태에서 Enter를 누르면 재개, ESC를 한 번 더 누르면 시작 메뉴로 종료한다.
 * 대전 종료 후에는 승자를 표시하고, 스코어보드 기록 없이 일반 게임 종료와 동일하게
 * 다시 대전 / 시작 메뉴로 / 게임 종료를 선택할 수 있다.
 */
public class BattleController {

    // 대전 종료 직후 눌려 있던 조작 키(특히 P2 하드드롭 Enter)가 결과 메뉴를 바로 실행하는 것을 막는다
    private static final long RESULT_INPUT_GUARD_MS = 350L;

    private final BattleManager battle;
    private final BattleView view;
    private final BattleKeyBindings bindings;
    private final KeyBindings playerKeys;
    private final Runnable onExit;
    private final Runnable onRestart;
    private final Runnable onQuitApp;

    private final PlayerRunner player1;
    private final PlayerRunner player2;
    private final AiDriver bot;
    private final AnimationTimer gameLoop;

    private long lastFrameMs;
    private boolean paused;
    private boolean finishedShown;
    private long finishedAtMs;

    public BattleController(BattleManager battle, BattleView view, BattleKeyBindings bindings,
                            Runnable onExit, Runnable onRestart) {
        this(battle, view, bindings, onExit, onRestart, Platform::exit);
    }

    public BattleController(BattleManager battle, BattleView view, BattleKeyBindings bindings,
                            Runnable onExit, Runnable onRestart, Runnable onQuitApp) {
        this(battle, view, bindings, onExit, onRestart, onQuitApp, null, null);
    }

    /**
     * @param botProfile AI 대전이면 봇의 세기, 2인 대전이면 null
     * @param playerKeys AI 대전이면 사람이 쓰는 싱글 모드 키, 2인 대전이면 null
     */
    public BattleController(BattleManager battle, BattleView view, BattleKeyBindings bindings,
                            Runnable onExit, Runnable onRestart, Runnable onQuitApp, AiProfile botProfile, KeyBindings playerKeys) {
        if ((botProfile == null) != (playerKeys == null)) {
            throw new IllegalArgumentException("AI 대전에는 botProfile과 playerKeys가 둘 다 필요함");
        }
        
        this.battle = Objects.requireNonNull(battle, "battle");
        this.view = Objects.requireNonNull(view, "view");
        this.bindings = Objects.requireNonNull(bindings, "bindings");
        this.onExit = Objects.requireNonNull(onExit, "onExit");
        this.onRestart = Objects.requireNonNull(onRestart, "onRestart");
        this.onQuitApp = Objects.requireNonNull(onQuitApp, "onQuitApp");

        this.view.setResultMenuActions(this.onRestart, this.onExit, this.onQuitApp);

        this.player1 = new PlayerRunner(battle.getPlayer1());
        this.player2 = new PlayerRunner(battle.getPlayer2());
        this.bot = botProfile == null ? null : new AiDriver(player2, botProfile);
        this.playerKeys = playerKeys;

        this.gameLoop = new AnimationTimer() {
            @Override
            public void handle(long now) {
                onFrame(nowMillis());
            }
        };
    }

    public void start() {
        battle.start();
        paused = false;
        finishedShown = false;
        finishedAtMs = 0L;
        view.setResultMenuSelection(0);
        long now = nowMillis();
        lastFrameMs = now;
        player1.reset(now);
        player2.reset(now);
        if (bot != null) bot.reset(now);
        syncAndRefresh();
        gameLoop.start();
    }

    public void stop() {
        gameLoop.stop();
        paused = false;
        finishedShown = false;
        player1.clearKeys();
        player2.clearKeys();
    }

    public void onKeyPressed(KeyEvent event) {
        KeyCode code = event.getCode();

        // 1. 대전 종료 상태: ↑↓ 메뉴 이동, Enter 확인, Esc 시작 메뉴로
        if (battle.isFinished()) {
            event.consume();
            if (!finishedShown) {
                markFinished(nowMillis());
            }
            if (nowMillis() - finishedAtMs < RESULT_INPUT_GUARD_MS) {
                return;
            }
            switch (code) {
                case UP -> view.moveResultMenuSelection(-1);
                case DOWN -> view.moveResultMenuSelection(1);
                case ENTER -> view.activateSelectedResultAction();
                default -> {
                    if(isQuitKey(code)) onExit.run();
                }
            }
            return;
        }

        // 2. 일시정지 상태: ESC 한 번 더 → 시작 메뉴로 종료, ENTER 또는 P → 계속하기
        if (paused) {
            event.consume();
            if (isQuitKey(code)) {
                onExit.run();
            } else if (isResumeKey(code)) {
                resumeBattle();
            }
            return;
        }

        // 3. 진행 중: ESC → 일시정지 (싱글 모드와 동일한 2단계 종료 흐름)
        if (isPauseKey(code)) {
            event.consume();
            pauseBattle();
            return;
        }

        inputFor(code).ifPresent(input -> {
            event.consume();
            PlayerRunner runner = runnerFor(input.player());
            long now = nowMillis();
            if (runner.onPress(input.action(), now)) {
                battle.update(0);
                if (battle.isFinished()) {
                    markFinished(now);
                }
                syncAndRefresh();
            }
        });
    }

    public void onKeyReleased(KeyEvent event) {
        inputFor(event.getCode()).ifPresent(input ->
                runnerFor(input.player()).onRelease(input.action(), nowMillis()));
    }

    /** 창 포커스를 잃으면 키를 뗀 신호가 오지 않으므로 양쪽 플레이어 키를 모두 초기화한다. */
    public void releaseAllKeys() {
        player1.clearKeys();
        player2.clearKeys();
    }

    private void pauseBattle() {
        paused = true;
        player1.cancelRepeats();
        player2.cancelRepeats();
        syncAndRefresh();
    }

    private void resumeBattle() {
        long now = nowMillis();
        paused = false;
        lastFrameMs = now;
        player1.syncDropClock(now);
        player2.syncDropClock(now);
        player1.clearKeys();
        player2.clearKeys();
        if (bot != null) bot.reset(now);
        syncAndRefresh();
    }

    private void onFrame(long now) {
        if (battle.isFinished() || paused) {
            lastFrameMs = now;
            player1.syncDropClock(now);
            player2.syncDropClock(now);
            return;
        }

        long elapsed = Math.max(0L, now - lastFrameMs);
        lastFrameMs = now;

        boolean changed1 = player1.step(now, elapsed);
        boolean botActed = bot != null && bot.step(now);
        boolean changed2 = player2.step(now, elapsed) || botActed;

        // 두 플레이어를 모두 진행시킨 직후 승패·제한시간을 판정한다 (동시 게임오버 → 무승부)
        battle.update(elapsed);

        if (battle.isFinished()) {
            markFinished(now);
            syncAndRefresh();
            return;
        }

        if (changed1 || changed2 || battle.getMode() == BattleMode.TIME_LIMIT) {
            syncAndRefresh();
        }
    }

    private void markFinished(long now) {
        if (!finishedShown) {
            finishedShown = true;
            finishedAtMs = now;
            view.setResultMenuSelection(0);
        }
        player1.clearKeys();
        player2.clearKeys();
    }

    private PlayerRunner runnerFor(int player) {
        return player == 1 ? player1 : player2;
    }

    private void syncAndRefresh() {
        view.setPaused(paused);
        view.player1View().setLineClearFlash(player1.isFlashOn());
        view.player2View().setLineClearFlash(player2.isFlashOn());
        view.refresh();
    }

    private static long nowMillis() {
        return System.nanoTime() / 1_000_000;
    }

    private Optional<PlayerInput> inputFor(KeyCode code) {
        if (playerKeys == null) {
            return bindings.inputFor(code);
        }
        GameAction action = playerKeys.actionFor(code);
        if (action == null || action == GameAction.PAUSE || action == GameAction.QUIT) {
            return Optional.empty();
        }
        return Optional.of(new PlayerInput(1, action));
    }

    private boolean isPauseKey(KeyCode code) {    // 진행 중: 일시정지 키 또는 종료 키 → 일시정지
        if (playerKeys == null) return code == KeyCode.ESCAPE;
        GameAction action = playerKeys.actionFor(code);
        return action == GameAction.PAUSE || action == GameAction.QUIT;
    }

    private boolean isResumeKey(KeyCode code) {   // 일시정지 중: 일시정지 키 → 계속하기
        if (playerKeys == null) return code == KeyCode.ENTER || code == KeyCode.P;
        return playerKeys.actionFor(code) == GameAction.PAUSE;
    }

    private boolean isQuitKey(KeyCode code) {     // 일시정지·결과: 종료 키 → 시작 메뉴
        if (playerKeys == null) return code == KeyCode.ESCAPE;
        return playerKeys.actionFor(code) == GameAction.QUIT;
    }
}
