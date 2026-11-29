package com.tetr11s.fx;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import javafx.application.Platform;
import javafx.event.Event;
import javafx.event.EventTarget;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Labeled;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.text.Text;
import javafx.stage.Stage;
import javafx.stage.Window;

/**
 * 화면(JavaFX) 테스트용 도우미.
 *
 * - JavaFX는 테스트 전체에서 한 번만 켠다. 기본은 창을 띄우지 않는 Monocle 헤드리스 모드이고,
 *   실제 창을 보면서 돌리고 싶으면 -Dtetr11s.test.headed=true 를 준다
 * - 화면 코드는 JavaFX 스레드에서만 다룰 수 있어서, runFx/callFx로 그 스레드에서 실행하고 끝날 때까지 기다린다
 */
public final class FxTestSupport {

    private static final long TIMEOUT_SECONDS = 20;
    private static boolean started;

    private FxTestSupport() {
    }

    /** JavaFX를 켠다 (이미 켜져 있으면 아무것도 안 함) */
    public static synchronized void startToolkit() {
        if (started) {
            return;
        }
        // JavaFX는 글꼴·미디어 DLL을 처음 쓸 때 user.home 아래에 풀어 둔다.
        // 테스트마다 user.home을 임시 폴더로 바꾸므로, 그 폴더를 지울 수 있게 캐시 위치를 실제 홈으로 고정한다
        if (System.getProperty("javafx.cachedir") == null) {
            System.setProperty("javafx.cachedir",
                    java.nio.file.Paths.get(System.getProperty("user.home"), ".openjfx", "cache").toString());
        }
        if (!Boolean.getBoolean("tetr11s.test.headed")) {
            System.setProperty("glass.platform", "Monocle");
            System.setProperty("monocle.platform", "Headless");
            System.setProperty("prism.order", "sw");
        }
        CountDownLatch ready = new CountDownLatch(1);
        try {
            Platform.startup(ready::countDown);
        } catch (IllegalStateException alreadyStarted) {
            ready.countDown();
        }
        await(ready, "JavaFX 시작");
        // 테스트 중 창을 모두 닫아도 JavaFX가 꺼지지 않게 한다
        Platform.setImplicitExit(false);
        started = true;
    }

    public interface FxAction {
        void run() throws Exception;
    }

    /** JavaFX 스레드에서 실행하고 끝날 때까지 기다린다. 안에서 난 예외는 테스트 실패로 다시 던진다 */
    public static void runFx(FxAction action) {
        callFx(() -> {
            action.run();
            return null;
        });
    }

