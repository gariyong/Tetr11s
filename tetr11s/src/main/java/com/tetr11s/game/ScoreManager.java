package com.tetr11s.game;

/**
 * 점수, 레벨(속도 단계), 지운 줄 수를 관리함
 * 
 * 점수 규칙 (아래 점수는 모두 × 레벨)
 * - 낙하: 자동 낙하·소프트 드롭은 칸당 1점, 하드 드롭은 칸당 2점
 *   레벨 1(초기 속도)에서는 1점, 속도가 빨라질수록 칸당 점수가 늘어난다
 * - 줄 삭제: 1줄 100, 2줄 300, 3줄 500, 4줄(QUAD) 800
 * - T스핀: 줄 없이 400, 1줄 800, 2줄 1200, 3줄 1600
 *   T스핀 미니: 줄 없이 100, 1줄 200, 2줄 400
 * - B2B: QUAD나 T스핀 줄 삭제를 연속으로 하면 줄 삭제 점수 × 1.5
 *   (사이에 일반 1~3줄 삭제가 끼면 끊긴다, 줄을 안 지운 고정은 영향 없음)
 * - 콤보: 줄을 지운 고정이 연속되면 50 × 콤보 수 (줄을 안 지운 고정이 나오면 끊긴다)
 * - 퍼펙트 클리어: 지우고 나서 보드가 완전히 비면 1줄 800, 2줄 1200, 3줄 1800, 4줄 2000
 *
 * 속도 규칙
 * 10줄을 지울 때마다 레벨이 1 오른다 (최대 15)
*  레벨에 따라 자동 낙하 간격이 짧아진다
 */
public class ScoreManager {

    public static final int LINES_PER_LEVEL = 10;
    public static final int MAX_LEVEL = 15;

    /** 한 번에 지운 줄 수(0~4)별 기본 보너스 */
    private static final int[] LINE_CLEAR_SCORES = {0, 100, 300, 500, 800};
    /** T스핀으로 지운 줄 수(0~3)별 점수 */
    private static final int[] T_SPIN_SCORES = {400, 800, 1200, 1600};
    /** T스핀 미니로 지운 줄 수(0~2)별 점수 */
    private static final int[] T_SPIN_MINI_SCORES = {100, 200, 400};
    /** 퍼펙트 클리어로 지운 줄 수(0~4)별 추가 점수 */
    private static final int[] PERFECT_CLEAR_SCORES = {0, 800, 1200, 1800, 2000};

    public static final int HARD_DROP_POINTS_PER_CELL = 2;
    public static final int COMBO_POINTS = 50;

    private final Difficulty difficulty;
    private final boolean isItemMode;

    private int score;
    private int level;
    private int lines;
    // 줄을 연속으로 지운 횟수 - 1 (-1이면 콤보가 없는 상태)
    private int combo;
    // 마지막 줄 삭제가 QUAD나 T스핀이었는가 (B2B 판정용)
    private boolean backToBackReady;
    private ClearResult lastClear;

    public ScoreManager() {
        this(Difficulty.DEFAULT, false);
    }

    public ScoreManager(Difficulty difficulty) {
        this(difficulty, false);
    }

    /** @param difficulty 레벨이 오를 때 빨라지는 정도를 정한다 */
    public ScoreManager(Difficulty difficulty, boolean isItemMode) {
        this.difficulty = difficulty;
        this.isItemMode= isItemMode;
        reset();
    }

    // 아이템 모드인지 여부를 반환
    public boolean isItemMode() {
        return isItemMode;
    }

    // 새 게임: 점수 0, 레벨 1, 줄 0
    public void reset() {
        score = 0;
        level = 1;
        lines = 0;
        combo = -1;
        backToBackReady = false;
        lastClear = ClearResult.NONE;
    }

    // 블럭이 떨어진 칸 수만큼 점수를 더한다 (자동 낙하, 소프트 드롭).
    public void addDrop(int cells) {
        if (cells <= 0) {
            return;
        }

        score += cells * level;
    }

    // 하드 드롭으로 떨어진 칸 수만큼 점수를 더한다 (칸당 2점).
    public void addHardDrop(int cells) {
        if (cells <= 0) {
            return;
        }
        score += cells * HARD_DROP_POINTS_PER_CELL * level;
    }

    /**
     * 연쇄 반응(아이템 등)으로 줄이 지워졌을 때 쓴다. T스핀, 퍼펙트 클리어 없이 계산한다.
     * 줄을 지우지 않았으면(0) 아무 일도 하지 않는다.
     *
     * @param cleared 한 번에 지운 줄 수 (0~4)
     */
    public void addLineClear(int cleared) {
        if (cleared <= 0) {
            return;
        }
        addLock(cleared, TSpin.NONE, false);
    }

