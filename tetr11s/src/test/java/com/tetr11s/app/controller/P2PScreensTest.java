package com.tetr11s.app.controller;

import static com.tetr11s.fx.FxTestSupport.callFx;
import static com.tetr11s.fx.FxTestSupport.find;
import static com.tetr11s.fx.FxTestSupport.hasText;
import static com.tetr11s.fx.FxTestSupport.pressKey;
import static com.tetr11s.fx.FxTestSupport.runFx;
import static com.tetr11s.fx.FxTestSupport.waitUntil;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.tetr11s.fx.FxTestBase;
import com.tetr11s.game.battle.BattleMode;
import com.tetr11s.net.flow.JoinView;
import com.tetr11s.net.flow.LobbyView;

import javafx.event.ActionEvent;
import javafx.event.Event;
import javafx.event.EventType;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.stage.Stage;

/**
 * P2P 화면 세 개(서버 대기, 클라이언트 접속, 대기실): FXML을 불러 창에 올리고,
 * P2P 흐름 담당 대신 가짜 리스너를 붙여 키·클릭이 맞는 신호로 바뀌는지와 보여 주는 글자를 확인한다
 */
class P2PScreensTest extends FxTestBase {

    private final List<String> events = new ArrayList<>();
    private Stage stage;
    private Parent root;

    @AfterEach
    void closeWindow() {
        if (stage != null) {
            runFx(stage::close);
        }
    }

    private <T> T load(String fxml) {
        return callFx(() -> {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/com/tetr11s/fxml/" + fxml));
            root = loader.load();
            stage = new Stage();
            stage.setScene(new Scene(root));
            stage.show();
            return loader.getController();
        });
    }

    /** 앞 화면에서 넘어온 키가 바로 실행되지 않게, 이 화면들은 키를 한 번 뗀 뒤부터 받는다 */
    private void releaseOnce() {
        pressKey(root, KeyCode.SHIFT);
    }

    private static MouseEvent mouse(EventType<MouseEvent> type) {
        return new MouseEvent(type, 0, 0, 0, 0, MouseButton.PRIMARY, 1,
                false, false, false, false, true, false, false, false, false, false, null);
    }

    private void click(String text) {
        Label label = find(root, Label.class, l -> text.equals(l.getText()));
        assertNotNull(label, text);
        runFx(() -> Event.fireEvent(label, mouse(MouseEvent.MOUSE_CLICKED)));
    }

    private boolean visible(String text) {
        return callFx(() -> {
            Label label = find(root, Label.class, l -> text.equals(l.getText()));
            for (Node node = label; node != null; node = node.getParent()) {
                if (!node.isVisible()) {
                    return false;
                }
            }
            return label != null;
        });
    }

    // ---------- 서버 대기 ----------

    @Test
    void 서버_대기_화면은_내_주소를_보여준다() {
        P2PHostController host = load("p2p_host.fxml");
        assertTrue(hasText(root, "찾는 중..."));

        runFx(() -> host.showAddresses(List.of()));
        assertTrue(hasText(root, "주소를 찾지 못했습니다"));
        assertTrue(hasText(root, "네트워크(와이파이)에 연결되어 있는지 확인하세요."));

        runFx(() -> host.showAddresses(List.of("192.168.0.2")));
        assertTrue(hasText(root, "192.168.0.2"));
        assertFalse(hasText(root, "안 되면 다른 주소"));

        runFx(() -> host.showAddresses(List.of("192.168.0.2", "10.0.0.5", "172.16.0.9")));
        assertTrue(hasText(root, "안 되면 다른 주소: 10.0.0.5, 172.16.0.9"));

        runFx(() -> host.showStatus("상대를 기다리는 중", false));
        assertTrue(hasText(root, "상대를 기다리는 중"));
        runFx(() -> host.showStatus("포트를 열 수 없습니다", true));
        assertTrue(hasText(root, "! 포트를 열 수 없습니다"), "에러는 색만이 아니라 글자로도 표시");
    }

