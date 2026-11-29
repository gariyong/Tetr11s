package com.tetr11s.game.view;

import static com.tetr11s.fx.FxTestSupport.callFx;
import static com.tetr11s.fx.FxTestSupport.find;
import static com.tetr11s.fx.FxTestSupport.hasText;
import static com.tetr11s.fx.FxTestSupport.runFx;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.tetr11s.fx.FxTestBase;
import com.tetr11s.game.Board;
import com.tetr11s.game.BoardSnapshot;
import com.tetr11s.game.Difficulty;
import com.tetr11s.game.GameManager;
import com.tetr11s.game.battle.BattleManager;
import com.tetr11s.game.battle.BattleMode;
import com.tetr11s.game.battle.BattleResult;
import com.tetr11s.game.controller.BattleKeyBindings;
import com.tetr11s.game.tetromino.Tetromino;
import com.tetr11s.settings.DefaultPalette;

import javafx.event.Event;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.paint.Color;
import javafx.stage.Stage;

/** 대전 화면: 타이머, 일시정지 카드, 승패 결과 카드와 결과 메뉴가 대전 상태대로 보이는지 확인한다 */
class BattleViewTest extends FxTestBase {

    private final List<String> actions = new ArrayList<>();
    private Stage stage;

    @AfterEach
    void closeWindow() {
        if (stage != null) {
            runFx(stage::close);
        }
    }

    private static GameManager oPlayer() {
        return new GameManager(new Board(), () -> Tetromino.O, Difficulty.NORMAL);
    }

    private BattleView show(BattleManager battle) {
        battle.start();
        return callFx(() -> {
            BattleView view = new BattleView(battle, new DefaultPalette(), new BattleKeyBindings());
            view.setResultMenuActions(() -> actions.add("restart"), () -> actions.add("menu"),
                    () -> actions.add("exit"));
            stage = new Stage();
            stage.setScene(new Scene(view));
            stage.show();
            view.refresh();
            return view;
        });
    }

    private static void topOut(GameManager player) {
        Board board = player.getBoard();
        for (int row = Board.BUFFER_ROWS; row < board.height(); row++) {
            board.fillCell(row, 4, Tetromino.I, null);
            board.fillCell(row, 5, Tetromino.I, null);
        }
        player.hardDrop();
    }

    private static boolean isShown(Node root, String text) {
        return callFx(() -> {
            Label label = find(root, Label.class, l -> text.equals(l.getText()));
            if (label == null) {
                return false;
            }
            for (Node node = label; node != null; node = node.getParent()) {
                if (!node.isVisible()) {
                    return false;
                }
            }
            return true;
        });
    }

    private static Label label(Node root, String text) {
        Label label = find(root, Label.class, l -> text.equals(l.getText()));
        assertNotNull(label, text);
        return label;
    }

    /** 결과 메뉴에서 노란 바탕으로 강조된 항목 */
    private static String selected(BattleView view) {
        for (String item : List.of("다시 대전", "시작 메뉴로", "게임 종료")) {
            if (callFx(() -> label(view, item).getStyle().contains("#f0f000"))) {
                return item;
            }
        }
        return null;
    }

    @Test
    void 남은_시간은_올림해서_분과_초로_보인다() {
        assertEquals("02:00", BattleView.formatRemainingTime(120_000));
        assertEquals("00:01", BattleView.formatRemainingTime(100));
        assertEquals("00:00", BattleView.formatRemainingTime(0));
        assertEquals("00:00", BattleView.formatRemainingTime(-50));
        assertEquals("01:01", BattleView.formatRemainingTime(60_500));
    }

    @Test
    void 일반_대전은_가운데에_VS와_모드_난이도를_보여준다() {
        BattleView view = show(new BattleManager(BattleMode.NORMAL, oPlayer(), oPlayer(), 120_000));

        assertTrue(isShown(view, "VS"));
        assertTrue(isShown(view, "로컬 대전 · 일반 (" + Difficulty.NORMAL.displayName() + ")"));
        assertTrue(isShown(view, "PLAYER 1"));
        assertTrue(isShown(view, "PLAYER 2"));
        assertTrue(isShown(view, "ESC : 일시정지"));
        assertFalse(isShown(view, "PAUSED"));
    }

    @Test
    void 시간제한_대전은_남은_시간을_보여주고_10초_이하면_빨갛게_바뀐다() {
        BattleManager battle = new BattleManager(BattleMode.TIME_LIMIT, oPlayer(), oPlayer(), 15_000);
        BattleView view = show(battle);
        assertTrue(isShown(view, "00:15"));
        Color normal = callFx(() -> (Color) label(view, "00:15").getTextFill());
        assertEquals(Color.WHITE, normal);

        runFx(() -> {
            battle.update(6_000);
            view.refresh();
        });
        Label timer = label(view, "00:09");
        assertFalse(Color.WHITE.equals(callFx(timer::getTextFill)), "10초 이하면 강조 색");
    }

