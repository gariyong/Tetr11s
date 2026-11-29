package com.tetr11s.app;

import static com.tetr11s.fx.FxTestSupport.callFx;
import static com.tetr11s.fx.FxTestSupport.find;
import static com.tetr11s.fx.FxTestSupport.flushFx;
import static com.tetr11s.fx.FxTestSupport.hasText;
import static com.tetr11s.fx.FxTestSupport.pressKey;
import static com.tetr11s.fx.FxTestSupport.runFx;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.tetr11s.fx.FxTestBase;
import com.tetr11s.game.view.GameView;
import com.tetr11s.settings.SettingsStore;
import com.tetr11s.settings.SettingsView;

import javafx.event.Event;
import javafx.event.EventType;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;

/**
 * 시작 메뉴: 위아래 키로 고른 항목이 Enter로 열리는지, 마우스와 크기 버튼이 동작하는지 확인한다.
 * 마지막 항목 QUIT는 프로그램(JavaFX)을 끝내 버리므로 실행하지 않는다
 */
class StartMenuControllerTest extends FxTestBase {

    private Stage stage;
    private ScreenManager screens;

    @BeforeEach
    void openWindow() {
        runFx(() -> {
            stage = new Stage();
            screens = new ScreenManager(stage);
            screens.showStartMenu();
        });
        flushFx();
    }

    @AfterEach
    void closeWindow() {
        runFx(() -> {
            screens.showStartMenu();
            screens.shutdown();
            stage.close();
        });
    }

    private Parent content() {
        flushFx();
        return callFx(() -> {
            StackPane wrapper = (StackPane) stage.getScene().getRoot();
            Group group = (Group) wrapper.getChildren().get(0);
            return (Parent) group.getChildren().get(0);
        });
    }

    private String title() {
        flushFx();
        return callFx(stage::getTitle);
    }

    /** 첫 항목에서 아래로 n번 내려가 Enter */
    private void choose(int downs) {
        Parent menu = content();
        for (int i = 0; i < downs; i++) {
            pressKey(menu, KeyCode.DOWN);
        }
        pressKey(menu, KeyCode.ENTER);
    }

    /** 이 글자를 가진 메뉴 버튼(라벨을 감싼 StackPane) */
    private Node button(String text) {
        Label label = find(content(), Label.class, l -> text.equals(l.getText()));
        assertNotNull(label, text);
        return callFx(label::getParent);
    }

    private static MouseEvent mouse(EventType<MouseEvent> type) {
        return new MouseEvent(type, 0, 0, 0, 0, MouseButton.PRIMARY, 1,
                false, false, false, false, true, false, false, false, false, false, null);
    }

    @Test
    void 메뉴에는_여섯_항목이_있다() {
        Parent menu = content();
        for (String item : new String[] {"normal mode", "item mode", "2 players", "settings", "score board", "QUIT"}) {
            assertTrue(hasText(menu, item), item);
        }
    }

    @Test
    void 첫_항목에서_Enter를_누르면_일반_게임이_열린다() {
        choose(0);
        assertEquals("Tetr11s", title());
        assertInstanceOf(GameView.class, content());
    }

    @Test
    void 두번째_항목은_아이템_게임이다() {
        choose(1);
        assertEquals("Tetr11s - 아이템 모드", title());
    }

    @Test
    void 세번째_항목은_대전_모드_메뉴다() {
        choose(2);
        assertEquals("Tetr11s - 대전 모드", title());
    }

    @Test
    void 네번째_항목은_설정이다() {
        choose(3);
        assertEquals("Tetr11s - 설정", title());
        assertInstanceOf(SettingsView.class, content());
    }

    @Test
    void 다섯번째_항목은_스코어보드다() {
        choose(4);
        assertEquals("Tetr11s - 스코어보드", title());
    }

    @Test
    void 위로_올라가면_맨_아래에서_돌아오고_내려가면_다시_처음이다() {
        Parent menu = content();
        pressKey(menu, KeyCode.UP);     // 맨 아래 QUIT
        pressKey(menu, KeyCode.DOWN);   // 다시 normal mode
        pressKey(menu, KeyCode.DOWN);   // item mode
        pressKey(menu, KeyCode.ENTER);
        assertEquals("Tetr11s - 아이템 모드", title());
    }

    @Test
    void 메뉴와_상관없는_키는_무시한다() {
        Parent menu = content();
        pressKey(menu, KeyCode.A);
        pressKey(menu, KeyCode.LEFT);
        assertEquals("Tetr11s", title());
        assertTrue(hasText(content(), "normal mode"), "시작 메뉴에 그대로 있다");
    }

    @Test
    void 마우스를_올리면_고르고_누르면_연다() {
        Node scoreboard = button("score board");
        runFx(() -> Event.fireEvent(scoreboard, mouse(MouseEvent.MOUSE_ENTERED)));
        runFx(() -> Event.fireEvent(scoreboard, mouse(MouseEvent.MOUSE_CLICKED)));
        assertEquals("Tetr11s - 스코어보드", title());
    }

    @Test
    void 마우스로_고른_뒤_Enter를_누르면_그_항목이_열린다() {
        Node settings = button("settings");
        runFx(() -> Event.fireEvent(settings, mouse(MouseEvent.MOUSE_ENTERED)));
        pressKey(content(), KeyCode.ENTER);
        assertEquals("Tetr11s - 설정", title());
    }

    @Test
    void 크기_버튼을_누를_때마다_작게_보통_크게를_돌아가며_저장한다() {
        assertEquals(1.0, SettingsStore.loadScale());

        clickSize();
        assertEquals(1.25, SettingsStore.loadScale());
        assertTrue(hasText(content(), "크기: " + ScreenManager.getResolutionText(1.25) + " (1.25배)"),
                "바꾼 크기를 아래에 알려준다");

        clickSize();
        assertEquals(0.75, SettingsStore.loadScale());
        clickSize();
        assertEquals(1.0, SettingsStore.loadScale());
    }

    private void clickSize() {
        Label size = find(content(), Label.class, l -> "크기".equals(l.getText()));
        assertNotNull(size);
        runFx(() -> Event.fireEvent(size, mouse(MouseEvent.MOUSE_CLICKED)));
    }

    @Test
    void 돌아온_이유_메시지는_다른_항목을_고르면_지워진다() {
        runFx(() -> screens.showStartMenu("상대와 연결이 끊겼습니다."));
        assertTrue(hasText(content(), "상대와 연결이 끊겼습니다."));

        pressKey(content(), KeyCode.DOWN);
        assertFalse(hasText(content(), "상대와 연결이 끊겼습니다."));
    }

    @Test
    void 시작_메뉴의_애니메이션은_시간이_지나도_멈추지_않고_돈다() throws InterruptedException {
        Parent menu = content();
        Thread.sleep(800);   // 판 진동·스티커·무지개 효과가 여러 프레임 돌아간다
        assertTrue(callFx(menu::isVisible));
        assertEquals("Tetr11s", title());

        choose(3);   // 다른 화면으로 가면 애니메이션 타이머가 멈춰도 문제가 없다
        assertEquals("Tetr11s - 설정", title());
    }
}