    @Test
    void 서버_대기_화면의_Esc는_키를_한번_뗀_뒤부터_취소로_받는다() {
        P2PHostController host = load("p2p_host.fxml");
        runFx(() -> host.setOnCancel(() -> events.add("cancel")));

        pressKey(root, KeyCode.ESCAPE);   // 앞 화면에서 누르던 Esc: 누를 때는 아직 무시
        assertEquals(List.of(), events);

        pressKey(root, KeyCode.ESCAPE);
        pressKey(root, KeyCode.A);        // 다른 키는 무시
        assertEquals(List.of("cancel"), events);
    }

    // ---------- 클라이언트 접속 ----------

    private JoinView join() {
        P2PJoinController join = load("p2p_join.fxml");
        runFx(() -> join.setListener(new JoinView.Listener() {
            @Override
            public void onConnect(String input) {
                events.add("connect " + input);
            }

            @Override
            public void onCancel() {
                events.add("cancel");
            }
        }));
        return join;
    }

    private TextField field() {
        return find(root, TextField.class, f -> true);
    }

    private void submit() {
        TextField field = field();
        runFx(() -> field.fireEvent(new ActionEvent()));
    }

    @Test
    void 접속_화면은_최근_주소가_없으면_없다고_보여준다() {
        JoinView join = join();
        runFx(() -> join.showRecent(List.of()));
        assertTrue(hasText(root, "아직 없습니다"));
        assertTrue(hasText(root, "Enter 접속     ↑↓ 최근 주소     Esc 돌아가기"));

        pressKey(root, KeyCode.DOWN);   // 최근 주소가 없으면 아무 일 없다
        assertEquals("", callFx(() -> field().getText()));
    }

    @Test
    void 위아래_키로_최근_주소를_돌아가며_입력칸에_채운다() {
        JoinView join = join();
        runFx(() -> join.showRecent(List.of("192.168.0.12", "192.168.0.30:5000")));

        pressKey(root, KeyCode.DOWN);
        assertEquals("192.168.0.12", callFx(() -> field().getText()));
        pressKey(root, KeyCode.DOWN);
        assertEquals("192.168.0.30:5000", callFx(() -> field().getText()));
        pressKey(root, KeyCode.DOWN);
        assertEquals("192.168.0.12", callFx(() -> field().getText()), "맨 아래에서 내려가면 처음으로");
        pressKey(root, KeyCode.UP);
        assertEquals("192.168.0.30:5000", callFx(() -> field().getText()), "맨 위에서 올라가면 맨 아래로");

        click("192.168.0.12");
        assertEquals("192.168.0.12", callFx(() -> field().getText()), "클릭으로도 고른다");
    }

    @Test
    void Enter로_입력한_주소에_접속을_요청한다() {
        join();
        runFx(() -> field().setText("10.0.0.7"));

        submit();   // 아직 이 화면에서 키를 뗀 적이 없으면 무시
        assertEquals(List.of(), events);

        releaseOnce();
        submit();
        assertEquals(List.of("connect 10.0.0.7"), events);
    }

    @Test
    void 접속_중에는_입력을_막고_Esc는_접속_취소다() {
        JoinView join = join();
        runFx(() -> join.showRecent(List.of("192.168.0.12")));
        releaseOnce();

        runFx(() -> join.setConnecting(true));
        assertTrue(hasText(root, "Esc 접속 취소"));
        assertTrue(callFx(() -> field().isDisabled()));
        submit();
        pressKey(root, KeyCode.DOWN);
        click("192.168.0.12");
        assertEquals("", callFx(() -> field().getText()), "접속 중에는 최근 주소를 고를 수 없다");

        pressKey(root, KeyCode.ESCAPE);
        assertEquals(List.of("cancel"), events);

        runFx(() -> join.setConnecting(false));
        assertFalse(callFx(() -> field().isDisabled()));
        runFx(() -> join.showStatus("연결할 수 없습니다", true));
        assertTrue(hasText(root, "! 연결할 수 없습니다"));
        runFx(() -> join.showStatus("접속하는 중...", false));
        assertTrue(hasText(root, "접속하는 중..."));
    }