    /** JavaFX 스레드에서 값을 계산해 돌려준다 */
    public static <T> T callFx(Callable<T> action) {
        if (Platform.isFxApplicationThread()) {
            try {
                return action.call();
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        }
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> error = new AtomicReference<>();
        CountDownLatch done = new CountDownLatch(1);
        Platform.runLater(() -> {
            try {
                result.set(action.call());
            } catch (Throwable t) {
                error.set(t);
            } finally {
                done.countDown();
            }
        });
        await(done, "JavaFX 작업");
        if (error.get() != null) {
            throw new AssertionError("JavaFX 스레드에서 예외가 났습니다", error.get());
        }
        return result.get();
    }

    /** 앞서 JavaFX 스레드에 예약된 일(runLater)이 모두 끝날 때까지 기다린다 */
    public static void flushFx() {
        runFx(() -> { });
    }

    /**
     * 안내창(Alert.showAndWait)을 띄울 수 있는 동작을 실행하고, 뜬 안내창은 바로 닫는다.
     * showAndWait는 창이 닫힐 때까지 돌아오지 않는데, 그동안 JavaFX가 예약된 일(runLater)을 계속 처리하므로
     * 동작 직전에 "안내창 닫기"를 예약해 두면 안내창이 뜨자마자 닫힌다
     *
     * @return 닫은 안내창 수 (안내창이 떴는지 확인할 때 쓴다)
     */
    public static int runFxClosingDialogs(FxAction action) {
        return callFx(() -> {
            int[] closed = {0};
            Platform.runLater(() -> closed[0] += closeOpenDialogs());
            action.run();
            return closed[0];
        });
    }

    /** 지금 열려 있는 안내창(DialogPane이 들어 있는 창)을 모두 닫는다 */
    public static int closeOpenDialogs() {
        int closed = 0;
        for (Window window : new ArrayList<>(Window.getWindows())) {
            if (window instanceof Stage stage && stage.getScene() != null
                    && stage.getScene().getRoot() instanceof DialogPane) {
                stage.close();
                closed++;
            }
        }
        return closed;
    }

    /**
     * 조건이 참이 될 때까지 기다린다 (게임 루프처럼 시간이 흘러야 바뀌는 상태를 볼 때).
     * 조건은 JavaFX 스레드에서 검사한다
     */
    public static void waitUntil(Callable<Boolean> condition, long timeoutMs, String what) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (!Boolean.TRUE.equals(callFx(condition))) {
            if (System.currentTimeMillis() > deadline) {
                throw new AssertionError(what + " 상태가 " + timeoutMs + "ms 안에 되지 않았습니다");
            }
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError(what + " 대기 중 중단됨", e);
            }
        }
    }

    /** 컨트롤러의 onKeyPressed·onKeyReleased에 바로 넘길 키 이벤트 */
    public static KeyEvent keyPressed(KeyCode code) {
        return keyEvent(KeyEvent.KEY_PRESSED, code, false);
    }

    public static KeyEvent keyReleased(KeyCode code) {
        return keyEvent(KeyEvent.KEY_RELEASED, code, false);
    }

    /** 키를 눌렀다 뗀다 (KEY_PRESSED → KEY_RELEASED) */
    public static void pressKey(EventTarget target, KeyCode code) {
        pressKey(target, code, false);
    }

    public static void pressKey(EventTarget target, KeyCode code, boolean shift) {
        runFx(() -> {
            Event.fireEvent(target, keyEvent(KeyEvent.KEY_PRESSED, code, shift));
            Event.fireEvent(target, keyEvent(KeyEvent.KEY_RELEASED, code, shift));
        });
    }

    private static KeyEvent keyEvent(javafx.event.EventType<KeyEvent> type, KeyCode code, boolean shift) {
        return new KeyEvent(type, "", code.getName(), code, shift, false, false, false);
    }

    /** 화면 안의 모든 글자(라벨·버튼·Text)를 위에서부터 모은다 */
    public static List<String> texts(Node root) {
        return callFx(() -> {
            List<String> out = new ArrayList<>();
            collectTexts(root, out);
            return out;
        });
    }

    /** 화면 안에 이 글자를 포함한 라벨이 있는가 */
    public static boolean hasText(Node root, String fragment) {
        return texts(root).stream().anyMatch(t -> t != null && t.contains(fragment));
    }

    private static void collectTexts(Node node, List<String> out) {
        if (node instanceof Labeled labeled) {
            out.add(labeled.getText());
            return;   // 라벨 안쪽의 Text는 같은 글자를 그리는 내부 부품이라 다시 세지 않는다
        } else if (node instanceof Text text) {
            out.add(text.getText());
        }
        if (node instanceof ScrollPane scroll && scroll.getContent() != null) {
            collectTexts(scroll.getContent(), out);
        }
        if (node instanceof Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                collectTexts(child, out);
            }
        }
    }

    /** 조건을 만족하는 첫 노드를 찾는다 (ScrollPane 안쪽까지) */
    public static <T extends Node> T find(Node root, Class<T> type, java.util.function.Predicate<T> condition) {
        return callFx(() -> findIn(root, type, condition));
    }

    private static <T extends Node> T findIn(Node node, Class<T> type, java.util.function.Predicate<T> condition) {
        if (type.isInstance(node) && condition.test(type.cast(node))) {
            return type.cast(node);
        }
        List<Node> children = new ArrayList<>();
        if (node instanceof ScrollPane scroll && scroll.getContent() != null) {
            children.add(scroll.getContent());
        }
        if (node instanceof Parent parent) {
            children.addAll(parent.getChildrenUnmodifiable());
        }
        for (Node child : children) {
            T found = findIn(child, type, condition);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static void await(CountDownLatch latch, String what) {
        try {
            if (!latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                throw new AssertionError(what + "이 " + TIMEOUT_SECONDS + "초 안에 끝나지 않았습니다");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(what + " 대기 중 중단됨", e);
        }
    }
}
