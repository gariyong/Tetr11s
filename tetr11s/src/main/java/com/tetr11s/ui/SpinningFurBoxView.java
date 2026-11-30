package com.tetr11s.ui;

import java.net.URL;
import java.nio.IntBuffer;
import java.util.Arrays;

import javafx.animation.AnimationTimer;
import javafx.scene.canvas.Canvas;
import javafx.scene.image.Image;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.PixelReader;
import javafx.scene.image.PixelWriter;
import javafx.scene.image.WritablePixelFormat;

/**
 * fur_box 5면 텍스처(0=앞, r=오른쪽, l=왼쪽, b=뒤, t=위)를 약간 으스러뜨린 3D 육면체로
 * 투영·회전시키는 소프트웨어 3D 캔버스 위젯.
 *
 * JavaFX 3D SubScene 없이 2D Canvas 픽셀 래스터라이징으로 구현해
 * 소프트웨어 렌더러·헤드리스 테스트·모든 OS에서 동일하게 동작한다.
 */
public class SpinningFurBoxView extends Canvas {

    private static final String ASSET_BASE = "/com/tetr11s/assets/";
    private static final WritablePixelFormat<IntBuffer> ARGB_FORMAT = PixelFormat.getIntArgbInstance();

    private record TextureData(int width, int height, int[] argb) {
    }

    private static final TextureData TEX_FRONT = loadTexture(ASSET_BASE + "fur_box_0.png");
    private static final TextureData TEX_RIGHT = loadTexture(ASSET_BASE + "fur_box_r.png");
    private static final TextureData TEX_LEFT = loadTexture(ASSET_BASE + "fur_box_l.png");
    private static final TextureData TEX_BACK = loadTexture(ASSET_BASE + "fur_box_b.png");
    private static final TextureData TEX_TOP = loadTexture(ASSET_BASE + "fur_box_t.png");

    // 대충 으스러뜨린 육면체 정점 8개 (기본 단위 큐브에서 살짝 납작하고 모서리가 찌그러진 볼록 육면체)
    private static final double[][] BASE_VERTICES = {
            {-0.96,  0.84,  1.04}, // 0: 앞-좌-상
            { 1.02,  0.79,  0.94}, // 1: 앞-우-상
            { 0.94, -0.82,  1.02}, // 2: 앞-우-하
            {-1.03, -0.86,  0.93}, // 3: 앞-좌-하
            {-0.92,  0.88, -0.96}, // 4: 뒤-좌-상
            { 0.97,  0.82, -1.03}, // 5: 뒤-우-상
            { 1.04, -0.84, -0.93}, // 6: 뒤-우-하
            {-0.95, -0.79, -1.01}  // 7: 뒤-좌-하
    };

    private record Face(int v0, int v1, int v2, int v3, TextureData texture, double shadeBias) {
    }

    // 시계/반시계 외향 법선 기준 6면: (UL, UR, LR, LL) 순으로 UV 매핑
    // Front(+Z)=0, Right(+X)=r, Back(-Z)=b, Left(-X)=l, Top(+Y)=t, Bottom(-Y)=t(어둡게)
    private static final Face[] FACES = {
            new Face(0, 1, 2, 3, TEX_FRONT, 1.00),
            new Face(1, 5, 6, 2, TEX_RIGHT, 0.95),
            new Face(5, 4, 7, 6, TEX_BACK,  0.94),
            new Face(4, 0, 3, 7, TEX_LEFT,  0.95),
            new Face(4, 5, 1, 0, TEX_TOP,   1.04),
            new Face(3, 2, 6, 7, TEX_TOP,   0.72)
    };

    private final int pxW;
    private final int pxH;
    private final int[] frameBuffer;
    private final double[] projX = new double[8];
    private final double[] projY = new double[8];
    private final double[] projInvZ = new double[8];
    private final double[] rotX = new double[8];
    private final double[] rotY = new double[8];
    private final double[] rotZ = new double[8];

    private double elapsedSec;
    private long lastNanos;
    private AnimationTimer timer;

    public SpinningFurBoxView(double size) {
        super(size, size);
        this.pxW = Math.max(16, (int) Math.round(size));
        this.pxH = Math.max(16, (int) Math.round(size));
        this.frameBuffer = new int[pxW * pxH];
        setMouseTransparent(true);
        setFocusTraversable(false);
        renderAt(0.35);
        bindLifecycle();
    }

