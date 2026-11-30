package com.tetr11s.net;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.ConsoleHandler;
import java.util.logging.FileHandler;
import java.util.logging.Formatter;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

/**
 * P2P 통신 기록: 접속이 안 되거나 대전 중에 끊겼을 때 원인을 찾기 위한 로그
 *
 * 앱을 실행하면 ~/.tetr11s/logs/p2p-0.log에 남긴다
 * - 파일이 1MB를 넘으면 p2p-1.log, p2p-2.log ...로 밀려나고, 최대 5개까지 둔다 (0번이 가장 최근)
 * - 같은 PC에서 두 개를 동시에 띄우면 두 번째는 p2p-0.log.1처럼 따로 남긴다
 * - 같은 내용을 콘솔(System.err)에도 찍어서, 개발 중(mvn javafx:run)에는 터미널에서 바로 보인다
 * start()를 부르지 않았으면(테스트) 아무 데도 쓰지 않는다
 * 기록은 문제를 찾는 데만 쓰므로, 파일을 못 만들어도 게임은 그대로 진행한다
 */
public final class NetLog {

    private static final Logger LOG = Logger.getLogger("com.tetr11s.net");
    private static final int FILE_LIMIT_BYTES = 1_000_000;
    private static final int FILE_COUNT = 5;
    private static final List<Handler> HANDLERS = new ArrayList<>();

    static {
        LOG.setUseParentHandlers(false);   // 자바 기본 콘솔 출력은 쓰지 않는다 (start에서 직접 붙임)
        LOG.setLevel(Level.ALL);
    }

    private NetLog() {
    }

    /** 기본 기록 폴더: ~/.tetr11s/logs (설정·점수 파일과 같은 곳) */
    public static Path defaultDirectory() {
        return Paths.get(System.getProperty("user.home"), ".tetr11s", "logs");
    }

    /** 앱을 시작할 때 한 번: 기본 폴더에 기록을 시작한다 */
    public static Path start() {
        return start(defaultDirectory());
    }

    /**
     * directory에 기록을 시작하고 실행 환경을 한 줄 남긴다 (이미 기록 중이면 닫고 새로 시작)
     *
     * @return 기록 파일 경로. 파일을 만들 수 없으면 null (그때는 콘솔에만 찍는다)
     */
    public static synchronized Path start(Path directory) {
        stop();
        ConsoleHandler console = new ConsoleHandler();
        console.setLevel(Level.ALL);
        add(console);

        Path file = null;
        try {
            Files.createDirectories(directory);
            FileHandler handler = new FileHandler(directory.resolve("p2p-%g.log").toString(),
                    FILE_LIMIT_BYTES, FILE_COUNT, true);
            handler.setEncoding("UTF-8");
            add(handler);
            file = directory.resolve("p2p-0.log");
        } catch (IOException | RuntimeException e) {
            warn("기록 파일을 만들 수 없어서 콘솔에만 남깁니다: " + directory, e);
        }

        info("----- Tetr11s 시작: 버전 " + System.getProperty("jpackage.app-version", "개발 실행")
                + ", 통신 버전 " + Message.PROTOCOL_VERSION
                + ", " + System.getProperty("os.name") + " " + System.getProperty("os.version")
                + " (" + System.getProperty("os.arch") + ")"
                + ", Java " + System.getProperty("java.version") + " -----");
        return file;
    }

    /** 기록을 멈추고 파일을 닫는다 (앱을 끝낼 때, 테스트가 끝날 때) */
    public static synchronized void stop() {
        for (Handler handler : HANDLERS) {
            LOG.removeHandler(handler);
            handler.close();
        }
        HANDLERS.clear();
    }

    /**
     * 어디서도 잡지 않은 오류를 기록에 남긴다 (화면 스레드 포함)
     * 대전 중에 갑자기 튕기거나 멈췄다면 원인이 여기에 남는다
     */
    public static void catchUncaughtExceptions() {
        Thread.setDefaultUncaughtExceptionHandler((thread, error) ->
                LOG.log(Level.SEVERE, "처리되지 않은 오류 (스레드 " + thread.getName() + ")", error));
    }

    /** 진행 상황 */
    public static void info(String message) {
        LOG.info(message);
    }

    /** 문제 (cause가 있으면 예외 종류·메시지·위치까지 남긴다) */
    public static void warn(String message, Throwable cause) {
        LOG.log(Level.WARNING, message, cause);
    }

    private static void add(Handler handler) {
        handler.setFormatter(new LineFormatter());
        HANDLERS.add(handler);
        LOG.addHandler(handler);
    }

    /** 한 줄 형식: 2026-12-01 03:12:45.123 WARN [p2p-guest] 메시지 (예외가 있으면 아래에 들여 써서) */
    private static final class LineFormatter extends Formatter {

        private static final DateTimeFormatter TIME =
                DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS").withZone(ZoneId.systemDefault());

        @Override
        public String format(LogRecord record) {
            StringBuilder line = new StringBuilder()
                    .append(TIME.format(Instant.ofEpochMilli(record.getMillis())))
                    .append(' ').append(levelName(record.getLevel()))
                    .append(" [").append(Thread.currentThread().getName()).append("] ")   // 기록은 부른 스레드에서 바로 쓰인다
                    .append(record.getMessage())
                    .append(System.lineSeparator());
            if (record.getThrown() != null) {
                StringWriter trace = new StringWriter();
                record.getThrown().printStackTrace(new PrintWriter(trace));
                for (String traceLine : trace.toString().split("\\R")) {
                    line.append("    ").append(traceLine.replace("\t", "    ")).append(System.lineSeparator());
                }
            }
            return line.toString();
        }

        private static String levelName(Level level) {
            if (level.intValue() >= Level.SEVERE.intValue()) {
                return "ERROR";
            }
            return level.intValue() >= Level.WARNING.intValue() ? "WARN " : "INFO ";
        }
    }
}
