package com.tetr11s.net.flow;

import java.util.List;
import java.util.Objects;

import com.tetr11s.game.BoardSnapshot;
import com.tetr11s.game.Difficulty;
import com.tetr11s.game.GameManager;
import com.tetr11s.game.battle.BattleManager;
import com.tetr11s.game.battle.BattleMode;
import com.tetr11s.game.battle.GarbageLine;
import com.tetr11s.game.controller.GameAction;
import com.tetr11s.game.controller.PlayerRunner;
import com.tetr11s.net.Message;
import com.tetr11s.net.session.Session;
import com.tetr11s.net.session.SessionListener;

/**
 * P2P 대전 한 판: 내 게임을 진행하고, 세션으로 상대와 주고받는다 (JavaFX 없음)
 *
 * 대전 화면은 매 프레임 frame()을 부르고 누른 키를 넘긴 뒤, 여기 있는 상태를 읽어서 그리기만 한다
 * 세션에서 온 일(공격, 시간 종료, 결과, 연결 상태)은 P2P 흐름 담당(P2PFlow)이 넘겨준다
 *
 * - 내 게임은 서버가 정한 모드·난이도·seed로 만든다 (로컬 대전과 같은 방식이라 양쪽 블럭 순서가 같다)
 * - 내 화면이 바뀌면 스냅샷을 보내고, 내가 지운 줄은 공격으로 보낸다. 받은 공격은 내 대기열에 넣는다
 * - 내 게임이 끝나면(또는 기권하면) 바로 알리고, 결과가 올 때까지 상대 화면을 계속 보여 준다
 * - 시간제한 모드: 시간이 끝나면 내 게임을 멈추고 최종 점수를 낸다
 * - 일시정지는 없다. Esc는 게임 중에는 기권, 결과를 볼 때는 나가기. 결과를 볼 때 Enter는 로비로 돌아가기
 *
 * 스레드 규칙: 모든 메서드는 화면 스레드에서 부른다 (세션과 같다)
 */
public final class P2PBattle {

    /** 한 판의 진행 단계 */
    public enum Phase {
        /** 게임 중 */
        PLAYING,
        /** 내 게임은 끝남 (게임오버, 기권, 시간 종료). 서버의 판정을 기다린다 */
        WAITING,
        /** 결과가 나옴. Enter(로비로) 또는 Esc(나가기)를 기다린다 */
        RESULT
    }

    /** 결과를 본 뒤 플레이어가 고른 것 (P2P 흐름 담당이 받는다) */
    public interface Listener {

        /** Enter: 로비로 돌아간다 */
        void onBackToLobby();

        /** Esc: 대전을 나간다 */
        void onLeave();
    }

    private final Session session;
    private final Message.Start setup;              // 서버가 정한 이번 판 설정 (모드, 난이도, seed, 제한 시간)
    private final Listener listener;
    private final GameManager game;
    private final PlayerRunner runner;

    private Phase phase = Phase.PLAYING;
    private boolean forfeited;
    private SessionListener.Outcome outcome;        // 결과가 나오기 전에는 null
    private BoardSnapshot lastSent;                 // 마지막으로 보낸 내 화면 (같은 화면을 또 보내지 않으려고)
    private long lastFrameMs;
    private long remainingMillis;
    private boolean lagging;
    private long rttMillis = -1;

    public P2PBattle(Session session, Message.Start setup, Listener listener) {
        this.session = Objects.requireNonNull(session, "session");
        this.setup = Objects.requireNonNull(setup, "setup");
        this.listener = Objects.requireNonNull(listener, "listener");
        this.game = BattleManager.createPlayer(setup.mode(), setup.difficulty(), setup.seed());
        this.runner = new PlayerRunner(game);
        this.remainingMillis = setup.timeLimitMs();
        game.setOnAttack(session::sendAttack);   // 2줄 이상 지우면 상대에게 공격
    }

    // ----- 대전 화면이 부르는 것 -----

    /** 게임을 시작한다 (대전 화면이 뜰 때 한 번) */
    public void start(long nowMs) {
        game.start();
        runner.reset(nowMs);
        lastFrameMs = nowMs;
        afterChange();
    }

    /** 매 프레임: 내 게임을 진행시키고 남은 시간을 갱신한다 */
    public void frame(long nowMs) {
        long elapsed = Math.max(0, nowMs - lastFrameMs);
        lastFrameMs = nowMs;
        long left = session.remainingMillis();   // 게임 중이 아니면 -1: 마지막 값을 그대로 둔다
        if (left >= 0) {
            remainingMillis = left;
        }
        if (phase == Phase.PLAYING) {
            runner.step(nowMs, elapsed);
            afterChange();
        }
    }

