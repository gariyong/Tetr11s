package com.tetr11s.settings;

import static com.tetr11s.fx.FxTestSupport.callFx;
import static com.tetr11s.fx.FxTestSupport.find;
import static com.tetr11s.fx.FxTestSupport.hasText;
import static com.tetr11s.fx.FxTestSupport.pressKey;
import static com.tetr11s.fx.FxTestSupport.runFx;
import static com.tetr11s.fx.FxTestSupport.runFxClosingDialogs;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.tetr11s.audio.BgmTrack;
import com.tetr11s.fx.FxTestBase;
import com.tetr11s.game.Difficulty;
import com.tetr11s.game.controller.BattleKeyBindings;
import com.tetr11s.game.controller.GameAction;
import com.tetr11s.game.tetromino.Tetromino;
import com.tetr11s.score.ScoreBoard;
import com.tetr11s.score.ScoreEntry;
import com.tetr11s.score.ScoreStore;

import javafx.event.Event;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.stage.Stage;

/**
 * 설정 화면: 키보드로 탭과 항목을 옮겨 다니며 바꾼 값이 실제로 저장되는지 확인한다.
 * (탭 순서: 0 디스플레이, 1 게임, 2 키 설정, 3 기타, 4 크레딧)
 */
class SettingsViewTest extends FxTestBase {

    private DefaultPalette palette;
    private KeyBindings bindings;
    private BattleKeyBindings battleBindings;
    private SettingsView view;
    private Stage stage;
    private int backCount;
    private final List<Double> scaleChanges = new ArrayList<>();

    @BeforeEach
    void openSettings() {
        runFx(() -> {
            palette = new DefaultPalette();
            bindings = new KeyBindings();
            battleBindings = new BattleKeyBindings();
            view = new SettingsView(palette, bindings, battleBindings,
                    () -> backCount++, scaleChanges::add, false);
            stage = new Stage();
            stage.setScene(new Scene(view));
            stage.show();
        });
    }

    @AfterEach
    void closeSettings() {
        runFx(() -> {
            view.stop();
            stage.close();
        });
    }

    private void key(KeyCode code) {
        pressKey(view, code);
    }

    /** 왼쪽 탭 목록에서 index번 탭으로 옮긴 뒤 오른쪽 내용으로 들어간다 */
    private void enterTab(int index) {
        for (int i = 0; i < index; i++) {
            key(KeyCode.DOWN);
        }
        key(KeyCode.RIGHT);
    }

