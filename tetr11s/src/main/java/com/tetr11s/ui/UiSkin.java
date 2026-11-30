package com.tetr11s.ui;

import java.net.URL;

import com.tetr11s.game.view.BoardView;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.effect.BlendMode;
import javafx.scene.effect.DropShadow;
import javafx.scene.image.Image;
import javafx.scene.layout.Background;
import javafx.scene.layout.BackgroundFill;
import javafx.scene.layout.BackgroundImage;
import javafx.scene.layout.BackgroundPosition;
import javafx.scene.layout.BackgroundRepeat;
import javafx.scene.layout.BackgroundSize;
import javafx.scene.layout.Border;
import javafx.scene.layout.BorderImage;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.BorderRepeat;
import javafx.scene.layout.BorderWidths;
import javafx.scene.layout.CornerRadii;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.stage.Stage;
import javafx.stage.Window;

/**
 * 전 화면 공통 산업용 철판 + 9-Slice CRT 베젤 + 초록 터미널 팝업 스킨 유틸리티.
 */
public final class UiSkin {

    public static final String TERMINAL_FONT = "Gulim";
    public static final Color PHOSPHOR_GREEN = Color.rgb(3, 250, 5);
    public static final Color PHOSPHOR_GREEN_DIM = Color.rgb(125, 220, 128);
    public static final Color TERMINAL_ORANGE = Color.rgb(255, 105, 15);
    public static final Color TERMINAL_BG = Color.rgb(16, 21, 17);

    private static final String ASSET_BASE = "/com/tetr11s/assets/";
    private static final double FRAME_SLICE_PX = 28.0;

    private static final Image IMG_METAL_TILE = loadImage(ASSET_BASE + "metal_tile.png");
    private static final Image IMG_FRAME_9SLICE = loadImage(ASSET_BASE + "frame_0.png");
    private static final Image IMG_CRT_SCANLINE = loadImage(ASSET_BASE + "crt_0.png");

    private UiSkin() {
    }

    public static Image metalTileImage() {
        return IMG_METAL_TILE;
    }

    public static Image frameImage() {
        return IMG_FRAME_9SLICE;
    }

    public static Image crtScanlineImage() {
        return IMG_CRT_SCANLINE;
    }

    public static Font terminalFont(double size, boolean bold) {
        return Font.font(TERMINAL_FONT, bold ? FontWeight.BOLD : FontWeight.NORMAL, size);
    }

    /** 다이아몬드 체크 철판 타일 배경을 적용한다. */
    public static void applyMetalBackground(Region region) {
        BackgroundFill base = new BackgroundFill(Color.rgb(16, 18, 22), CornerRadii.EMPTY, Insets.EMPTY);
        if (IMG_METAL_TILE != null) {
            BackgroundImage tile = new BackgroundImage(
                    IMG_METAL_TILE,
                    BackgroundRepeat.REPEAT,
                    BackgroundRepeat.REPEAT,
                    BackgroundPosition.DEFAULT,
                    new BackgroundSize(256, 256, false, false, false, false));
            region.setBackground(new Background(java.util.List.of(base), java.util.List.of(tile)));
        } else {
            region.setBackground(new Background(base));
        }
    }

    /** 어두운 철판 비네팅 레이어(마우스 투명)를 생성한다. */
    public static Region createMetalScrim(double alpha) {
        Region scrim = new Region();
        scrim.setMouseTransparent(true);
        scrim.setStyle(String.format("-fx-background-color: rgba(8, 11, 13, %.2f);", alpha));
        return scrim;
    }

    /** 9-Slice CRT 베젤(frame_0.png) 보더를 생성한다. */
    public static Border createCrtBorder(double borderWidth) {
        if (IMG_FRAME_9SLICE == null) {
            return Border.EMPTY;
        }
        BorderImage borderImage = new BorderImage(
                IMG_FRAME_9SLICE,
                new BorderWidths(borderWidth),
                Insets.EMPTY,
                new BorderWidths(FRAME_SLICE_PX),
                false,
                BorderRepeat.STRETCH,
                BorderRepeat.STRETCH);
        return new Border(borderImage);
    }

    /** 지정 노드를 9-Slice CRT 베젤 + 어두운 CRT 내부 + 선택적 스캔라인 오버레이로 감싼다. */
    public static StackPane wrapCrtPanel(Node content, double borderWidth, Insets innerPadding, boolean withScanline) {
        StackPane inner = new StackPane(content);
        inner.setPadding(innerPadding);
        inner.setBackground(new Background(new BackgroundFill(Color.rgb(15, 19, 17, 0.94), new CornerRadii(4), Insets.EMPTY)));

        StackPane wrapper = new StackPane(inner);
        wrapper.setBorder(createCrtBorder(borderWidth));
        wrapper.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);

