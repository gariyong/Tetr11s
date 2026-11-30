package com.tetr11s.game;

import java.util.ArrayList;
import java.util.List;

/**
 * 블럭 하나를 고정했을 때 얻은 점수 내역.
 * 화면에서 "T-SPIN DOUBLE", "B2B", "3 COMBO" 같은 알림을 띄우는 데 쓴다.
 *
 * @param lines        이번에 지운 줄 수
 * @param tSpin        T스핀 판정
 * @param backToBack   B2B 보너스(×1.5)를 받았는가
 * @param combo        콤보 수 (줄을 연속으로 지운 횟수 - 1, 콤보가 아니면 0)
 * @param perfectClear 보드를 완전히 비웠는가
 * @param points       이번 고정으로 얻은 점수 (낙하 점수 제외)
 */
public record ClearResult(int lines, TSpin tSpin, boolean backToBack, int combo,
                          boolean perfectClear, int points) {

    /** 줄도 안 지우고 T스핀도 아닌, 알릴 것이 없는 결과 */
    public static final ClearResult NONE = new ClearResult(0, TSpin.NONE, false, 0, false, 0);

    /** 화면에 알릴 만한 결과인가 (줄 삭제, T스핀, 콤보, 퍼펙트 클리어 중 하나라도 있으면 true) */
    public boolean isNotable() {
        return lines > 0 || tSpin != TSpin.NONE;
    }

    /**
     * 알림에 표시할 문구 목록 (위에서 아래 순서).
     * 예: ["B2B", "T-SPIN DOUBLE", "3 COMBO", "PERFECT CLEAR"]
     * 알릴 것이 없으면 빈 목록.
     */
    public List<String> labels() {
        List<String> labels = new ArrayList<>();
        if (!isNotable()) {
            return labels;
        }
        if (backToBack) {
            labels.add("B2B");
        }
        String clear = clearName();
        if (!clear.isEmpty()) {
            labels.add(clear);
        }
        if (combo > 0) {
            labels.add(combo + " COMBO");
        }
        if (perfectClear) {
            labels.add("PERFECT CLEAR");
        }
        return labels;
    }

    // 지운 줄 이름: SINGLE, DOUBLE, TRIPLE, QUAD, 앞에 T스핀 종류를 붙인다
    private String clearName() {
        String count = switch (lines) {
            case 0 -> "";
            case 1 -> "SINGLE";
            case 2 -> "DOUBLE";
            case 3 -> "TRIPLE";
            default -> "QUAD";
        };
        String spin = switch (tSpin) {
            case FULL -> "T-SPIN";
            case MINI -> "T-SPIN MINI";
            case NONE -> "";
        };
        if (spin.isEmpty()) {
            return count;
        }
        return count.isEmpty() ? spin : spin + " " + count;
    }
}