    /** 안내창이 뜰 수 있는 키 입력. 뜬 안내창 수를 돌려준다 */
    private int keyClosingDialogs(KeyCode code) {
        return runFxClosingDialogs(() -> Event.fireEvent(view,
                new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, false, false, false)));
    }

    private Button button(String text) {
        Button found = find(view, Button.class, b -> text.equals(b.getText()));
        assertNotNull(found, "버튼이 없습니다: " + text);
        return found;
    }

    private String footer() {
        return callFx(() -> find(view, javafx.scene.control.Label.class,
                l -> l.getStyleClass().contains("footer-status")).getText());
    }

    @Test
    void 위아래_키로_탭을_옮기고_끝에서는_반대쪽으로_돈다() {
        assertTrue(hasText(view, "## 화면 해상도"));

        key(KeyCode.DOWN);
        assertTrue(hasText(view, "## 난이도"));

        key(KeyCode.DOWN);
        key(KeyCode.DOWN);
        assertTrue(hasText(view, "## 소리"));

        key(KeyCode.UP);
        key(KeyCode.UP);
        key(KeyCode.UP);
        key(KeyCode.UP);                      // 첫 탭에서 위로 → 마지막(크레딧) 탭
        assertFalse(hasText(view, "## 화면 해상도"));
        assertFalse(hasText(view, "## 난이도"));
    }

    @Test
    void 난이도를_키보드로_고르면_저장되고_선택이_표시된다() {
        enterTab(1);                          // 게임 탭, 첫 줄 EASY
        key(KeyCode.RIGHT);
        key(KeyCode.RIGHT);                   // HARD
        key(KeyCode.ENTER);

        assertEquals(Difficulty.HARD, SettingsStore.loadDifficulty());
        assertTrue(footer().contains("HARD"));
        assertNotNull(button("[HARD]"), "선택된 난이도는 [ ]로 표시된다");
    }

    @Test
    void 화면_크기를_고르면_저장되고_창_크기_변경을_알린다() {
        enterTab(0);
        key(KeyCode.DOWN);
        key(KeyCode.DOWN);                    // 세 번째 줄: 작게 / 보통 / 크게
        key(KeyCode.ENTER);                   // 작게

        assertEquals(0.75, SettingsStore.loadScale());
        assertEquals(List.of(0.75), scaleChanges);
        assertTrue(footer().contains("작게"));
    }

    @Test
    void 커스텀_색상_체크박스는_팔레트의_색맹_모드를_켜고_끈다() {
        boolean before = palette.isColorblindMode();
        enterTab(0);
        key(KeyCode.ENTER);
        assertEquals(!before, palette.isColorblindMode());

        key(KeyCode.SPACE);
        assertEquals(before, palette.isColorblindMode());
    }

    @Test
    void 색맹_프리셋을_고르면_그_색으로_바뀐다() {
        @SuppressWarnings("unchecked")
        ComboBox<String> combo = find(view, ComboBox.class, c -> true);
        runFx(() -> combo.setValue("적록"));

        ColorblindPreset preset = ColorblindPreset.RED_GREEN;
        for (Tetromino type : Tetromino.values()) {
            assertEquals(preset.colors().get(type), palette.getColor(type), type + " 색");
        }
        assertTrue(footer().contains("[적록]"));
    }

    @Test
    void 키_버튼을_누르고_새_키를_누르면_그_키로_바뀌고_저장된다() {
        enterTab(2);
        runFx(() -> button("[" + KeyCode.LEFT.getName() + "]").fire());
        assertTrue(footer().contains("키를 누르세요"));

        key(KeyCode.A);

        assertEquals(KeyCode.A, bindings.keyFor(GameAction.MOVE_LEFT));
        assertEquals(KeyCode.A, new KeyBindings().keyFor(GameAction.MOVE_LEFT), "파일에도 저장된다");
        assertNotNull(button("[A]"));
    }

    @Test
    void 키_입력_대기_중_Shift_Esc는_취소다() {
        enterTab(2);
        runFx(() -> button("[" + KeyCode.LEFT.getName() + "]").fire());
        pressKey(view, KeyCode.ESCAPE, true);

        assertEquals(KeyCode.LEFT, bindings.keyFor(GameAction.MOVE_LEFT));
        assertTrue(footer().contains("취소"));
    }

    @Test
    void 대전_키에는_Esc를_지정할_수_없다() {
        enterTab(2);
        KeyCode before = battleBindings.keyFor(1, GameAction.MOVE_LEFT);
        runFx(() -> button("[" + before.getName() + "]").fire());
        key(KeyCode.ESCAPE);

        assertEquals(before, battleBindings.keyFor(1, GameAction.MOVE_LEFT));
        assertTrue(footer().contains("ESC는 대전"));
    }

    @Test
    void 대전_키를_바꾸고_초기화하면_기본값으로_돌아간다() {
        enterTab(2);
        KeyCode before = battleBindings.keyFor(2, GameAction.HARD_DROP);
        runFx(() -> button("[" + before.getName() + "]").fire());
        key(KeyCode.K);
        assertEquals(KeyCode.K, battleBindings.keyFor(2, GameAction.HARD_DROP));

        runFx(() -> button("대전 키 초기화").fire());
        assertEquals(before, battleBindings.keyFor(2, GameAction.HARD_DROP));
    }

    @Test
    void 싱글_키_초기화는_확인_체크를_해야_동작한다() {
        bindings.bind(GameAction.HOLD, KeyCode.Z);
        enterTab(2);
        Button reset = button("싱글 키 초기화");

        int dialogs = runFxClosingDialogs(reset::fire);
        assertEquals(1, dialogs, "체크하지 않으면 안내창이 뜬다");
        assertEquals(KeyCode.Z, bindings.keyFor(GameAction.HOLD));

        runFx(() -> find(view, CheckBox.class, c -> c.getText().contains("프리셋 포함")).setSelected(true));
        runFxClosingDialogs(reset::fire);
        assertEquals(KeyCode.C, bindings.keyFor(GameAction.HOLD));
    }

    @Test
    void 키_프리셋을_저장했다가_불러올_수_있다() {
        enterTab(2);
        bindings.bind(GameAction.HOLD, KeyCode.V);
        @SuppressWarnings("unchecked")
        ComboBox<String> combo = find(view, ComboBox.class, c -> true);
        runFx(() -> combo.getEditor().setText("내설정"));
        int dialogs = runFxClosingDialogs(() -> button("덮어쓰기").fire());
        assertEquals(0, dialogs, "프리셋 덮어쓰기 성공 시 별도 윈도우 팝업이 뜨지 않는다");
        assertTrue(footer().contains("[내설정]"));

        bindings.bind(GameAction.HOLD, KeyCode.B);
        runFx(() -> combo.getEditor().setText("내설정"));
        runFx(() -> button("불러오기").fire());

        assertEquals(KeyCode.V, bindings.keyFor(GameAction.HOLD));
        assertTrue(footer().contains("[내설정]"));
    }

    @Test
    void 이름_없는_프리셋은_저장하지_않고_안내한다() {
        enterTab(2);
        int dialogs = runFxClosingDialogs(() -> button("덮어쓰기").fire());
        assertEquals(1, dialogs);
    }

    @Test
    void 소리_크기는_좌우_키로_5씩_바뀌고_음소거도_저장된다() {
        enterTab(3);                          // 기타 탭, 첫 줄: 음량 슬라이더
        double before = SettingsStore.loadBgmVolume();
        key(KeyCode.RIGHT);
        assertEquals(Math.min(1.0, before + 0.05), SettingsStore.loadBgmVolume(), 1e-9);

        key(KeyCode.LEFT);
        key(KeyCode.LEFT);
        assertEquals(Math.max(0.0, before - 0.05), SettingsStore.loadBgmVolume(), 1e-9);

        runFx(() -> find(view, javafx.scene.control.ToggleButton.class, t -> t.getText().contains("음소거")).fire());
        assertTrue(SettingsStore.loadBgmMuted());
        assertTrue(hasText(view, "[음소거 ON]"));
    }

    @Test
    void 배경음악은_기본값이_TETRIS이고_기타_탭에서_YELLOW_FOREST로_바꿀_수_있다() {
        enterTab(3);                          // 기타 탭, 첫 줄: 음량 슬라이더
        assertEquals(BgmTrack.TETRIS, SettingsStore.loadBgmTrack());
        assertNotNull(button("[TETRIS]"), "기본 선택 음악은 [TETRIS]여야 한다");
        assertNotNull(button("YELLOW FOREST"));

        key(KeyCode.DOWN);                    // 두 번째 줄: 음악 선택 (TETRIS * YELLOW FOREST)
        key(KeyCode.RIGHT);                   // YELLOW FOREST
        key(KeyCode.ENTER);

        assertEquals(BgmTrack.YELLOW_FOREST, SettingsStore.loadBgmTrack());
        assertNotNull(button("[YELLOW FOREST]"));
        assertNotNull(button("TETRIS"));
        assertTrue(footer().contains("YELLOW FOREST"));
    }

    @Test
    void 크레딧_음악_항목에_Patrick_de_Arteaga와_talmoer가_표시된다() {
        key(KeyCode.UP);                      // 첫 탭에서 위로 → 마지막(크레딧) 탭
        assertTrue(hasText(view, "----음악----"));
        assertTrue(hasText(view, "Patrick de Arteaga"));
        assertTrue(hasText(view, "talmoer"));
    }

    @Test
    void 기록_초기화는_확인_후_모든_기록을_지운다() {
        ScoreBoard board = new ScoreBoard();
        board.add(new ScoreEntry("기록", 500));
        new ScoreStore().save(Difficulty.NORMAL, board);

        enterTab(3);
        Button reset = button("기록 초기화");
        runFxClosingDialogs(reset::fire);
        assertEquals(1, new ScoreStore().load(Difficulty.NORMAL).entries().size(), "체크 전에는 지우지 않는다");

        runFx(() -> find(view, CheckBox.class, c -> c.getText().contains("기록 삭제 확인")).setSelected(true));
        runFxClosingDialogs(reset::fire);
        assertTrue(new ScoreStore().load(Difficulty.NORMAL).entries().isEmpty());
    }

    @Test
    void 전체_초기화는_설정과_키를_기본값으로_되돌리고_창_크기도_되돌린다() {
        SettingsStore.saveDifficulty(Difficulty.HARD);
        SettingsStore.saveScale(1.25);
        SettingsStore.saveBgmTrack(BgmTrack.YELLOW_FOREST);
        bindings.bind(GameAction.HOLD, KeyCode.Z);

        enterTab(3);
        runFx(() -> find(view, CheckBox.class, c -> c.getText().contains("팔레트")).setSelected(true));
        int dialogs = runFxClosingDialogs(() -> button("전체 초기화").fire());

        assertEquals(1, dialogs);
        assertEquals(Difficulty.NORMAL, SettingsStore.loadDifficulty());
        assertEquals(1.0, SettingsStore.loadScale());
        assertEquals(BgmTrack.TETRIS, SettingsStore.loadBgmTrack());
        assertEquals(KeyCode.C, bindings.keyFor(GameAction.HOLD));
        assertEquals(List.of(1.0), scaleChanges);
    }

    @Test
    void 내용_영역에서_Esc는_탭_목록으로_탭_목록에서_Esc는_뒤로가기() {
        enterTab(1);
        key(KeyCode.ESCAPE);
        assertEquals(0, backCount, "첫 Esc는 탭 목록으로 돌아갈 뿐이다");

        key(KeyCode.ESCAPE);
        assertEquals(1, backCount);
    }

    @Test
    void 맨_아래_돌아가기_줄에서_Enter를_누르면_뒤로간다() {
        enterTab(1);
        key(KeyCode.UP);                      // 첫 줄에서 위로 → 마지막 줄(돌아가기)
        int dialogs = keyClosingDialogs(KeyCode.ENTER);
        assertEquals(0, dialogs);
        assertEquals(1, backCount);
    }
}
