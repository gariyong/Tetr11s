package com.tetr11s.net;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 통신 기록(NetLog)이 파일에 제대로 남는지 */
class NetLogTest {

    @TempDir
    Path dir;

    @AfterEach
    void stopLog() {
        NetLog.stop();
    }

    @Test
    void 시작하면_실행_환경과_기록이_파일에_남는다() throws IOException {
        Path file = NetLog.start(dir);

        NetLog.info("접속 시도: 192.168.0.12:51111");
        NetLog.stop();

        assertEquals(dir.resolve("p2p-0.log"), file);
        String text = read(file);
        assertTrue(text.contains("Tetr11s 시작"), text);
        assertTrue(text.contains("통신 버전 " + Message.PROTOCOL_VERSION), text);
        assertTrue(text.matches("(?s)\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}\\.\\d{3} INFO  \\[.+?\\] .*"), text);
        assertTrue(text.contains("INFO  [" + Thread.currentThread().getName() + "] 접속 시도: 192.168.0.12:51111"), text);
    }

    @Test
    void 문제는_원인_예외의_종류와_메시지와_위치까지_남는다() throws IOException {
        Path file = NetLog.start(dir);

        NetLog.warn("접속 실패: TIMEOUT", new SocketTimeoutException("Connect timed out"));
        NetLog.warn("원인 없는 문제", null);
        NetLog.stop();

        String text = read(file);
        assertTrue(text.contains("WARN  [" + Thread.currentThread().getName() + "] 접속 실패: TIMEOUT"), text);
        assertTrue(text.contains("    java.net.SocketTimeoutException: Connect timed out"), text);
        assertTrue(text.contains("        at com.tetr11s.net.NetLogTest"), text);   // 어디서 났는지
        assertTrue(text.contains("원인 없는 문제"), text);
    }

    @Test
    void 멈추면_더_이상_쓰지_않고_다시_시작해도_한_번씩만_쓴다() throws IOException {
        Path file = NetLog.start(dir);
        NetLog.start(dir);   // 다시 시작: 앞의 기록은 닫힌다
        NetLog.info("한 번만");
        NetLog.stop();
        NetLog.info("멈춘 뒤");

        String text = read(file);
        assertEquals(1, text.split("한 번만", -1).length - 1, text);
        assertFalse(text.contains("멈춘 뒤"), text);
    }

    @Test
    void 기록_파일을_만들_수_없어도_게임은_계속된다() throws IOException {
        Path notDirectory = Files.writeString(dir.resolve("file"), "폴더 자리에 파일이 있음");

        assertNull(NetLog.start(notDirectory));
        NetLog.info("콘솔에만");   // 예외 없이 지나간다
    }

    @Test
    void 처리되지_않은_오류도_남는다() throws Exception {
        Thread.UncaughtExceptionHandler before = Thread.getDefaultUncaughtExceptionHandler();
        try {
            Path file = NetLog.start(dir);
            NetLog.catchUncaughtExceptions();

            Thread thread = new Thread(() -> {
                throw new IllegalStateException("대전 화면에서 난 오류");
            }, "test-crash");
            thread.start();
            thread.join();
            NetLog.stop();

            String text = read(file);
            assertTrue(text.contains("ERROR [test-crash] 처리되지 않은 오류 (스레드 test-crash)"), text);
            assertTrue(text.contains("java.lang.IllegalStateException: 대전 화면에서 난 오류"), text);
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(before);
        }
    }

    private static String read(Path file) throws IOException {
        return Files.readString(file, StandardCharsets.UTF_8);
    }
}