    @Test
    void 일시정지하면_계속하기_안내_카드가_뜬다() {
        BattleView view = show(new BattleManager(BattleMode.NORMAL, oPlayer(), oPlayer(), 120_000));

        runFx(() -> {
            view.setPaused(true);
            view.refresh();
        });
        assertTrue(isShown(view, "PAUSED"));
        assertTrue(isShown(view, "대전이 일시정지되었습니다"));
        assertTrue(isShown(view, "Enter / P : 계속하기     |     Esc : 시작 메뉴로 나가기"));
        assertFalse(isShown(view, "다시 대전"), "일시정지 카드에는 결과 메뉴가 없다");

        runFx(() -> {
            view.setPaused(false);
            view.refresh();
        });
        assertFalse(isShown(view, "PAUSED"));
    }

    @Test
    void 한쪽이_게임오버되면_상대의_승리와_점수를_보여준다() {
        GameManager p1 = oPlayer();
        GameManager p2 = oPlayer();
        BattleManager battle = new BattleManager(BattleMode.NORMAL, p1, p2, 120_000);
        BattleView view = show(battle);

        runFx(() -> {
            p2.hardDrop();
            topOut(p1);
            battle.update(0);
            view.refresh();
        });

        assertEquals(BattleResult.PLAYER2_WIN, battle.getResult());
        assertTrue(isShown(view, "PLAYER 2 WIN!"));
        assertTrue(isShown(view, String.format("P1 %,d점   vs   P2 %,d점", p1.getScore(), p2.getScore())));
        assertTrue(isShown(view, "다시 대전"));
        assertTrue(isShown(view, "↑↓ 선택     |     Enter 확인     |     Esc 시작 메뉴"));
    }

    @Test
    void 결과는_1P_승리와_무승부도_구분해서_보여준다() {
        GameManager p1 = oPlayer();
        GameManager p2 = oPlayer();
        BattleManager battle = new BattleManager(BattleMode.NORMAL, p1, p2, 120_000);
        BattleView view = show(battle);
        runFx(() -> {
            topOut(p2);
            battle.update(0);
            view.refresh();
        });
        assertTrue(isShown(view, "PLAYER 1 WIN!"));

        GameManager q1 = oPlayer();
        GameManager q2 = oPlayer();
        BattleManager draw = new BattleManager(BattleMode.NORMAL, q1, q2, 120_000);
        runFx(stage::close);
        BattleView drawView = show(draw);
        runFx(() -> {
            topOut(q1);
            topOut(q2);
            draw.update(0);
            drawView.refresh();
        });
        assertEquals(BattleResult.DRAW, draw.getResult());
        assertTrue(isShown(drawView, "DRAW!"));
    }

    @Test
    void 결과_메뉴는_위아래로_돌아가며_선택하고_선택한_동작을_실행한다() {
        BattleView view = show(new BattleManager(BattleMode.NORMAL, oPlayer(), oPlayer(), 120_000));
        assertEquals("다시 대전", selected(view));

        runFx(() -> view.moveResultMenuSelection(1));
        assertEquals("시작 메뉴로", selected(view));
        runFx(view::activateSelectedResultAction);

        runFx(() -> view.moveResultMenuSelection(-2));   // 맨 위에서 위로 가면 맨 아래
        assertEquals("게임 종료", selected(view));
        runFx(view::activateSelectedResultAction);

        runFx(() -> view.setResultMenuSelection(3));     // 3 = 다시 0
        runFx(view::activateSelectedResultAction);

        assertEquals(List.of("menu", "exit", "restart"), actions);
    }

    @Test
    void 결과_메뉴는_마우스로_올리면_선택되고_누르면_실행된다() {
        BattleView view = show(new BattleManager(BattleMode.NORMAL, oPlayer(), oPlayer(), 120_000));
        Label exit = label(view, "게임 종료");

        runFx(() -> Event.fireEvent(exit, mouse(MouseEvent.MOUSE_ENTERED)));
        assertEquals("게임 종료", selected(view));
        runFx(() -> Event.fireEvent(exit, mouse(MouseEvent.MOUSE_CLICKED)));
        assertEquals(List.of("exit"), actions);
    }

    private static MouseEvent mouse(javafx.event.EventType<MouseEvent> type) {
        return new MouseEvent(type, 0, 0, 0, 0, MouseButton.PRIMARY, 1,
                false, false, false, false, true, false, false, false, false, false, null);
    }

    @Test
    void 플레이어_칸은_스냅샷으로도_다시_그릴_수_있다() {
        GameManager p1 = oPlayer();
        BattleView view = show(new BattleManager(BattleMode.NORMAL, p1, oPlayer(), 120_000));
        runFx(() -> {
            view.player1View().setLineClearFlash(true);
            view.player1View().refresh();
            view.player2View().refresh(BoardSnapshot.of(p1));
            view.player2View().refresh(null);
        });
        assertTrue(hasText(view, "PLAYER 2"));
    }
}
