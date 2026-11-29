package com.tetr11s.net.flow;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import org.junit.jupiter.api.Test;

import com.tetr11s.game.Board;
import com.tetr11s.game.BoardSnapshot;
import com.tetr11s.game.Difficulty;
import com.tetr11s.game.battle.BattleMode;
import com.tetr11s.game.battle.GarbageLine;
import com.tetr11s.game.battle.TestLines;
import com.tetr11s.game.controller.GameAction;
import com.tetr11s.game.tetromino.Tetromino;
import com.tetr11s.net.Connection;
import com.tetr11s.net.Message;
import com.tetr11s.net.session.GuestSession;
import com.tetr11s.net.session.HostSession;
import com.tetr11s.net.session.Session;
import com.tetr11s.net.session.SessionListener;
import com.tetr11s.net.session.SessionListener.Outcome;
import com.tetr11s.net.session.SessionSettings;

/**
 * P2P 대전 한 판(P2PBattle)을 실제 세션 두 개로 확인한다
 *
 * 서버 세션과 클라이언트 세션을 127.0.0.1로 잇고, 세션에서 온 일은 P2P 흐름 담당처럼 대전에 넘긴다
 * 시간(ms)은 테스트가 직접 정해서 넘긴다 (대전 화면이라면 매 프레임 지금 시각을 넘긴다)
 */
class P2PBattleTest {

    private static final long WAIT_MS = 5_000;
    private static final InetAddress LOOPBACK = InetAddress.getLoopbackAddress();
    // 빠른 세션: 카운트다운 0.1초, 무승부 판정 0.15초, 시간제한 0.4초
    private static final SessionSettings FAST = new SessionSettings(10, 50, 4, 200, 150, 300, 1_000, 100, 150, 400);

