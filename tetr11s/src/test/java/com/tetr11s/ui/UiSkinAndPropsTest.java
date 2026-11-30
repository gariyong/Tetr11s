package com.tetr11s.ui;

import static com.tetr11s.fx.FxTestSupport.callFx;
import static com.tetr11s.fx.FxTestSupport.runFx;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.tetr11s.fx.FxTestBase;
import com.tetr11s.game.Board;
import com.tetr11s.game.Difficulty;
import com.tetr11s.game.GameManager;
import com.tetr11s.game.tetromino.Tetromino;
import com.tetr11s.game.view.BattlePlayerView;
import com.tetr11s.settings.DefaultPalette;

import javafx.scene.Scene;
import javafx.scene.SnapshotParameters;
import javafx.scene.control.Label;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.stage.Stage;

/**
 * 공용 스킨(UiSkin), 회전 PC/원숭이(PcMonkeyProp), 3D 회전 박스(SpinningFurBoxView) 동작 확인.
 */
class UiSkinAndPropsTest extends FxTestBase {

    @Test
    void 공용_스킨_애셋과_터미널_팝업이_정상_생성된다() {
        assertNotNull(UiSkin.metalTileImage());
        assertNotNull(UiSkin.frameImage());
        assertNotNull(UiSkin.crtScanlineImage());

        StackPane card = callFx(() -> UiSkin.createTerminalPopupCard("TEST", new Label("BODY"), UiSkin.terminalDivider()));
        assertNotNull(card);
        assertFalse(UiSkin.createTerminalOverlay(card).isVisible());
    }

    @Test
    void PC는_9프레임으로_회전하고_원숭이는_2프레임_각도를_반복한다() {
        PcMonkeyProp prop = callFx(() -> new PcMonkeyProp(100, true, false));
        assertTrue(prop.isMonkeyVisible());
        assertEquals(0, prop.currentPcFrame());
        double angle0 = callFx(prop::currentMonkeyAngle);

        runFx(() -> prop.advance(120));
        assertEquals(1, prop.currentPcFrame());

        runFx(() -> prop.advance(220));
        assertEquals(1, prop.currentMonkeyFrame());
        double angle1 = callFx(prop::currentMonkeyAngle);
        assertNotEquals(angle0, angle1, "원숭이는 2프레임 간격으로 각도가 바뀐다");

        runFx(() -> prop.advance(220));
        assertEquals(0, prop.currentMonkeyFrame());
        assertEquals(angle0, callFx(prop::currentMonkeyAngle), 1e-6, "2프레임 뒤에는 원래 각도로 돌아온다");

        runFx(() -> prop.advance(115 * 9));
        assertTrue(prop.currentPcFrame() >= 0 && prop.currentPcFrame() < 9);
    }

    @Test
    void AI가_보드를_잡는_경우_원숭이는_제외되고_플레이어는_표시된다() {
        assertTrue(PcMonkeyProp.isAiTitle("AI"));
        assertTrue(PcMonkeyProp.isAiTitle("AI (Hard)"));
        assertFalse(PcMonkeyProp.isAiTitle("PLAYER 1"));
        assertFalse(PcMonkeyProp.isAiTitle("PLAYER 2"));

        GameManager p1 = new GameManager(new Board(), () -> Tetromino.O, Difficulty.NORMAL);
        GameManager ai = new GameManager(new Board(), () -> Tetromino.O, Difficulty.NORMAL);

        BattlePlayerView humanView = callFx(() ->
                new BattlePlayerView("PLAYER", Color.CYAN, p1, new DefaultPalette(), "", true));
        BattlePlayerView aiView = callFx(() ->
                new BattlePlayerView("AI", Color.ORANGE, ai, new DefaultPalette(), "AI가 조작합니다", false));

        assertTrue(humanView.pcMonkeyProp().isMonkeyVisible());
        assertFalse(aiView.pcMonkeyProp().isMonkeyVisible());

        runFx(() -> aiView.setMonkeyVisible(true));
        assertTrue(aiView.pcMonkeyProp().isMonkeyVisible());
    }

    @Test
    void 회전_3D_박스가_각_회전각에서_텍스처를_그린다() {
        SpinningFurBoxView box = callFx(() -> new SpinningFurBoxView(96));
        Stage stage = callFx(() -> {
            Stage s = new Stage();
            s.setScene(new Scene(new StackPane(box), 120, 120));
            s.show();
            return s;
        });

        try {
            for (double t : new double[] {0.0, 1.2, 2.5, 4.0}) {
                int opaquePixels = callFx(() -> {
                    box.renderAt(t);
                    SnapshotParameters params = new SnapshotParameters();
                    params.setFill(Color.TRANSPARENT);
                    WritableImage img = box.snapshot(params, null);
                    PixelReader reader = img.getPixelReader();
                    int count = 0;
                    for (int y = 0; y < (int) img.getHeight(); y++) {
                        for (int x = 0; x < (int) img.getWidth(); x++) {
                            if (reader.getColor(x, y).getOpacity() > 0.5) {
                                count++;
                            }
                        }
                    }
                    return count;
                });
                assertTrue(opaquePixels > 400, "t=" + t + "에서 3D 박스 면이 그려져야 한다: " + opaquePixels);
            }
        } finally {
            runFx(() -> {
                box.stop();
                stage.close();
            });
        }
    }
}