        if (withScanline && IMG_CRT_SCANLINE != null) {
            Region scanline = createScanlineOverlay(0.08);
            wrapper.getChildren().add(scanline);
        }
        return wrapper;
    }

    /**
     * 테트리스 보드 전용 CRT 베젤 래퍼:
     * 위쪽 버퍼 2줄(BUFFER_HEIGHT)은 가리지 않고, 보이는 20줄 영역 외곽을 frame_0.png 9-slice로 감싼다.
     */
    public static StackPane wrapBoardWithCrtFrame(BoardView boardView) {
        return wrapBoardWithCrtFrame(boardView, 8.0);
    }

    public static StackPane wrapBoardWithCrtFrame(BoardView boardView, double bezel) {
        double visibleHeight = boardView.getHeight() - BoardView.BUFFER_HEIGHT;

        Region frame = new Region();
        frame.setMouseTransparent(true);
        frame.setBorder(createCrtBorder(bezel));
        frame.setBackground(new Background(new BackgroundFill(Color.rgb(12, 15, 14, 0.92), new CornerRadii(4), Insets.EMPTY)));
        frame.setPrefSize(boardView.getWidth() + bezel * 2, visibleHeight + bezel * 2);
        frame.setMinSize(boardView.getWidth() + bezel * 2, visibleHeight + bezel * 2);
        frame.setMaxSize(boardView.getWidth() + bezel * 2, visibleHeight + bezel * 2);

        StackPane holder = new StackPane(frame, boardView);
        holder.setAlignment(Pos.TOP_CENTER);
        StackPane.setMargin(frame, new Insets(BoardView.BUFFER_HEIGHT - bezel, 0, 0, 0));
        StackPane.setMargin(boardView, new Insets(0, bezel, bezel, bezel));
        holder.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        return holder;
    }

    /** crt_0.png 심리스 RGB 스캔라인 오버레이 레이어 (마우스 투명). */
    public static Region createScanlineOverlay(double opacity) {
        Region scanline = new Region();
        scanline.setMouseTransparent(true);
        scanline.setOpacity(opacity);
        scanline.setBlendMode(BlendMode.HARD_LIGHT);
        if (IMG_CRT_SCANLINE != null) {
            BackgroundImage tile = new BackgroundImage(
                    IMG_CRT_SCANLINE,
                    BackgroundRepeat.REPEAT,
                    BackgroundRepeat.REPEAT,
                    BackgroundPosition.DEFAULT,
                    new BackgroundSize(128, 128, false, false, false, false));
            scanline.setBackground(new Background(tile));
        }
        return scanline;
    }

    /** 초록 글씨 레트로 터미널 팝업 카드(반전 헤더 바 + 직각 녹색 외곽선 + 영역 구분선 + 미세 스캔라인). */
    public static StackPane createTerminalPopupCard(String barTitle, Node... bodyNodes) {
        Label barLeft = new Label("■ " + barTitle);
        barLeft.setFont(terminalFont(13, true));
        barLeft.setTextFill(Color.rgb(10, 16, 11));

        Label barRight = new Label("[X]");
        barRight.setFont(terminalFont(13, true));
        barRight.setTextFill(Color.rgb(10, 16, 11));

        BorderPane titleBar = new BorderPane();
        titleBar.setLeft(barLeft);
        titleBar.setRight(barRight);
        titleBar.setPadding(new Insets(5, 12, 5, 12));
        titleBar.setStyle("-fx-background-color: #03fa05;");

        VBox body = new VBox(12, bodyNodes);
        body.setAlignment(Pos.CENTER);
        body.setPadding(new Insets(22, 36, 24, 36));

        VBox window = new VBox(titleBar, body);
        window.setMinWidth(380);
        window.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);

        StackPane card = new StackPane(window);
        if (IMG_CRT_SCANLINE != null) {
            card.getChildren().add(createScanlineOverlay(0.07));
        }
        card.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        card.setStyle(
                "-fx-background-color: #101611;"
                + "-fx-border-color: #03fa05;"
                + "-fx-border-width: 2;");
        DropShadow glow = new DropShadow();
        glow.setColor(Color.rgb(3, 250, 5, 0.35));
        glow.setRadius(18);
        glow.setSpread(0.12);
        card.setEffect(glow);
        return card;
    }

    /** 터미널 팝업 내부 영역 구분선. */
    public static Region terminalDivider() {
        Region line = new Region();
        line.setPrefHeight(1);
        line.setMinHeight(1);
        line.setMaxHeight(1);
        line.setMaxWidth(Double.MAX_VALUE);
        line.setStyle("-fx-background-color: rgba(3, 250, 5, 0.45);");
        return line;
    }

    /** 팝업 뒤 반투명 암막 컨테이너. */
    public static VBox createTerminalOverlay(Node card) {
        VBox overlay = new VBox(card);
        overlay.setAlignment(Pos.CENTER);
        overlay.setStyle("-fx-background-color: rgba(6, 9, 7, 0.82);");
        overlay.setVisible(false);
        overlay.setMouseTransparent(true);
        return overlay;
    }

    /** JavaFX Alert 다이얼로그를 프로젝트 공통 초록 레트로 터미널 스타일로 꾸민다. */
    public static void styleTerminalAlert(Alert alert, String headerTitle, String message, Window owner) {
        if (owner != null && owner.isShowing()) {
            alert.initOwner(owner);
        }
        DialogPane pane = alert.getDialogPane();
        pane.setGraphic(null);
        pane.setMinWidth(360);
        pane.setPadding(Insets.EMPTY);
        pane.setStyle(
                "-fx-background-color: #101611;"
                + "-fx-border-color: #03fa05;"
                + "-fx-border-width: 2;"
                + "-fx-font-family: 'Gulim', 'Dotum', 'Malgun Gothic';");

        Label barLeft = new Label("■ SYSTEM // " + (headerTitle == null || headerTitle.isBlank() ? "NOTICE" : headerTitle));
        barLeft.setFont(terminalFont(13, true));
        barLeft.setTextFill(Color.rgb(10, 16, 11));

        Label barRight = new Label("[!]");
        barRight.setFont(terminalFont(13, true));
        barRight.setTextFill(Color.rgb(10, 16, 11));

        BorderPane titleBar = new BorderPane();
        titleBar.setLeft(barLeft);
        titleBar.setRight(barRight);
        titleBar.setPadding(new Insets(6, 12, 6, 12));
        titleBar.setStyle("-fx-background-color: #03fa05;");
        pane.setHeader(titleBar);

        Label bodyLabel = new Label(message == null ? "" : message);
        bodyLabel.setFont(terminalFont(14, false));
        bodyLabel.setTextFill(PHOSPHOR_GREEN);
        bodyLabel.setWrapText(true);
        bodyLabel.setMaxWidth(340);

        VBox contentBox = new VBox(10, bodyLabel, terminalDivider());
        contentBox.setPadding(new Insets(18, 20, 6, 20));
        contentBox.setStyle("-fx-background-color: #101611;");
        pane.setContent(contentBox);

        Node okNode = pane.lookupButton(ButtonType.OK);
        if (okNode instanceof Button okButton) {
            String baseStyle =
                    "-fx-background-color: #0b120c;"
                    + "-fx-text-fill: #03fa05;"
                    + "-fx-border-color: #03fa05;"
                    + "-fx-border-width: 1.5;"
                    + "-fx-background-radius: 0;"
                    + "-fx-border-radius: 0;"
                    + "-fx-padding: 5 22 5 22;"
                    + "-fx-font-family: 'Gulim', 'Dotum', 'Malgun Gothic';"
                    + "-fx-font-size: 14px;"
                    + "-fx-font-weight: bold;";
            String hoverStyle =
                    "-fx-background-color: #ff690f;"
                    + "-fx-text-fill: #0b120c;"
                    + "-fx-border-color: #ffd36a;"
                    + "-fx-border-width: 1.5;"
                    + "-fx-background-radius: 0;"
                    + "-fx-border-radius: 0;"
                    + "-fx-padding: 5 22 5 22;"
                    + "-fx-font-family: 'Gulim', 'Dotum', 'Malgun Gothic';"
                    + "-fx-font-size: 14px;"
                    + "-fx-font-weight: bold;";
            okButton.setText("확인");
            okButton.setCursor(Cursor.HAND);
            okButton.setStyle(baseStyle);
            okButton.setOnMouseEntered(event -> okButton.setStyle(hoverStyle));
            okButton.setOnMouseExited(event -> okButton.setStyle(baseStyle));
        }

        alert.setOnShowing(event -> {
            if (pane.getScene() != null && pane.getScene().getWindow() instanceof Stage dialogStage) {
                if (owner instanceof Stage ownerStage && !ownerStage.getIcons().isEmpty()) {
                    dialogStage.getIcons().setAll(ownerStage.getIcons());
                }
            }
        });
    }

    private static Image loadImage(String resourcePath) {
        URL url = UiSkin.class.getResource(resourcePath);
        return url == null ? null : new Image(url.toExternalForm());
    }
}