    /** 지정 시각(초)의 회전 상태로 3D 박스를 렌더링한다. */
    public void renderAt(double seconds) {
        this.elapsedSec = seconds;
        Arrays.fill(frameBuffer, 0x00000000);

        double yaw = seconds * 0.95;
        double pitch = 0.44 + Math.sin(seconds * 0.72) * 0.28;
        double roll = Math.cos(seconds * 0.55) * 0.14;

        double cy = Math.cos(yaw);
        double sy = Math.sin(yaw);
        double cx = Math.cos(pitch);
        double sx = Math.sin(pitch);
        double cz = Math.cos(roll);
        double sz = Math.sin(roll);

        double camDist = 4.25;
        double focal = Math.min(pxW, pxH) * 1.18;
        double halfW = pxW * 0.5;
        double halfH = pxH * 0.5;

        for (int i = 0; i < 8; i++) {
            double x = BASE_VERTICES[i][0];
            double y = BASE_VERTICES[i][1];
            double z = BASE_VERTICES[i][2];

            // 1. Y축(좌우) 회전
            double x1 = x * cy + z * sy;
            double z1 = -x * sy + z * cy;
            double y1 = y;

            // 2. X축(상하 기울기) 회전
            double y2 = y1 * cx - z1 * sx;
            double z2 = y1 * sx + z1 * cx;
            double x2 = x1;

            // 3. Z축 미세 흔들림
            double x3 = x2 * cz - y2 * sz;
            double y3 = x2 * sz + y2 * cz;
            double z3 = z2;

            rotX[i] = x3;
            rotY[i] = y3;
            rotZ[i] = z3;

            double depth = camDist - z3;
            double invZ = 1.0 / Math.max(0.5, depth);
            projInvZ[i] = invZ;
            projX[i] = halfW + x3 * focal * invZ;
            projY[i] = halfH - y3 * focal * invZ;
        }

        // 면별 가시성(백페이스 컬링) 및 간단한 방향광 음영으로 2개 삼각형 래스터라이징
        for (Face face : FACES) {
            double ax = projX[face.v1] - projX[face.v0];
            double ay = projY[face.v1] - projY[face.v0];
            double bx = projX[face.v2] - projX[face.v0];
            double by = projY[face.v2] - projY[face.v0];
            // 화면 좌표계(Y 아래)에서 시계방향(cross > 0)이 카메라를 향하는 앞면
            if (ax * by - ay * bx <= 0.0) {
                continue;
            }

            // 3D 법선 기반 간이 조명
            double e1x = rotX[face.v1] - rotX[face.v0];
            double e1y = rotY[face.v1] - rotY[face.v0];
            double e1z = rotZ[face.v1] - rotZ[face.v0];
            double e2x = rotX[face.v3] - rotX[face.v0];
            double e2y = rotY[face.v3] - rotY[face.v0];
            double e2z = rotZ[face.v3] - rotZ[face.v0];
            double nx = e1y * e2z - e1z * e2y;
            double ny = e1z * e2x - e1x * e2z;
            double nz = e1x * e2y - e1y * e2x;
            double nLen = Math.sqrt(nx * nx + ny * ny + nz * nz);
            double light = 0.85;
            if (nLen > 1e-6) {
                // 카메라 우상단 방향 광원 (-0.25, 0.45, 0.85)
                double dot = ((-nx * 0.25 + ny * 0.45 + nz * 0.85) / nLen);
                light = Math.max(0.58, Math.min(1.12, (0.68 + 0.36 * Math.abs(dot)) * face.shadeBias));
            }

            rasterizeTriangle(face.v0, 0.0, 0.0, face.v1, 1.0, 0.0, face.v2, 1.0, 1.0, face.texture, light);
            rasterizeTriangle(face.v0, 0.0, 0.0, face.v2, 1.0, 1.0, face.v3, 0.0, 1.0, face.texture, light);
        }

        PixelWriter writer = getGraphicsContext2D().getPixelWriter();
        writer.setPixels(0, 0, pxW, pxH, ARGB_FORMAT, frameBuffer, 0, pxW);
    }

