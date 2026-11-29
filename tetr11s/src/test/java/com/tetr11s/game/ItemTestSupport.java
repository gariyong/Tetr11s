package com.tetr11s.game;

import com.tetr11s.game.item.Item;
import com.tetr11s.game.tetromino.Tetromino;

/**
 * 다른 패키지(화면 테스트)에서 아이템 블럭을 원하는 대로 꺼내 쓰기 위한 테스트 전용 도우미.
 * ItemGameManager의 forceNextItem·setRandomSeed는 패키지 안에서만 쓸 수 있어서 여기서 감싼다
 */
public final class ItemTestSupport {

    private ItemTestSupport() {
    }

    /** 다음 블럭에 이 아이템을 강제로 붙이고, 첫 블럭을 떨어뜨려 아이템 블럭이 현재 블럭이 되게 한 뒤 보드를 비운다 */
    public static ItemGameManager startWithItem(Item item, Tetromino type, long seed) {
        ItemGameManager game = new ItemGameManager(Difficulty.NORMAL, false, () -> type);
        game.setRandomSeed(seed);
        game.start();
        game.forceNextItem(item);
        game.hardDrop();
        if (game.isClearing()) {
            game.finishLineClear();
        }
        game.getBoard().clear();
        return game;
    }

    /** 아이템 칸이 2개 이상인 수소 블럭 (고정되면 바로 폭발한다) */
    public static ItemGameManager startWithDoubleHydrogen() {
        for (long seed = 0; seed < 100; seed++) {
            ItemGameManager game = startWithItem(Item.H, Tetromino.O, seed);
            if (game.getCurrentItemCells().size() >= 2) {
                return game;
            }
        }
        throw new AssertionError("수소 2칸짜리 시드를 찾지 못함");
    }
}
