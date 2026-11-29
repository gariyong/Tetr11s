package com.tetr11s.fx;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

/**
 * 화면 테스트의 공통 준비.
 * - JavaFX를 켠다
 * - 테스트마다 사용자 홈을 임시 폴더로 바꿔서, 실제 설정·점수 파일(~/.tetr11s)을 건드리지 않는다
 * - 테스트가 끝나면 남은 안내창을 닫는다
 */
public abstract class FxTestBase {

    @TempDir
    protected Path tempHome;

    private String originalHome;

    @BeforeAll
    static void startJavaFx() {
        FxTestSupport.startToolkit();
    }

    @BeforeEach
    void useTempHome() {
        originalHome = System.getProperty("user.home");
        System.setProperty("user.home", tempHome.toString());
    }

    @AfterEach
    void restoreHome() {
        FxTestSupport.runFx(FxTestSupport::closeOpenDialogs);
        System.setProperty("user.home", originalHome);
    }
}