    // ---------- 대기실 ----------

    private int startMenus;
    private int exits;

    private P2PLobbyController lobby() {
        P2PLobbyController lobby = load("p2p_lobby.fxml");
        runFx(() -> {
            lobby.setEndActions(() -> startMenus++, () -> exits++);
            lobby.setListener(new LobbyView.Listener() {
                @Override
                public void onModeSelected(BattleMode mode) {
                    events.add("mode " + mode);
                }

                @Override
                public void onToggleReady() {
                    events.add("ready");
                }

                @Override
                public void onLeave() {
                    events.add("leave");
                }
            });
        });
        return lobby;
    }

    @Test
    void 서버는_좌우_키와_클릭으로_모드를_고른다() {
        P2PLobbyController lobby = lobby();
        runFx(() -> lobby.showConnection(true, "192.168.0.30", "난이도 보통"));
        assertTrue(hasText(root, "서버  ·  상대 192.168.0.30  ·  난이도 보통"));
        assertTrue(hasText(root, "대전 모드 (←→로 선택)"));
        assertTrue(hasText(root, "←→ 모드     Enter 게임 시작/취소     Esc 나가기"));

        pressKey(root, KeyCode.RIGHT);
        pressKey(root, KeyCode.LEFT);   // 화면은 로비 상태가 와야 바뀌므로 지금 모드(일반)에서 왼쪽
        click(BattleMode.ITEM.displayName());
        click(BattleMode.NORMAL.displayName());   // 이미 고른 모드는 다시 보내지 않는다

        assertEquals(List.of("mode ITEM", "mode TIME_LIMIT", "mode ITEM"), events);
    }

    @Test
    void 클라이언트는_모드를_바꿀_수_없다() {
        P2PLobbyController lobby = lobby();
        runFx(() -> lobby.showConnection(false, "192.168.0.2", "난이도는 서버 설정"));
        assertTrue(hasText(root, "클라이언트  ·  상대 192.168.0.2  ·  난이도는 서버 설정"));
        assertTrue(hasText(root, "대전 모드 (서버가 고릅니다)"));
        assertTrue(hasText(root, "Enter 게임 시작/취소     Esc 나가기"));

        pressKey(root, KeyCode.RIGHT);
        click(BattleMode.ITEM.displayName());
        assertEquals(List.of(), events);
    }

    @Test
    void 로비_상태대로_준비_표시와_모드_설명이_바뀐다() {
        P2PLobbyController lobby = lobby();
        assertTrue(hasText(root, "게임 시작"));
        assertTrue(hasText(root, BattleMode.NORMAL.description()));

        runFx(() -> lobby.showLobby(BattleMode.TIME_LIMIT, true, false));
        assertTrue(hasText(root, "준비 취소"));
        assertTrue(hasText(root, "준비 완료"));
        assertTrue(hasText(root, "대기 중"));
        assertTrue(hasText(root, BattleMode.TIME_LIMIT.description()));
    }

    @Test
    void Enter와_버튼_클릭은_준비를_바꾸고_Esc는_나간다() {
        lobby();
        pressKey(root, KeyCode.ENTER);   // 앞 화면에서 누르던 Enter는 무시
        assertEquals(List.of(), events);

        pressKey(root, KeyCode.ENTER);
        click("게임 시작");
        pressKey(root, KeyCode.A);
        pressKey(root, KeyCode.ESCAPE);
        assertEquals(List.of("ready", "ready", "leave"), events);
    }

    @Test
    void 카운트다운_중에는_준비를_바꿀_수_없고_숫자가_줄어든다() {
        P2PLobbyController lobby = lobby();
        releaseOnce();
        runFx(() -> lobby.showCountdown(1_000));
        assertTrue(hasText(root, "곧 시작합니다     Esc 나가기"));

        pressKey(root, KeyCode.ENTER);
        click("게임 시작");
        assertEquals(List.of(), events);

        waitUntil(() -> hasText(root, "시작!"), 3_000, "카운트다운 끝");

        runFx(() -> lobby.showLobby(BattleMode.NORMAL, false, false));   // 취소되면 원래대로
        assertFalse(hasText(root, "시작!"));
    }

