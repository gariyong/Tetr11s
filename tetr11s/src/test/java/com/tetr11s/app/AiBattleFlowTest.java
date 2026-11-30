package com.tetr11s.app;

import static com.tetr11s.fx.FxTestSupport.callFx;
import static com.tetr11s.fx.FxTestSupport.flushFx;
import static com.tetr11s.fx.FxTestSupport.hasText;
import static com.tetr11s.fx.FxTestSupport.pressKey;
import static com.tetr11s.fx.FxTestSupport.runFx;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.tetr11s.fx.FxTestBase;
import com.tetr11s.game.Difficulty;
import com.tetr11s.game.battle.BattleMode;
import com.tetr11s.game.view.BattleView;
import com.tetr11s.settings.SettingsStore;

import javafx.scene.Group;
import javafx.scene.Parent;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;

/** AI 대전 화면 흐름: 대전 모드 메뉴 → AI 대전 → 모드 → AI 난이도를 고르면 AI 대전 화면이 뜨는지 확인한다 */
class AiBattleFlowTest extends FxTestBase {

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
    void 대전_메뉴의_두번째_항목으로_AI_대전을_시작한다() {
        runFx(() -> screens.showMultimode());

        menuKey(KeyCode.DOWN);
        menuKey(KeyCode.ENTER);                    // AI 대전
        assertEquals("Tetr11s - AI 대전", title());
        assertTrue(hasText(content(), "AI BATTLE"));

        menuKey(KeyCode.ENTER);                    // 첫 항목: 일반 대전
        assertEquals("Tetr11s - AI 난이도", title());
        assertTrue(hasText(content(), "AI LEVEL"));
        assertTrue(hasText(content(), "게임 속도: " + SettingsStore.loadDifficulty().displayName()));

        menuKey(KeyCode.DOWN);
        menuKey(KeyCode.DOWN);
        menuKey(KeyCode.ENTER);                    // 세 번째 항목: Hard
        assertEquals("Tetr11s - AI 대전 (" + BattleMode.NORMAL.displayName() + ")", title());
        Parent battle = content();
        assertInstanceOf(BattleView.class, battle);
        assertTrue(hasText(battle, "AI가 조작합니다"));
        assertTrue(hasText(battle, "AI: " + Difficulty.HARD.displayName()));
        assertTrue(hasText(battle, "AUTO // CPU"));
    }

    @Test
    void AI_난이도_메뉴에서_Esc를_누르면_모드_선택으로_돌아간다() {
        runFx(() -> screens.showAiLevelMenu(BattleMode.ITEM));
        assertEquals("Tetr11s - AI 난이도", title());

        menuKey(KeyCode.ESCAPE);
        assertEquals("Tetr11s - AI 대전", title());
    }

    @Test
    void 게임_속도는_설정_난이도를_AI_세기는_고른_난이도를_따른다() {
        SettingsStore.saveDifficulty(Difficulty.HARD);
        runFx(() -> screens.showAiBattle(BattleMode.NORMAL, Difficulty.EASY));

        assertTrue(hasText(content(), "(" + Difficulty.HARD.displayName() + ") · AI: " + Difficulty.EASY.displayName()));
    }

    @Test
    void AI_대전_메뉴에서_Esc를_누르면_대전_방식_선택으로_돌아간다() {
        runFx(() -> screens.showAiBattleModeMenu());
        assertEquals("Tetr11s - AI 대전", title());

        menuKey(KeyCode.ESCAPE);
        assertEquals("Tetr11s - 대전 모드", title());
    }

    @Test
    void AI_대전도_모드마다_창_제목이_다르다() {
        for (BattleMode mode : BattleMode.values()) {
            runFx(() -> screens.showAiBattle(mode, Difficulty.NORMAL));
            assertEquals("Tetr11s - AI 대전 (" + mode.displayName() + ")", title());
        }
    }

    @Test
    void 로컬_대전은_그대로_두_사람_대전이다() {
        runFx(() -> screens.showBattle(BattleMode.NORMAL));

        Parent battle = content();
        assertTrue(hasText(battle, "PLAYER 2"));
        assertFalse(hasText(battle, "AI가 조작합니다"));
        assertFalse(hasText(battle, "AI:"));
    }
}
