package io.github.junichiro999222.kaeru;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 待っている間のひとこと。イカの暮らしから。全部出すまで同じものは出さない。 */
final class Mood {
    static final String READY = "準備万端！", LOST = "電波の届かない深海にいます…";
    private static final String[] BUSY = {
            "泳いでいます…", "貝を噛み砕いています…", "触腕を伸ばしています…", "アンモナイトを食べています…", "イルカから逃げています…",
            "ジェット噴射で進んでいます…", "体の色を変えています…", "墨をためています…", "墨を吐いて目くらまししています…", "吸盤を磨いています…",
            "3つの心臓を動かしています…", "青い血をめぐらせています…", "深海から浮かび上がっています…", "マッコウクジラをやり過ごしています…", "海の上を飛んでいます…",
            "体をぴかぴか光らせています…", "ヒレをひらひらさせています…", "エビを追いかけています…", "大きな目で見張っています…", "砂にもぐって隠れています…",
            "漁り火に誘われています…", "10本の腕を数えています…"};
    private final List<String> left = new ArrayList<>();

    String next() {
        if (left.isEmpty()) { Collections.addAll(left, BUSY); Collections.shuffle(left); }
        return left.remove(left.size() - 1);
    }
}
