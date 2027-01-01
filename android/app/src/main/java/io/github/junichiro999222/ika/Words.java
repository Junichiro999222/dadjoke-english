package io.github.junichiro999222.ika;

import android.graphics.Rect;
import android.icu.text.BreakIterator;
import com.google.mlkit.vision.text.Text;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 読み取った1行を、タップできる単語に分ける。日本語は空白がないので、辞書で区切る。 */
final class Words {
    static boolean cjk(String s) { return s.codePoints().anyMatch(Words::cjk); }
    static boolean cjk(int c) {
        return c == 'ー' || c == '々' || Character.UnicodeScript.of(c) == Character.UnicodeScript.HAN
                || Character.UnicodeScript.of(c) == Character.UnicodeScript.HIRAGANA || Character.UnicodeScript.of(c) == Character.UnicodeScript.KATAKANA;
    }
    private static boolean kana(String s) { return s.codePoints().allMatch(c -> c == 'ー' || Character.UnicodeScript.of(c) == Character.UnicodeScript.HIRAGANA); }
    private static boolean letter(String s) { return s.codePoints().anyMatch(Character::isLetter); }

    static List<CaptureView.Word> of(Text.Line line, int n) {
        // 文字と、その場所を1文字ずつ並べる。英単語の間には空白を入れる
        StringBuilder s = new StringBuilder();
        List<Rect> at = new ArrayList<>();
        for (Text.Element e : line.getElements()) {
            Rect r = e.getBoundingBox();
            String t = e.getText();
            if (r == null || t.isEmpty()) continue;
            if (s.length() > 0 && !(cjk(s.codePointBefore(s.length())) && cjk(t.codePointAt(0)))) { s.append(' '); at.add(null); }
            List<Rect> each = new ArrayList<>();
            for (Text.Symbol c : e.getSymbols()) for (int i = 0; i < c.getText().length(); i++) each.add(c.getBoundingBox());
            boolean exact = each.size() == t.length() && !each.contains(null);
            for (int i = 0; i < t.length(); i++) {
                at.add(exact ? each.get(i) : new Rect(r.left + r.width() * i / t.length(), r.top, r.left + r.width() * (i + 1) / t.length(), r.bottom));
            }
            s.append(t);
        }
        List<CaptureView.Word> out = new ArrayList<>();
        for (int i = 0; i < s.length(); ) {
            int j = s.indexOf(" ", i);
            if (j < 0) j = s.length();
            String token = s.substring(i, j);
            if (!cjk(token)) add(out, token, at, i, n);
            else {
                BreakIterator b = BreakIterator.getWordInstance(Locale.JAPANESE);
                b.setText(token);
                // 辞書の区切りは「大・き・さ」のように細かいので、ひらがなは前の言葉につなげて押しやすくする
                int from = b.first();
                for (int p = from, q = b.next(); q != BreakIterator.DONE; p = q, q = b.next()) {
                    if (p > from && !(kana(token.substring(p, q)) && letter(token.substring(p - 1, p)))) { add(out, token.substring(from, p), at, i + from, n); from = p; }
                }
                add(out, token.substring(from), at, i + from, n);
            }
            i = j + 1;
        }
        return out;
    }

    private static void add(List<CaptureView.Word> out, String t, List<Rect> at, int from, int n) {
        if (!letter(t)) return;
        Rect box = new Rect(at.get(from));
        for (int i = from + 1; i < from + t.length(); i++) box.union(at.get(i));
        out.add(new CaptureView.Word(t, box, n));
    }
}
