package com.tetr11s.audio;

/**
 * 설정에서 선택할 수 있는 배경음악(BGM) 목록.
 * 기본값은 TETRIS(tetris.wav)이다.
 */
public enum BgmTrack {
    TETRIS("TETRIS", "/com/tetr11s/assets/sounds/tetris.wav"),
    YELLOW_FOREST("YELLOW FOREST", "/com/tetr11s/assets/sounds/Yellow Forest.mp3");

    public static final BgmTrack DEFAULT = TETRIS;

    private final String displayName;
    private final String resourcePath;

    BgmTrack(String displayName, String resourcePath) {
        this.displayName = displayName;
        this.resourcePath = resourcePath;
    }

    public String displayName() {
        return displayName;
    }

    public String resourcePath() {
        return resourcePath;
    }

    /** 저장된 문자열에서 트랙을 복원한다. 비어 있거나 알 수 없는 값이면 기본값(TETRIS)을 돌려준다. */
    public static BgmTrack fromSaved(String value) {
        if (value == null || value.isBlank()) {
            return DEFAULT;
        }
        try {
            return BgmTrack.valueOf(value.trim());
        } catch (IllegalArgumentException e) {
            return DEFAULT;
        }
    }
}
