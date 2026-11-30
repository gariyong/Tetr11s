package com.tetr11s.game.controller;

import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

import com.tetr11s.game.ActiveScreen;
import com.tetr11s.game.view.P2PBattleView;
import com.tetr11s.net.flow.P2PBattle;
import com.tetr11s.settings.KeyBindings;

import javafx.animation.AnimationTimer;
import javafx.scene.Scene;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;

/**
 * P2P 대전 화면의 게임 루프(AnimationTimer 1개)와 키 입력.
 *
 * 매 프레임 P2PBattle을 진행시키고 P2PBattleView를 다시 그린다. 진행 규칙은 모두 P2PBattle에 있다.
 * 키는 설정의 1인용 키(KeyBindings)를 쓴다. P2P 대전에는 일시정지가 없어서 일시정지 키는 무시된다.
 * Esc: 게임 중에는 기권, 결과를 볼 때는 나가기. Enter: 결과를 볼 때 로비로.
 * 누르고 있어서 반복해 들어오는 Esc·Enter는 무시한다 (기권하며 누른 Esc가 결과가 뜨자마자 나가기로 처리되지 않게).
 */
public class P2PBattleController implements ActiveScreen {

    private final P2PBattle battle;
    private final P2PBattleView view;
    private final KeyBindings bindings;
    private final AnimationTimer gameLoop;
    private final Set<KeyCode> held = EnumSet.noneOf(KeyCode.class);   // 지금 눌려 있는 키

    public P2PBattleController(P2PBattle battle, P2PBattleView view, KeyBindings bindings) {
        this.battle = Objects.requireNonNull(battle, "battle");
        this.view = Objects.requireNonNull(view, "view");
        this.bindings = Objects.requireNonNull(bindings, "bindings");
        this.gameLoop = new AnimationTimer() {
            @Override
            public void handle(long now) {
                battle.frame(nowMillis());
                view.refresh();
            }
        };
    }

    public P2PBattleView view() {
        return view;
    }

    @Override
    public void attachToScene(Scene targetScene) {
        Objects.requireNonNull(targetScene, "targetScene");
        targetScene.setOnKeyPressed(this::onKeyPressed);
        targetScene.setOnKeyReleased(this::onKeyReleased);
    }

    @Override
    public void start() {
        battle.start(nowMillis());
        view.refresh();
        gameLoop.start();
    }

    @Override
    public void stop() {
        gameLoop.stop();
        view.stopAnimations();
        releaseAllKeys();
    }

    /** 창 포커스를 잃으면 키를 뗀 신호가 오지 않으므로 모두 뗀 것으로 한다. */
    @Override
    public void releaseAllKeys() {
        held.clear();
        battle.releaseKeys();
    }

    private void onKeyPressed(KeyEvent event) {
        KeyCode code = event.getCode();
        boolean repeat = !held.add(code);
        event.consume();

        if (code == KeyCode.ESCAPE) {
            if (!repeat) {
                battle.escape();
            }
            return;
        }
        if (code == KeyCode.ENTER && !repeat) {
            battle.enter();   // 결과를 볼 때만 반응한다 (Enter를 게임 키로 쓰고 있으면 아래에서 게임 키로도 처리된다)
        }
        GameAction action = bindings.actionFor(code);
        if (action != null) {
            battle.press(action, nowMillis());
        }
    }

    private void onKeyReleased(KeyEvent event) {
        KeyCode code = event.getCode();
        held.remove(code);
        GameAction action = bindings.actionFor(code);
        if (action != null) {
            battle.release(action, nowMillis());
        }
    }

    private static long nowMillis() {
        return System.nanoTime() / 1_000_000;
    }
}