    private void rasterizeTriangle(int i0, double u0, double v0,
                                   int i1, double u1, double v1,
                                   int i2, double u2, double v2,
                                   TextureData tex, double light) {
        double x0 = projX[i0], y0 = projY[i0], w0 = projInvZ[i0];
        double x1 = projX[i1], y1 = projY[i1], w1 = projInvZ[i1];
        double x2 = projX[i2], y2 = projY[i2], w2 = projInvZ[i2];

        double area = edge(x0, y0, x1, y1, x2, y2);
        if (Math.abs(area) < 1e-4) {
            return;
        }
        double invArea = 1.0 / area;

        int minX = Math.max(0, (int) Math.floor(Math.min(x0, Math.min(x1, x2))));
        int maxX = Math.min(pxW - 1, (int) Math.ceil(Math.max(x0, Math.max(x1, x2))));
        int minY = Math.max(0, (int) Math.floor(Math.min(y0, Math.min(y1, y2))));
        int maxY = Math.min(pxH - 1, (int) Math.ceil(Math.max(y0, Math.max(y1, y2))));

        double uw0 = u0 * w0, vw0 = v0 * w0;
        double uw1 = u1 * w1, vw1 = v1 * w1;
        double uw2 = u2 * w2, vw2 = v2 * w2;

        int texW = tex != null ? tex.width : 1;
        int texH = tex != null ? tex.height : 1;
        int[] texPixels = tex != null ? tex.argb : null;

        for (int py = minY; py <= maxY; py++) {
            double sy = py + 0.5;
            int rowOffset = py * pxW;
            for (int px = minX; px <= maxX; px++) {
                double sx = px + 0.5;
                double b0 = edge(x1, y1, x2, y2, sx, sy) * invArea;
                double b1 = edge(x2, y2, x0, y0, sx, sy) * invArea;
                double b2 = 1.0 - b0 - b1;
                if (b0 < -0.002 || b1 < -0.002 || b2 < -0.002) {
                    continue;
                }

                double invZ = b0 * w0 + b1 * w1 + b2 * w2;
                double u = (b0 * uw0 + b1 * uw1 + b2 * uw2) / invZ;
                double v = (b0 * vw0 + b1 * vw1 + b2 * vw2) / invZ;

                int argb;
                if (texPixels != null) {
                    int tx = clampIndex((int) (u * texW), texW);
                    int ty = clampIndex((int) (v * texH), texH);
                    argb = texPixels[ty * texW + tx];
                } else {
                    argb = 0xFF0066EE;
                }

                frameBuffer[rowOffset + px] = shade(argb, light);
            }
        }
    }

    private static double edge(double ax, double ay, double bx, double by, double px, double py) {
        return (px - ax) * (by - ay) - (py - ay) * (bx - ax);
    }

    private static int clampIndex(int idx, int max) {
        if (idx < 0) {
            return 0;
        }
        return idx >= max ? max - 1 : idx;
    }

    private static int shade(int argb, double factor) {
        int a = (argb >>> 24) & 0xFF;
        int r = Math.min(255, (int) (((argb >>> 16) & 0xFF) * factor));
        int g = Math.min(255, (int) (((argb >>> 8) & 0xFF) * factor));
        int b = Math.min(255, (int) ((argb & 0xFF) * factor));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    public double elapsedSeconds() {
        return elapsedSec;
    }

    public void start() {
        if (timer == null) {
            timer = new AnimationTimer() {
                @Override
                public void handle(long now) {
                    if (lastNanos == 0L) {
                        lastNanos = now;
                        return;
                    }
                    double dt = Math.min(0.1, (now - lastNanos) / 1_000_000_000.0);
                    lastNanos = now;
                    renderAt(elapsedSec + dt);
                }
            };
        }
        lastNanos = 0L;
        timer.start();
    }

    public void stop() {
        if (timer != null) {
            timer.stop();
        }
    }

    private void bindLifecycle() {
        sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (newScene != null) {
                start();
                attachWindowLifecycle(newScene.getWindow());
                newScene.windowProperty().addListener((wObs, oldWin, newWin) -> {
                    if (newWin == null) {
                        stop();
                    } else {
                        attachWindowLifecycle(newWin);
                    }
                });
            } else {
                stop();
            }
        });
    }

    private void attachWindowLifecycle(javafx.stage.Window window) {
        if (window == null) {
            return;
        }
        window.showingProperty().addListener((sObs, wasShowing, isShowing) -> {
            if (!isShowing) {
                stop();
            }
        });
    }

    private static TextureData loadTexture(String resourcePath) {
        URL url = SpinningFurBoxView.class.getResource(resourcePath);
        if (url == null) {
            return null;
        }
        Image img = new Image(url.toExternalForm());
        int w = (int) img.getWidth();
        int h = (int) img.getHeight();
        if (w <= 0 || h <= 0) {
            return null;
        }
        PixelReader reader = img.getPixelReader();
        if (reader == null) {
            return null;
        }
        int[] argb = new int[w * h];
        reader.getPixels(0, 0, w, h, ARGB_FORMAT, argb, 0, w);
        return new TextureData(w, h, argb);
    }
}
