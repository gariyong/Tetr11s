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

    private static MediaPlayer player;
    private static BgmTrack currentTrack = BgmTrack.DEFAULT;
    private static BgmTrack loadedTrack;
    private static double volume = SettingsStore.DEFAULT_BGM_VOLUME;
    private static boolean muted = false;

    private BgmManager() {
    }

    /** 저장된 볼륨·음소거·트랙 설정을 불러와 BGM을 무한 반복 재생한다. */
    public static void start() {
        syncFromStore();
        if (player != null && loadedTrack == currentTrack) {
            player.setVolume(volume);
            player.setMute(muted);
            if (player.getStatus() != MediaPlayer.Status.PLAYING) {
                player.play();
            }
            return;
        }
        playTrack(currentTrack);
    }

    /** 드래그 중 즉시 소리 크기만 반영한다 (디스크 저장은 setVolume으로 분리). */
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

    /** 배경음악 트랙을 변경하고 설정 파일에 저장한다. 재생 중이면 즉시 새 곡으로 전환한다. */
    public static void setTrack(BgmTrack track) {
        BgmTrack target = track == null ? BgmTrack.DEFAULT : track;
        boolean changed = (target != currentTrack);
        currentTrack = target;
        SettingsStore.saveBgmTrack(currentTrack);
        if (player != null && (changed || loadedTrack != currentTrack)) {
            playTrack(currentTrack);
        }
    }

    /** 설정 파일에서 현재 볼륨·음소거·트랙 값을 다시 읽어 재생 중인 플레이어에 즉시 반영한다. */
    public static void syncFromStore() {
        volume = SettingsStore.loadBgmVolume();
        muted = SettingsStore.loadBgmMuted();
        BgmTrack storedTrack = SettingsStore.loadBgmTrack();
        currentTrack = storedTrack;
        if (player != null) {
            if (loadedTrack != currentTrack) {
                playTrack(currentTrack);
            } else {
                player.setVolume(volume);
                player.setMute(muted);
            }
        }
    }

    public static double getVolume() {
        return volume;
    }

    public static boolean isMuted() {
        return muted;
    }

    public static BgmTrack getTrack() {
        return currentTrack;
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
        loadedTrack = null;
    }

    private static void playTrack(BgmTrack track) {
        stop();
        URL url = BgmManager.class.getResource(track.resourcePath());
        if (url == null) {
            System.err.println("배경음악 파일을 찾을 수 없습니다: " + track.resourcePath());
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
            loadedTrack = track;
            player.play();
        } catch (RuntimeException e) {
            System.err.println("배경음악을 초기화할 수 없습니다: " + e.getMessage());
        }
    }

    private static double clamp(double value) {
        if (Double.isNaN(value)) {
            return SettingsStore.DEFAULT_BGM_VOLUME;
        }
        return Math.max(0.0, Math.min(1.0, value));
    }
}