    private final ExecutorService fx = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "test-fx");
        thread.setDaemon(true);
        return thread;
    });
    private final List<AutoCloseable> toClose = new CopyOnWriteArrayList<>();
    private final Player host = new Player();
    private final Player guest = new Player();

    @AfterEach
    void cleanUp() throws Exception {
        onFx(() -> {
            if (host.session != null) {
                host.session.leave();
                guest.session.leave();
            }
        });
        for (AutoCloseable resource : toClose) {
            resource.close();
        }
        fx.shutdownNow();
    }

    // ---------- 시작 ----------

    @Test
    void 서버와_클라이언트는_같은_블럭_순서로_시작한다() throws Exception {
        startBattle(BattleMode.NORMAL);

        assertEquals(fxGet(() -> dropAll(host.battle, 5)), fxGet(() -> dropAll(guest.battle, 5)));
        assertEquals(Difficulty.NORMAL, fxGet(() -> guest.battle.difficulty()));   // 서버의 난이도
    }

    @Test
    void 내_화면은_상대에게_보이고_다음_판에서는_지난_판의_상대_화면을_보여_주지_않는다() throws Exception {
        startBattle(BattleMode.NORMAL);
        // 서버 게임이 먼저 시작돼서, 서버의 첫 화면이 클라이언트 대전이 만들어지기 전에 올 수도 있다
        awaitFx(() -> guest.battle.peer() != null, "시작하자마자 서버 화면이 클라이언트에 보임");

        onFx(() -> host.battle.press(GameAction.HARD_DROP, 1));
        int hostScore = fxGet(() -> host.battle.game().getScore());
        awaitFx(() -> guest.battle.peer() != null && guest.battle.peer().score() == hostScore,
                "서버 화면이 클라이언트에 보임");

        // 서버가 기권해서 이번 판을 끝내고, 둘 다 다시 준비한다
        onFx(() -> host.battle.escape());
        awaitOutcome(guest, Outcome.WIN);
        P2PBattle first = fxGet(() -> guest.battle);
        onFx(() -> guest.session.setReady(true));
        awaitFx(() -> host.lobby.guestReady(), "클라이언트 준비가 서버에 전달됨");
        onFx(() -> host.session.setReady(true));

        awaitFx(() -> guest.battle != first, "다음 판이 시작됨");
        assertNull(guest.peerAtCountdown, "카운트다운 때 지난 판의 서버 화면은 보이지 않음");
        awaitFx(() -> guest.battle.peer() != null && guest.battle.peer().score() == 0, "새 판의 서버 화면이 보임");
    }

    // ---------- 공격 ----------

    @Test
    void 두_줄을_지우면_반짝인_뒤_지워지고_상대에게_공격한다() throws Exception {
        startBattle(BattleMode.NORMAL);

        onFx(() -> {
            fillBottomRows(host.battle, 2);
            host.battle.press(GameAction.HARD_DROP, 1);
        });
        assertTrue(fxGet(() -> host.battle.isFlashOn()), "지울 줄이 반짝인다");
        awaitFx(() -> guest.battle.game().getIncomingGarbage().size() == 2, "공격 두 줄이 클라이언트에 감");

        onFx(() -> host.battle.frame(1_000));   // 줄 삭제 연출(0.4초)이 끝남
        assertFalse(fxGet(() -> host.battle.game().isClearing()));
        assertFalse(fxGet(() -> host.battle.isFlashOn()));
    }

    @Test
    void 받은_공격은_게임_중이고_너비가_맞을_때만_대기열에_넣는다() throws Exception {
        startBattle(BattleMode.NORMAL);
        List<GarbageLine> lines = List.of(TestLines.hole(Board.WIDTH, 3), TestLines.hole(Board.WIDTH, 4));

        onFx(() -> guest.session.sendAttack(lines));
        awaitFx(() -> host.battle.game().getIncomingGarbage().equals(lines), "공격이 서버 대기열에 들어감");

        onFx(() -> host.battle.receiveAttack(List.of(TestLines.hole(Board.WIDTH + 1, 0))));   // 너비가 다름
        assertEquals(2, fxGet(() -> host.battle.game().getIncomingGarbage().size()));

        onFx(() -> {
            host.battle.escape();   // 기권: 이제 게임 중이 아니다
            host.battle.receiveAttack(lines);
        });
        assertEquals(2, fxGet(() -> host.battle.game().getIncomingGarbage().size()));
    }

    // ---------- 승패 ----------

    @Test
    void 게임오버되면_바로_알리고_결과를_본_뒤에만_로비로_가거나_나갈_수_있다() throws Exception {
        startBattle(BattleMode.NORMAL);

        onFx(() -> {
            topOut(host.battle);
            assertEquals(P2PBattle.Phase.WAITING, host.battle.phase());
            // 판정을 기다리는 동안: 키와 Enter·Esc를 받지 않는다
            int score = host.battle.game().getScore();
            host.battle.press(GameAction.HARD_DROP, 10_000);
            host.battle.enter();
            host.battle.escape();
            assertEquals(score, host.battle.game().getScore());
            assertFalse(host.battle.isForfeited());
        });

        awaitOutcome(host, Outcome.LOSE);
        awaitOutcome(guest, Outcome.WIN);
        assertEquals(List.of(), host.exits);

        onFx(() -> host.battle.enter());
        onFx(() -> host.battle.escape());
        assertEquals(List.of("lobby", "leave"), host.exits);
    }

    @Test
    void 상대가_게임오버_화면을_받는다() throws Exception {
        startBattle(BattleMode.NORMAL);

        onFx(() -> topOut(guest.battle));

        awaitFx(() -> host.battle.peer() != null && host.battle.peer().gameOver(), "클라이언트의 게임오버 화면이 보임");
        awaitOutcome(host, Outcome.WIN);
    }

    @Test
    void 기권하면_지고_상대가_이긴다() throws Exception {
        startBattle(BattleMode.NORMAL);

        onFx(() -> {
            guest.battle.escape();
            int score = guest.battle.game().getScore();
            guest.battle.press(GameAction.HARD_DROP, 1);   // 기권한 뒤에는 (아직 쌓을 수 있어도) 키를 받지 않는다
            assertEquals(score, guest.battle.game().getScore());
        });

        assertTrue(fxGet(() -> guest.battle.isForfeited()));
        awaitOutcome(guest, Outcome.LOSE);
        awaitOutcome(host, Outcome.WIN);
        assertEquals(List.of(), guest.exits);   // 기권한 Esc는 나가기가 아니다
    }

    @Test
    void 시간제한_모드는_시간이_끝나면_게임을_멈추고_점수가_높은_쪽이_이긴다() throws Exception {
        startBattle(BattleMode.TIME_LIMIT);
        assertEquals(FAST.timeLimitMs(), fxGet(() -> host.battle.remainingMillis()));

        Thread.sleep(20);
        onFx(() -> {
            host.battle.press(GameAction.HARD_DROP, 1);   // 하드 드롭 점수
            host.battle.frame(5);
        });
        long left = fxGet(() -> host.battle.remainingMillis());
        assertTrue(left > 0 && left < FAST.timeLimitMs(), "남은 시간: " + left);

        awaitOutcome(host, Outcome.WIN);
        awaitOutcome(guest, Outcome.LOSE);
        assertEquals(0, fxGet(() -> host.battle.remainingMillis()));
        assertEquals(0, fxGet(() -> guest.battle.remainingMillis()));

        onFx(() -> {
            host.battle.frame(10_000);   // 로비 상태라 세션은 -1을 주지만, 화면은 0을 그대로 보여 준다
            host.battle.timeUp();        // 결과가 나온 뒤에는 아무 일도 없다
        });
        assertEquals(0, fxGet(() -> host.battle.remainingMillis()));
        assertEquals(P2PBattle.Phase.RESULT, fxGet(() -> host.battle.phase()));
    }

    @Test
    void 시간제한이_아니면_남은_시간이_없고_연결_상태를_기억한다() throws Exception {
        startBattle(BattleMode.ITEM);

        assertEquals(-1, fxGet(() -> host.battle.remainingMillis()));
        assertEquals(BattleMode.ITEM, fxGet(() -> host.battle.mode()));
        assertEquals(-1, fxGet(() -> host.battle.rttMillis()));   // 아직 못 쟀다

        onFx(() -> host.battle.updateNetwork(true, 250));
        assertTrue(fxGet(() -> host.battle.isLagging()));
        assertEquals(250, fxGet(() -> host.battle.rttMillis()));
    }

    // ---------- 도우미 ----------

    /** 접속해서 mode로 둘 다 준비하고, 양쪽 대전이 시작될 때까지 간다 */
    private void startBattle(BattleMode mode) throws Exception {
        ServerSocket listening = new ServerSocket(0, 1, LOOPBACK);
        toClose.add(listening);
        CompletableFuture<Connection> accepted = CompletableFuture.supplyAsync(() -> {
            try {
                return Connection.open(listening.accept());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        Connection guestConnection = Connection.open(new Socket(LOOPBACK, listening.getLocalPort()));
        Connection hostConnection = accepted.get(WAIT_MS, TimeUnit.MILLISECONDS);
        toClose.add(hostConnection::close);
        toClose.add(guestConnection::close);

        HostSession hostSession = new HostSession(hostConnection, Difficulty.NORMAL, FAST, host, fx);
        onFx(() -> {
            host.session = hostSession;
            guest.session = new GuestSession(guestConnection, FAST, guest, fx);
            host.session.start();
            guest.session.start();
            hostSession.setMode(mode);
        });
        awaitFx(() -> guest.lobby != null && guest.lobby.mode() == mode, "모드가 클라이언트에 전달됨");
        onFx(() -> guest.session.setReady(true));
        awaitFx(() -> host.lobby.guestReady(), "클라이언트 준비가 서버에 전달됨");
        onFx(() -> host.session.setReady(true));
        awaitFx(() -> host.battle != null && guest.battle != null, "양쪽 대전이 시작됨");
    }

    /** 하드 드롭을 count번 하면서 나온 블럭 종류를 모은다 */
    private static List<Tetromino> dropAll(P2PBattle battle, int count) {
        List<Tetromino> types = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            types.add(battle.game().getCurrent().type());
            battle.press(GameAction.HARD_DROP, i);
            battle.release(GameAction.HARD_DROP, i);
        }
        return types;
    }

    /** 맨 아래 rows줄을 꽉 채운다 (블럭을 떨어뜨리면 그 줄들이 지워진다) */
    private static void fillBottomRows(P2PBattle battle, int rows) {
        Board board = battle.game().getBoard();
        for (int row = Board.HEIGHT - rows; row < Board.HEIGHT; row++) {
            for (int col = 0; col < Board.WIDTH; col++) {
                board.fillCell(row, col, Tetromino.T, null);
            }
        }
    }

    /** 가운데에 계속 하드 드롭해서 더 쌓을 수 없게 만든다 */
    private static void topOut(P2PBattle battle) {
        for (int i = 0; i < 100 && battle.phase() == P2PBattle.Phase.PLAYING; i++) {
            battle.press(GameAction.HARD_DROP, i);
            battle.release(GameAction.HARD_DROP, i);
        }
        if (!battle.game().isGameOver()) {
            throw new AssertionError("게임오버가 되지 않음");
        }
    }

    private void awaitOutcome(Player player, Outcome expected) throws Exception {
        awaitFx(() -> player.battle.outcome() != null, "결과가 옴");
        assertEquals(expected, fxGet(() -> player.battle.outcome()));
        assertEquals(P2PBattle.Phase.RESULT, fxGet(() -> player.battle.phase()));
    }

    private void awaitFx(Callable<Boolean> condition, String description) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(WAIT_MS);
        while (!fxGet(condition)) {
            if (System.nanoTime() > deadline) {
                fail("기다렸지만 오지 않음: " + description);
            }
            Thread.sleep(5);
        }
    }

    private void onFx(Runnable task) throws Exception {
        fx.submit(task).get(WAIT_MS, TimeUnit.MILLISECONDS);
    }

    private <T> T fxGet(Callable<T> task) throws Exception {
        return fx.submit(task).get(WAIT_MS, TimeUnit.MILLISECONDS);
    }

    /** 한쪽: 세션에서 온 일을 P2P 흐름 담당처럼 대전에 넘기고, 결과 뒤에 고른 것을 기록한다 */
    private static final class Player implements SessionListener, P2PBattle.Listener {

        Session session;
        Message.LobbyState lobby;
        volatile BoardSnapshot peerAtCountdown;   // 카운트다운이 시작될 때 세션이 돌려준 상대 화면
        P2PBattle battle;
        final List<String> exits = new CopyOnWriteArrayList<>();

        @Override
        public void onLobby(Message.LobbyState state) {
            lobby = state;
        }

        @Override
        public void onCountdown(Message.Start countdown) {
            peerAtCountdown = session.peerSnapshot();
        }

        @Override
        public void onGameStart(Message.Start gameStart) {
            battle = new P2PBattle(session, gameStart, this);
            battle.start(0);
        }

        @Override
        public void onAttack(List<GarbageLine> lines) {
            battle.receiveAttack(lines);
        }

        @Override
        public void onTimeUp() {
            battle.timeUp();
        }

        @Override
        public void onResult(Outcome outcome) {
            battle.finish(outcome);
        }

        @Override
        public void onNetworkStatus(boolean lagging, long rttMillis, long silentMillis) {
        }

        @Override
        public void onEnded(End reason) {
        }

        @Override
        public void onBackToLobby() {
            exits.add("lobby");
        }

        @Override
        public void onLeave() {
            exits.add("leave");
        }
    }
}