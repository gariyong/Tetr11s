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
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.tetr11s.fx.FxTestBase;
import com.tetr11s.game.Difficulty;
import com.tetr11s.game.battle.BattleMode;
import com.tetr11s.game.view.BattleView;
import com.tetr11s.game.view.GameView;
import com.tetr11s.score.ScoreStore;
import com.tetr11s.settings.SettingsStore;
import com.tetr11s.settings.SettingsView;

import javafx.event.ActionEvent;
import javafx.scene.Group;
import javafx.scene.Parent;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;

/**
 * 화면 전환 흐름: ScreenManager가 각 화면을 열면 창 제목과 화면 종류가 맞는지,
 * 키 입력으로 다음 화면으로 넘어가는지 확인한다
 */
class ScreenManagerFlowTest extends FxTestBase {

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
            screens.showStartMenu();   // 돌고 있는 게임 루프를 멈춘다
            screens.shutdown();
            stage.close();
        });
    }

    /** mountScene이 화면을 StackPane > Group > 화면 으로 감싸므로 안쪽 화면을 꺼낸다 */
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

    /** 메뉴 화면은 직전 화면의 키가 새 화면으로 넘어오지 않게, 키를 한 번 뗀 뒤부터 입력을 받는다 */
    private void menuKey(KeyCode code) {
        Parent menu = content();
        pressKey(menu, KeyCode.SHIFT);
        pressKey(menu, code);
    }

    @Test
    void 시작하면_시작메뉴가_열린다() {
        assertEquals("Tetr11s", title());
        assertTrue(callFx(stage::isShowing));
    }

    @Test
    void 일반_게임과_아이템_게임은_창_제목으로_구분된다() {
        runFx(() -> screens.showGame(false));
        assertEquals("Tetr11s", title());
        assertInstanceOf(GameView.class, content());

        runFx(() -> screens.showGame(true));
        assertEquals("Tetr11s - 아이템 모드", title());
        assertInstanceOf(GameView.class, content());
    }

    @Test
    void 게임_중_종료키를_두번_누르면_일시정지_후_점수_기록으로_간다() {
        runFx(() -> screens.showGame(false));
        Parent game = content();

        pressKey(game, KeyCode.SPACE);            // 하드드롭으로 점수를 얻는다
        pressKey(game, KeyCode.ESCAPE);           // 1번: 일시정지
        assertTrue(hasText(content(), "PAUSED"));

        pressKey(game, KeyCode.ESCAPE);           // 2번: 게임 종료 → 첫 기록이라 이름 입력
        assertEquals("Tetr11s - 기록", title());

        TextField name = find(content(), TextField.class, field -> true);
        assertNotNull(name);
        runFx(() -> {
            name.setText("테스터");
            name.fireEvent(new ActionEvent());
        });

        assertEquals("Tetr11s - 스코어보드", title());
        assertTrue(hasText(content(), "테스터"));
        assertEquals("테스터", new ScoreStore().load(SettingsStore.loadDifficulty()).entries().get(0).name());
    }

    @Test
    void 이름을_비우면_넘어가지_않고_안내한다() {
        runFx(() -> screens.showGame(false));
        Parent game = content();
        pressKey(game, KeyCode.SPACE);
        pressKey(game, KeyCode.ESCAPE);
        pressKey(game, KeyCode.ESCAPE);

        TextField name = find(content(), TextField.class, field -> true);
        runFx(() -> {
            name.setText("   ");
            name.fireEvent(new ActionEvent());
        });
        assertEquals("Tetr11s - 기록", title());
        assertTrue(hasText(content(), "이름을 입력하세요."));
    }

    @Test
    void 점수가_0이면_이름_입력_없이_스코어보드로_간다() {
        runFx(() -> screens.showGame(false));
        Parent game = content();
        pressKey(game, KeyCode.ESCAPE);
        pressKey(game, KeyCode.ESCAPE);

        assertEquals("Tetr11s - 스코어보드", title());
    }

    @Test
    void 게임오버_팝업에서_Enter를_누르면_새_게임이_시작된다() {
        runFx(() -> screens.showGame(false));
        Parent first = content();

        // 가운데에 계속 하드드롭하면 블럭이 천장까지 쌓여 게임오버가 된다
        for (int i = 0; i < 80 && !hasText(content(), "GAME OVER"); i++) {
            pressKey(first, KeyCode.SPACE);
        }
        assertTrue(hasText(content(), "GAME OVER"), "하드드롭을 반복하면 게임오버가 되어야 한다");
        assertTrue(hasText(content(), "Enter : 다시 하기"));

        pressKey(first, KeyCode.ENTER);

        Parent second = content();
        assertInstanceOf(GameView.class, second);
        assertNotSame(first, second, "Enter를 누르면 새 게임 화면으로 바뀐다");
        assertFalse(hasText(second, "GAME OVER"));
    }

    @Test
    void 대전_메뉴를_키로_따라가면_로컬_대전이_시작된다() {
        runFx(() -> screens.showMultimode());
        assertEquals("Tetr11s - 대전 모드", title());

        menuKey(KeyCode.ENTER);                    // 로컬 대전
        assertEquals("Tetr11s - 로컬 대전", title());

        menuKey(KeyCode.ENTER);                    // 첫 항목: 일반 대전
        assertEquals("Tetr11s - 대전 (" + BattleMode.NORMAL.displayName() + ")", title());
        assertInstanceOf(BattleView.class, content());
    }

    @Test
    void 대전_메뉴에서_Esc를_누르면_이전_화면으로_돌아간다() {
        runFx(() -> screens.showBattleModeMenu());
        menuKey(KeyCode.ESCAPE);
        assertEquals("Tetr11s - 대전 모드", title());

        menuKey(KeyCode.ESCAPE);
        assertEquals("Tetr11s", title());
    }

    @Test
    void 대전_모드마다_창_제목이_다르다() {
        for (BattleMode mode : BattleMode.values()) {
            runFx(() -> screens.showBattle(mode));
            assertEquals("Tetr11s - 대전 (" + mode.displayName() + ")", title());
        }
    }

    @Test
    void P2P_메뉴는_돌아온_이유를_아래에_보여준다() {
        runFx(() -> screens.showP2PMenu("상대와 연결이 끊겼습니다."));
        assertEquals("Tetr11s - P2P 대전", title());
        assertTrue(hasText(content(), "상대와 연결이 끊겼습니다."));

        runFx(() -> screens.showP2PJoinScreen());
        assertEquals("Tetr11s - P2P 접속", title());
    }

    @Test
    void 설정_화면에서_Esc를_누르면_시작메뉴로_돌아간다() {
        runFx(() -> screens.showSettings());
        assertEquals("Tetr11s - 설정", title());
        Parent settings = content();
        assertInstanceOf(SettingsView.class, settings);

        pressKey(settings, KeyCode.ESCAPE);
        assertEquals("Tetr11s", title());
    }

    @Test
    void 스코어보드는_좌우로_난이도를_Tab으로_모드를_바꾼다() {
        runFx(() -> screens.showScoreboard());
        assertEquals("Tetr11s - 스코어보드", title());
        Parent board = content();
        assertTrue(hasText(board, "NORMAL MODE"));

        menuKey(KeyCode.TAB);
        assertTrue(hasText(board, "ITEM MODE"));

        menuKey(KeyCode.RIGHT);
        assertTrue(hasText(board, Difficulty.HARD.displayName()));

        menuKey(KeyCode.ESCAPE);
        assertEquals("Tetr11s", title());
    }

    @Test
    void 화면_크기_설정이_클수록_창이_커진다() {
        double small = ScreenManager.computeMonitorFittedScale(0.75, 480, 640);
        double normal = ScreenManager.computeMonitorFittedScale(1.0, 480, 640);
        double large = ScreenManager.computeMonitorFittedScale(1.25, 480, 640);
        assertTrue(small < normal && normal < large);
        assertTrue(ScreenManager.getResolutionText(1.0).matches("\\d+×\\d+"));

        runFx(() -> screens.applyScale(0.75));
        double before = callFx(stage::getWidth);
        runFx(() -> screens.applyScale(1.25));
        assertTrue(callFx(stage::getWidth) > before);
    }
}
