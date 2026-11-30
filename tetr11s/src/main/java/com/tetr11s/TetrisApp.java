package com.tetr11s;

import com.tetr11s.app.ScreenManager;
import com.tetr11s.audio.BgmManager;
import com.tetr11s.net.NetLog;

import javafx.application.Application;
import javafx.scene.image.Image;
import javafx.stage.Stage;
/**
 * TetrisApp 애서는 시작화면만 실행
 * 따라서 ScreenManager 로 showStartMenu 만 불러옴
 */
public class TetrisApp extends Application {

    private ScreenManager screen;

    @Override
    public void start(Stage stage) throws Exception {
        NetLog.start();                     // ~/.tetr11s/logs/p2p-0.log (통신 문제를 찾을 때 쓰는 기록)
        NetLog.catchUncaughtExceptions();   // 갑자기 튕길 때 원인도 같은 기록에 남긴다
        BgmManager.start();
        addIcons(stage);
        screen = new ScreenManager(stage);
        screen.showStartMenu();
    }

    @Override 
    public void stop(){
        BgmManager.stop();
        if(screen != null){
            screen.shutdown();
        }
        NetLog.info("----- Tetr11s 종료 -----");
        NetLog.stop();
    }

    /** 창 제목줄·작업 표시줄 아이콘. 크기별로 넣어 두면 OS가 알맞은 것을 고른다 */
    private static void addIcons(Stage stage) {
        for (String name : new String[] {"tetr11s_32.png", "tetr11s_256.png"}) {
            var url = TetrisApp.class.getResource("/com/tetr11s/assets/icon/" + name);
            if (url != null) {
                stage.getIcons().add(new Image(url.toExternalForm()));
            }
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}