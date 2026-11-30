package com.tetr11s.game;

/**
 * 블럭을 고정할 때의 T스핀 판정 결과.
 *
 * 판정 규칙 (3코너 규칙):
 * - T 블럭이고, 마지막 동작이 회전이어야 한다
 * - T 블럭 중심 주변 네 모서리 중 3곳 이상이 막혀 있어야 한다 (벽, 바닥도 막힌 것으로 본다)
 * - T가 향한 쪽 모서리 2곳이 모두 막혀 있으면 FULL, 아니면 MINI
 * - 단, SRS 마지막 킥(1×2 이동)으로 회전했으면 MINI가 아니라 FULL로 본다
 */
public enum TSpin {
    NONE,
    MINI,
    FULL
}
