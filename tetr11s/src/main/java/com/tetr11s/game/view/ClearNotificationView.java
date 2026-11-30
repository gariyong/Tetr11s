package com.tetr11s.game.view;

import java.util.List;

import com.tetr11s.game.ClearResult;
import com.tetr11s.ui.UiSkin;

import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.ParallelTransition;
import javafx.animation.PauseTransition;
import javafx.animation.ScaleTransition;
import javafx.animation.SequentialTransition;
import javafx.animation.TranslateTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.effect.DropShadow;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.util.Duration;

/**
 * 보드 위에 잠깐 떴다 사라지는 줄 삭제 알림 (T-SPIN DOUBLE, B2B, 3 COMBO, PERFECT CLEAR 등).
 *
 * 화면의 refresh()에서 매번 update(game.getLastClear())를 부르면 된다.
 * 블럭을 고정할 때마다 새 ClearResult가 생기므로, 이전과 다른 결과이고 알릴 만한 것일 때만 띄운다.
 *
 * 모양: 터미널 스킨 폰트(굴림 굵게)와 형광 초록 글로우
 * - B2B: 주황, 기술 이름: 초록, 콤보·점수: 옅은 초록, 퍼펙트 클리어: 노랑
 * 움직임: 크게 나타나며 제자리로 줄어듦 → 잠깐 머묾 → 위로 올라가며 사라짐 (약 1.5초)
 */
public class ClearNotificationView extends VBox {

    static final Color PERFECT_CLEAR_COLOR = Color.rgb(255, 211, 106);

    private static final Duration POP_IN = Duration.millis(200);
    private static final Duration HOLD = Duration.millis(900);
    private static final Duration FADE_OUT = Duration.millis(450);
    private static final double RISE = -24;

    private final Font mainFont;
    private final Font subFont;
    private final SequentialTransition animation;
    private ClearResult lastSeen;

    /**
     * @param mainSize 기술 이름 글자 크기 (1인 화면 22, 대전 화면은 보드가 작아서 18 정도)
     */
    public ClearNotificationView(double mainSize) {
        this.mainFont = UiSkin.terminalFont(mainSize, true);
        this.subFont = UiSkin.terminalFont(Math.round(mainSize * 0.68), true);

        setAlignment(Pos.TOP_CENTER);
        setSpacing(2);
        setMouseTransparent(true);
        setOpacity(0);
        setMinSize(0, 0);

        ScaleTransition scaleIn = new ScaleTransition(POP_IN, this);
        scaleIn.setFromX(1.4);
        scaleIn.setFromY(1.4);
        scaleIn.setToX(1);
        scaleIn.setToY(1);
        scaleIn.setInterpolator(Interpolator.EASE_OUT);
        FadeTransition fadeIn = new FadeTransition(POP_IN, this);
        fadeIn.setFromValue(0);
        fadeIn.setToValue(1);

        FadeTransition fadeOut = new FadeTransition(FADE_OUT, this);
        fadeOut.setFromValue(1);
        fadeOut.setToValue(0);
        TranslateTransition rise = new TranslateTransition(FADE_OUT, this);
        rise.setFromY(0);
        rise.setToY(RISE);

        animation = new SequentialTransition(
                new ParallelTransition(scaleIn, fadeIn),
                new PauseTransition(HOLD),
                new ParallelTransition(fadeOut, rise));
    }

    /**
     * 마지막 고정 결과를 넘긴다. 처음 보는 결과이고 알릴 만하면 알림을 새로 띄운다.
     * 같은 결과를 여러 번 넘겨도 한 번만 띄운다.
     *
     * @return 이번 호출로 알림을 새로 띄웠으면 true
     */
    public boolean update(ClearResult result) {
        if (result == null || result == lastSeen) {
            return false;
        }
        lastSeen = result;
        if (!result.isNotable()) {
            return false;
        }
        show(result);
        return true;
    }

    /**
     * UiSkin.wrapBoardWithCrtFrame()으로 감싼 보드 위에 알림을 얹는다.
     * 보드 너비에 맞추고 보이는 영역의 위에서 1/4쯤 내려온 곳에 띄우며, 보드 틀의 크기는 바꾸지 않는다.
     */
    public void attachTo(StackPane boardHolder, BoardView boardView) {
        double visibleHeight = boardView.getHeight() - BoardView.BUFFER_HEIGHT;
        setPrefWidth(boardView.getWidth());
        setMaxWidth(boardView.getWidth());
        setMaxHeight(Region.USE_PREF_SIZE);
        StackPane.setAlignment(this, Pos.TOP_CENTER);
        StackPane.setMargin(this, new Insets(BoardView.BUFFER_HEIGHT + visibleHeight * 0.22, 0, 0, 0));
        boardHolder.getChildren().add(this);
    }

    /** 지금 결과를 이미 본 것으로 처리한다 (화면을 처음 만들 때 예전 결과가 뜨지 않게). */
    public void markSeen(ClearResult result) {
        lastSeen = result;
    }

    /** 알림이 지금 보이는 중인가 (애니메이션 진행 중) */
    public boolean isShowing() {
        return animation.getStatus() == javafx.animation.Animation.Status.RUNNING;
    }

    /** 지금 띄운(또는 마지막으로 띄웠던) 알림의 줄 문구 */
    public List<String> shownLines() {
        return getChildren().stream()
                .map(node -> ((Label) node).getText())
                .toList();
    }

    private void show(ClearResult result) {
        animation.stop();
        getChildren().clear();
        for (String text : result.labels()) {
            getChildren().add(line(text, colorOf(text), text.endsWith("COMBO") ? subFont : mainFont));
        }
        if (result.points() > 0) {
            getChildren().add(line(String.format("+%,d", result.points()), UiSkin.PHOSPHOR_GREEN_DIM, subFont));
        }
        setTranslateY(0);
        setScaleX(1.4);
        setScaleY(1.4);
        setOpacity(0);
        animation.playFromStart();
    }

    private static Color colorOf(String text) {
        if (text.equals("B2B")) {
            return UiSkin.TERMINAL_ORANGE;
        }
        if (text.equals("PERFECT CLEAR")) {
            return PERFECT_CLEAR_COLOR;
        }
        if (text.endsWith("COMBO")) {
            return UiSkin.PHOSPHOR_GREEN_DIM;
        }
        return UiSkin.PHOSPHOR_GREEN;
    }

    private static Label line(String text, Color color, Font font) {
        Label label = new Label(text);
        label.setFont(font);
        label.setTextFill(color);
        DropShadow glow = new DropShadow();
        glow.setColor(color.deriveColor(0, 1, 1, 0.8));
        glow.setRadius(10);
        glow.setSpread(0.25);
        label.setEffect(glow);
        return label;
    }
}