    /**
     * 블럭을 고정했을 때 호출한다. 줄을 안 지웠어도(0) 호출해야 콤보가 끊긴다.
     * 점수는 지우기 전 레벨로 계산하고, 지운 줄 수에 따라 레벨을 올린다.
     *
     * @param cleared      이번 고정으로 지운 줄 수
     * @param tSpin        T스핀 판정
     * @param perfectClear 지우고 나서 보드가 완전히 비는가
     * @return 이번 고정의 점수 내역 (getLastClear()로도 볼 수 있다)
     */
    public ClearResult addLock(int cleared, TSpin tSpin, boolean perfectClear) {
        int lineCount = Math.max(0, cleared);
        TSpin spin = tSpin == null ? TSpin.NONE : tSpin;
        if (lineCount == 0) {
            combo = -1;
        }

        int points = clearPoints(lineCount, spin);
        boolean difficult = lineCount > 0 && (lineCount >= 4 || spin != TSpin.NONE);
        boolean b2b = difficult && backToBackReady;
        if (b2b) {
            points = points * 3 / 2;
        }
        if (lineCount > 0) {
            backToBackReady = difficult;   // 일반 1~3줄 삭제는 B2B를 끊는다
            combo++;
            points += COMBO_POINTS * combo;
            if (perfectClear) {
                points += PERFECT_CLEAR_SCORES[Math.min(lineCount, PERFECT_CLEAR_SCORES.length - 1)];
            }
        }
        points *= level;
        score += points;

        ClearResult result = new ClearResult(lineCount, spin, b2b, Math.max(0, combo),
                perfectClear && lineCount > 0, points);
        lastClear = result;

        if (lineCount > 0) {
            lines += lineCount;
            level = Math.min(MAX_LEVEL, 1 + lines / LINES_PER_LEVEL);
        }
        return result;
    }

    // 레벨을 곱하기 전의 줄 삭제 / T스핀 점수
    private static int clearPoints(int lineCount, TSpin spin) {
        return switch (spin) {
            case FULL -> T_SPIN_SCORES[Math.min(lineCount, T_SPIN_SCORES.length - 1)];
            case MINI -> T_SPIN_MINI_SCORES[Math.min(lineCount, T_SPIN_MINI_SCORES.length - 1)];
            case NONE -> LINE_CLEAR_SCORES[Math.min(lineCount, LINE_CLEAR_SCORES.length - 1)];
        };
    }

    /** 마지막으로 블럭을 고정했을 때의 점수 내역 (화면 알림용) */
    public ClearResult lastClear() {
        return lastClear;
    }

    /** 지금 이어지고 있는 콤보 수 (콤보가 없으면 0) */
    public int combo() {
        return Math.max(0, combo);
    }

    public int score() {
        return score;
    }

    public int level() {
        return level;
    }

    public int lines() {
        return lines;
    }

    // 현재 레벨의 자동 낙하 간격(ms)
    public long dropIntervalMillis() {
        return dropIntervalMillis(level, difficulty);
    }

    public Difficulty difficulty(){
        return difficulty;
    }

    /**
     * 레벨별 자동 낙하 간격(ms). 테트리스 가이드라인 기반 약간 가파른 공식:
     * (0.78 - (레벨 - 1) × 0.008) ^ (레벨 - 1) 초
     * 레벨 1 = 1000ms, 2 = 772ms, 3 = 584ms, 5 = 313ms, 10 = 45ms, 15 = 4ms
     */
    public static long dropIntervalMillis(int level) {
        int lv = Math.max(1, Math.min(MAX_LEVEL, level));
        double seconds = Math.pow(0.78 - (lv - 1) * 0.008, lv - 1);
        
        return Math.max(1, Math.round(seconds * 1000));
    }

    /**
     * 난이도를 반영한 낙하 간격(ms)
     *
     * 간격을 속도(1초에 떨어지는 칸 수)로 바꾼 뒤, 레벨 1보다 늘어난 속도에만 난이도 배율을 곱한다
     * 그래서 레벨 1은 모든 난이도가 1000ms이고, Normal은 위의 기본 공식과 같다
     * 레벨 5 = Easy 363ms / Normal 313ms / Hard 275ms, 레벨 10 = 56 / 45 / 38ms
     */
    public static long dropIntervalMillis(int level, Difficulty difficulty) {
        double startSpeed = 1000.0 / dropIntervalMillis(1);
        double normalSpeed = 1000.0 / dropIntervalMillis(level);
        double speed = startSpeed + (normalSpeed - startSpeed) * difficulty.speedUpRate();

        return Math.max(1, Math.round(1000.0 / speed));
    }
}