    /** 게임 키를 눌렀다 (게임 중에만 받는다) */
    public void press(GameAction action, long nowMs) {
        if (phase == Phase.PLAYING && runner.onPress(action, nowMs)) {
            afterChange();
        }
    }

    /** 게임 키를 뗐다 */
    public void release(GameAction action, long nowMs) {
        runner.onRelease(action, nowMs);
    }

    /** 창이 포커스를 잃음: 키를 뗀 신호가 오지 않으므로 모두 뗀 것으로 한다 */
    public void releaseKeys() {
        runner.clearKeys();
    }

    /** Esc: 게임 중이면 기권, 결과를 보는 중이면 나가기 (판정을 기다리는 동안은 무시) */
    public void escape() {
        if (phase == Phase.PLAYING) {
            forfeited = true;
            stopMyGame();
            session.gameOver(game.getScore());
        } else if (phase == Phase.RESULT) {
            listener.onLeave();
        }
    }

    /** Enter: 결과를 보는 중이면 로비로 돌아간다 */
    public void enter() {
        if (phase == Phase.RESULT) {
            listener.onBackToLobby();
        }
    }

    // ----- P2P 흐름 담당이 넘겨주는 것 (세션에서 온 일) -----

    /** 상대의 공격: 내 대기열에 넣는다 (게임 중에만, 줄 너비가 내 보드와 같을 때만) */
    public void receiveAttack(List<GarbageLine> lines) {
        int width = game.getBoard().width();
        if (phase == Phase.PLAYING && lines.stream().allMatch(line -> line.width() == width)) {
            game.receiveGarbage(lines);
        }
    }

    /** 시간 종료: 내 게임을 멈추고 최종 점수를 낸다 (내 게임이 먼저 끝났어도 낸다) */
    public void timeUp() {
        if (phase == Phase.RESULT) {
            return;
        }
        stopMyGame();
        remainingMillis = 0;
        session.submitFinalScore(game.getScore());
    }

    /** 서버의 판정이 나옴 (상대가 먼저 끝나면 내가 게임 중일 때 올 수도 있다) */
    public void finish(SessionListener.Outcome result) {
        outcome = Objects.requireNonNull(result, "result");
        phase = Phase.RESULT;
        runner.clearKeys();
    }

    /** 연결 상태 (핑 주기마다) */
    public void updateNetwork(boolean lagging, long rttMillis) {
        this.lagging = lagging;
        this.rttMillis = rttMillis;
    }

    // ----- 화면이 그릴 때 읽는 것 -----

    /** 내 게임 (보드, 홀드, 다음 블럭, 점수) */
    public GameManager game() {
        return game;
    }

    /** 내 보드에서 지울 줄을 흰색으로 반짝일 차례인가 */
    public boolean isFlashOn() {
        return runner.isFlashOn();
    }

    /** 상대의 최신 화면. 이번 판의 화면을 아직 받지 못했으면 null (지난 판 화면은 세션이 걸러 준다) */
    public BoardSnapshot peer() {
        return session.peerSnapshot();
    }

    public BattleMode mode() {
        return setup.mode();
    }

    public Difficulty difficulty() {
        return setup.difficulty();
    }

    public Phase phase() {
        return phase;
    }

    /** 내가 기권했는가 */
    public boolean isForfeited() {
        return forfeited;
    }

    /** 나 기준 결과 (결과가 나오기 전에는 null) */
    public SessionListener.Outcome outcome() {
        return outcome;
    }

    /** 시간제한 모드의 남은 시간(ms). 다른 모드는 -1 */
    public long remainingMillis() {
        return setup.mode() == BattleMode.TIME_LIMIT ? remainingMillis : -1;
    }

    public boolean isLagging() {
        return lagging;
    }

    /** 최근 평균 왕복 시간 (아직 못 쟀으면 -1) */
    public long rttMillis() {
        return rttMillis;
    }

    // ----- 내부 처리 -----

    // 내 게임이 바뀌었을 수 있을 때 (게임 중에만): 바뀐 화면을 보내고, 방금 게임오버됐으면 알린다
    private void afterChange() {
        BoardSnapshot now = BoardSnapshot.of(game);
        if (!now.equals(lastSent)) {
            session.sendSnapshot(now);
            lastSent = now;
        }
        if (game.isGameOver()) {
            stopMyGame();
            session.gameOver(game.getScore());
        }
    }

    // 내 게임을 더 진행하지 않는다 (판정은 서버가 한다)
    private void stopMyGame() {
        phase = Phase.WAITING;
        runner.clearKeys();
    }
}