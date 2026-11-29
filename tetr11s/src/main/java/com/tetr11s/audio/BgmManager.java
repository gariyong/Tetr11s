package com.tetr11s.audio;

import java.net.URL;

import com.tetr11s.settings.SettingsStore;

import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;

/**
 * 앱 실행 중 배경음악(BGM)을 무한 반복 재생하고 볼륨·음소거 상태를 전역 관리한다.
 * MediaPlayer는 정적 필드로 강한 참조를 유지해 재생 중 GC되는 현상을 방지한다.
 */
public final class BgmManager {

    private static final String BGM_RESOURCE = "/com/tetr11s/assets/sounds/Yellow Forest.mp3";

    private static MediaPlayer player;
    private static double volume = SettingsStore.DEFAULT_BGM_VOLUME;
    private static boolean muted = false;

    private BgmManager() {
    }

    /** 저장된 볼륨·음소거 설정을 불러와 BGM을 무한 반복 재생한다. */
    public static void start() {
        syncFromStore();
        if (player != null) {
            player.setVolume(volume);
            player.setMute(muted);
            if (player.getStatus() != MediaPlayer.Status.PLAYING) {
                player.play();
            }
            return;
        }
        URL url = BgmManager.class.getResource(BGM_RESOURCE);
        if (url == null) {
            System.err.println("배경음악 파일을 찾을 수 없습니다: " + BGM_RESOURCE);
            return;
        }
        try {
            Media media = new Media(url.toExternalForm());
            MediaPlayer created = new MediaPlayer(media);
            created.setCycleCount(MediaPlayer.INDEFINITE);
            created.setVolume(volume);
            created.setMute(muted);
            created.setOnError(() -> System.err.println("배경음악 재생 오류: " + created.getError()));
            player = created;
            player.play();
        } catch (RuntimeException e) {
            System.err.println("배경음악을 초기화할 수 없습니다: " + e.getMessage());
        }
    }

    /** 드래그 중 즉시 소리 크기만 반영한다 (디스크 저장은 commitVolume으로 분리). */
    public static void previewVolume(double value) {
        volume = clamp(value);
        if (player != null) {
            player.setVolume(volume);
        }
    }

    /** 볼륨(0.0 ~ 1.0)을 적용하고 설정 파일에 저장한다. */
    public static void setVolume(double value) {
        previewVolume(value);
        SettingsStore.saveBgmVolume(volume);
    }

    /** 음소거 여부를 적용하고 설정 파일에 저장한다. */
    public static void setMuted(boolean mute) {
        muted = mute;
        if (player != null) {
            player.setMute(muted);
        }
        SettingsStore.saveBgmMuted(muted);
    }

    /** 설정 파일에서 현재 볼륨·음소거 값을 다시 읽어 재생 중인 플레이어에 즉시 반영한다. */
    public static void syncFromStore() {
        volume = SettingsStore.loadBgmVolume();
        muted = SettingsStore.loadBgmMuted();
        if (player != null) {
            player.setVolume(volume);
            player.setMute(muted);
        }
    }

    public static double getVolume() {
        return volume;
    }

    public static boolean isMuted() {
        return muted;
    }

    /** 프로그램 종료 시 BGM 재생을 멈추고 리소스를 해제한다. */
    public static void stop() {
        if (player != null) {
            try {
                player.stop();
                player.dispose();
            } catch (RuntimeException ignored) {
            }
            player = null;
        }
    }

    private static double clamp(double value) {
        if (Double.isNaN(value)) {
            return SettingsStore.DEFAULT_BGM_VOLUME;
        }
        return Math.max(0.0, Math.min(1.0, value));
    }
}
