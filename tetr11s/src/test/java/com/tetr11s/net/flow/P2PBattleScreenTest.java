package com.tetr11s.net.flow;

import static com.tetr11s.fx.FxTestSupport.callFx;
import static com.tetr11s.fx.FxTestSupport.flushFx;
import static com.tetr11s.fx.FxTestSupport.hasText;
import static com.tetr11s.fx.FxTestSupport.pressKey;
import static com.tetr11s.fx.FxTestSupport.runFx;
import static com.tetr11s.fx.FxTestSupport.waitUntil;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.tetr11s.app.ScreenManager;
import com.tetr11s.fx.FxTestBase;
import com.tetr11s.game.Difficulty;
import com.tetr11s.game.battle.BattleMode;
import com.tetr11s.game.battle.GarbageLine;
import com.tetr11s.game.view.P2PBattleView;
import com.tetr11s.net.Connection;
import com.tetr11s.net.Message;
import com.tetr11s.net.session.GuestSession;
import com.tetr11s.net.session.HostSession;
import com.tetr11s.net.session.Session;
import com.tetr11s.net.session.SessionListener;
import com.tetr11s.net.session.SessionSettings;

import javafx.application.Platform;
import javafx.scene.Group;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;

/**
 * P2P 대전 화면: 127.0.0.1로 이은 실제 세션 두 개로 한 판을 열고,
 * 서버 쪽 화면(P2PBattleView)과 키 입력(P2PBattleController)을 ScreenManager로 띄워 확인한다.
 * 클라이언트 쪽은 화면 없이 대전만 진행한다
 */
class P2PBattleScreenTest extends FxTestBase {

    private static final long WAIT_MS = 5_000;
    private static final InetAddress LOOPBACK = InetAddress.getLoopbackAddress();
    // 빠른 세션: 카운트다운 0.1초, 무승부 판정 0.15초, 시간제한 0.6초
    private static final SessionSettings FAST = new SessionSettings(10, 50, 4, 200, 150, 300, 1_000, 100, 150, 600);

    private final List<AutoCloseable> toClose = new CopyOnWriteArrayList<>();
    private final Player host = new Player();
    private final Player guest = new Player();

    private Stage stage;
    private ScreenManager screens;

    @BeforeEach
    void openWindow() {
        runFx(() -> {
            stage = new Stage();
            screens = new ScreenManager(stage);
            screens.showStartMenu();
        });
    }

    @AfterEach
    void cleanUp() throws Exception {
        runFx(() -> {
            screens.showStartMenu();   // 대전 루프를 멈춘다
            if (host.session != null) {
                host.session.leave();
            }
            if (guest.session != null) {
                guest.session.leave();
            }
            screens.shutdown();
            stage.close();
        });
        for (AutoCloseable resource : toClose) {
            resource.close();
        }
    }

    /** 세션 둘을 잇고 둘 다 준비해서 한 판을 시작한 뒤, 서버 쪽 대전 화면을 띄운다 */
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

        runFx(() -> {
            HostSession hostSession = new HostSession(hostConnection, Difficulty.NORMAL, FAST, host, Platform::runLater);
            host.session = hostSession;
            guest.session = new GuestSession(guestConnection, FAST, guest, Platform::runLater);
            host.session.start();
            guest.session.start();
            hostSession.setMode(mode);
        });
        waitUntil(() -> guest.lobby != null && guest.lobby.mode() == mode, WAIT_MS, "모드가 클라이언트에 전달됨");
        runFx(() -> guest.session.setReady(true));
        waitUntil(() -> host.lobby != null && host.lobby.guestReady(), WAIT_MS, "클라이언트 준비가 서버에 전달됨");
        runFx(() -> host.session.setReady(true));
        waitUntil(() -> host.battle != null && guest.battle != null, WAIT_MS, "양쪽 대전이 만들어짐");