    @Test
    void 연결_상태와_안내를_보여준다() {
        P2PLobbyController lobby = lobby();
        runFx(() -> lobby.showNetwork(false, -1));
        assertTrue(hasText(root, "연결 좋음 (측정 중)"));
        runFx(() -> lobby.showNetwork(true, 240));
        assertTrue(hasText(root, "랙 발생 (240ms)"));

        runFx(() -> lobby.showMessage("상대가 준비를 취소했습니다"));
        assertTrue(hasText(root, "상대가 준비를 취소했습니다"));
        runFx(() -> lobby.showMessage(null));
        assertFalse(hasText(root, "상대가 준비를 취소했습니다"));
    }

    @Test
    void 지난_판_결과_카드에서_메뉴를_고른다() throws InterruptedException {
        P2PLobbyController lobby = lobby();
        runFx(() -> lobby.showResult("승리!"));
        assertTrue(visible("대기실로 (다시 대전)"));

        pressKey(root, KeyCode.ENTER);   // 결과가 뜨자마자 누른 키는 무시
        Thread.sleep(350);

        pressKey(root, KeyCode.DOWN);
        pressKey(root, KeyCode.ENTER);
        assertEquals(1, startMenus, "두 번째: 시작 메뉴로");

        pressKey(root, KeyCode.DOWN);
        pressKey(root, KeyCode.ENTER);
        assertEquals(1, exits, "세 번째: 게임 종료");

        pressKey(root, KeyCode.UP);
        pressKey(root, KeyCode.UP);
        pressKey(root, KeyCode.A);
        pressKey(root, KeyCode.ENTER);
        assertFalse(visible("대기실로 (다시 대전)"), "첫 번째: 결과 카드를 닫고 대기실로");
        assertEquals(List.of(), events);
    }

    @Test
    void 결과_카드는_마우스와_Esc로도_다루고_빈_결과면_닫힌다() throws InterruptedException {
        P2PLobbyController lobby = lobby();
        runFx(() -> lobby.showResult("패배"));
        Label exit = find(root, Label.class, l -> "게임 종료".equals(l.getText()));
        runFx(() -> {
            Event.fireEvent(exit, mouse(MouseEvent.MOUSE_ENTERED));
            Event.fireEvent(exit, mouse(MouseEvent.MOUSE_CLICKED));
        });
        assertEquals(1, exits);

        runFx(() -> lobby.showResult("무승부"));
        Thread.sleep(350);
        pressKey(root, KeyCode.ESCAPE);
        assertEquals(1, startMenus);

        runFx(() -> lobby.showResult(""));
        assertFalse(visible("대기실로 (다시 대전)"));
        runFx(() -> lobby.showResult(null));
        runFx(() -> lobby.showCountdown(500));   // 카운트다운이 시작되면 결과 카드는 닫힌다
        assertFalse(visible("대기실로 (다시 대전)"));
    }

    @Test
    void 리스너가_없으면_결과_카드의_시작_메뉴는_나가기로_대신한다() throws InterruptedException {
        P2PLobbyController lobby = load("p2p_lobby.fxml");
        List<String> left = new ArrayList<>();
        runFx(() -> lobby.setListener(new LobbyView.Listener() {
            @Override
            public void onModeSelected(BattleMode mode) {
            }

            @Override
            public void onToggleReady() {
            }

            @Override
            public void onLeave() {
                left.add("leave");
            }
        }));
        runFx(() -> lobby.setEndActions(null, null));   // null이면 기본 동작을 그대로 둔다
        runFx(() -> lobby.showResult("승리!"));
        Thread.sleep(350);
        pressKey(root, KeyCode.ESCAPE);
        assertEquals(List.of("leave"), left);
    }
}