        runFx(() -> {
            guest.battle.start(System.nanoTime() / 1_000_000);
            screens.showP2PBattle(host.battle);
        });
        flushFx();
    }

    private Parent content() {
        flushFx();
        return callFx(() -> {
            StackPane wrapper = (StackPane) stage.getScene().getRoot();
            Group group = (Group) wrapper.getChildren().get(0);
            return (Parent) group.getChildren().get(0);
        });
    }

    private Scene scene() {
        return callFx(stage::getScene);
    }

    @Test
    void 대전_화면에는_모드와_기권_안내가_보이고_상대_화면이_온다() throws Exception {
        startBattle(BattleMode.NORMAL);

        assertEquals("Tetr11s - P2P 대전 (" + BattleMode.NORMAL.displayName() + ")", callFx(stage::getTitle));
        Parent view = content();
        assertTrue(view instanceof P2PBattleView);
        assertTrue(hasText(view, "P2P 대전 · " + BattleMode.NORMAL.displayName()
                + " (" + Difficulty.NORMAL.displayName() + ")"));
        assertTrue(hasText(view, "Esc : 기권"));
        assertTrue(hasText(view, "VS"));
        waitUntil(() -> host.battle.peer() != null, WAIT_MS, "상대 화면이 옴");
        waitUntil(() -> hasText(view, "연결 좋음") || hasText(view, "랙 발생"), WAIT_MS, "연결 상태 표시");
    }

    @Test
    void 키로_내_블럭을_움직이고_떨어뜨리면_상대에게도_보인다() throws Exception {
        startBattle(BattleMode.NORMAL);
        int col = callFx(() -> host.battle.game().getCurrent().col());

        pressKey(scene(), KeyCode.LEFT);
        assertEquals(col - 1, (int) callFx(() -> host.battle.game().getCurrent().col()));

        pressKey(scene(), KeyCode.P);   // P2P에는 일시정지가 없다
        assertFalse(callFx(() -> host.battle.game().isPaused()));

        pressKey(scene(), KeyCode.SPACE);
        int score = callFx(() -> host.battle.game().getScore());
        assertTrue(score > 0);
        waitUntil(() -> guest.battle.peer() != null && guest.battle.peer().score() == score, WAIT_MS,
                "내 점수가 상대 화면에 보임");
    }

    @Test
    void Esc로_기권하면_결과를_기다리다가_패배를_보여주고_Enter로_로비에_간다() throws Exception {
        startBattle(BattleMode.NORMAL);
        Parent view = content();

        pressKey(scene(), KeyCode.ESCAPE);
        assertTrue(callFx(() -> host.battle.isForfeited()));

        waitUntil(() -> host.battle.outcome() != null, WAIT_MS, "서버의 판정이 옴");
        waitUntil(() -> hasText(view, SessionListener.Outcome.LOSE.message() + " (기권)"), WAIT_MS, "결과 카드");
        assertTrue(hasText(view, "Enter : 로비로     |     Esc : 나가기"));
        assertFalse(hasText(view, "Esc : 기권"));

        pressKey(scene(), KeyCode.ENTER);
        assertEquals(List.of("lobby"), host.exits);
    }

    @Test
    void 결과_화면에서_Esc는_대전을_나간다() throws Exception {
        startBattle(BattleMode.NORMAL);
        runFx(() -> guest.battle.escape());   // 상대가 기권 → 내가 승리
        waitUntil(() -> hasText(content(), SessionListener.Outcome.WIN.message()), WAIT_MS, "승리 카드");

        pressKey(scene(), KeyCode.ESCAPE);
        assertEquals(List.of("leave"), host.exits);
    }

    @Test
    void 시간제한_대전은_남은_시간을_보여주고_끝나면_점수로_판정한다() throws Exception {
        startBattle(BattleMode.TIME_LIMIT);
        Parent view = content();
        pressKey(scene(), KeyCode.SPACE);   // 서버만 점수를 얻는다

        waitUntil(() -> host.battle.outcome() != null, WAIT_MS, "시간 종료 후 판정");
        assertEquals(SessionListener.Outcome.WIN, callFx(() -> host.battle.outcome()));
        waitUntil(() -> hasText(view, "00:00"), WAIT_MS, "남은 시간 0");
    }

    @Test
    void 상대가_보낸_공격은_내_대기열에_쌓인다() throws Exception {
        startBattle(BattleMode.NORMAL);
        boolean[] filled = new boolean[10];
        java.util.Arrays.fill(filled, true);
        filled[0] = false;
        List<GarbageLine> lines = new ArrayList<>(List.of(new GarbageLine(filled), new GarbageLine(filled)));

        runFx(() -> guest.session.sendAttack(lines));
        waitUntil(() -> host.battle.game().getIncomingGarbage().size() == 2, WAIT_MS, "공격 두 줄이 옴");
    }

    /** 한쪽: 세션에서 온 일을 P2P 흐름 담당처럼 대전에 넘기고, 결과 뒤에 고른 것을 기록한다 */
    private static final class Player implements SessionListener, P2PBattle.Listener {

        Session session;
        volatile Message.LobbyState lobby;
        volatile P2PBattle battle;
        final List<String> exits = new CopyOnWriteArrayList<>();

        @Override
        public void onLobby(Message.LobbyState state) {
            lobby = state;
        }

        @Override
        public void onCountdown(Message.Start countdown) {
        }

        @Override
        public void onGameStart(Message.Start gameStart) {
            battle = new P2PBattle(session, gameStart, this);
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
            if (battle != null) {
                battle.updateNetwork(lagging, rttMillis);
            }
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
