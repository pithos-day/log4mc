package day.pithos.log4mc.capture;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import day.pithos.log4mc.config.StrictJson;
import java.util.Arrays;

/** コマンドで外から書き込まれる内容。 */
sealed interface Note {
    int MAX_NAME_LENGTH = 64;
    /** 行動が終わったことを表す。 */
    String NO_ACTIVITY = "-";
    String USAGE = """
            引数が正しくありません
            /log4mc mark <プレイヤー> <ラベル> [JSON のオブジェクト]
            /log4mc activity <プレイヤー> <行動の名前。終わったら ->""";

    /** 目印。 @param data 付いていなければ null */
    record Mark(String player, String label, JsonObject data) implements Note {}

    /** 今している行動。 @param name 何もしていなければ null */
    record Activity(String player, String name) implements Note {}

    String player();

    /** @throws IllegalArgumentException 書き方の誤り。メッセージは、そのまま返答にできる */
    static Note parse(String[] args) {
        String kind = args.length == 0 ? "" : args[0];
        if (kind.equals("mark") && args.length >= 3) {
            return new Mark(args[1], checkName(args[2]), data(args));
        }
        if (kind.equals("activity") && args.length == 3) {
            return new Activity(args[1], args[2].equals(NO_ACTIVITY) ? null : checkName(args[2]));
        }
        throw new IllegalArgumentException(USAGE);
    }

    private static String checkName(String name) {
        if (name.isEmpty() || name.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("名前は 1〜" + MAX_NAME_LENGTH + " 文字にしてください: " + name);
        }
        return name;
    }

    private static JsonObject data(String[] args) {
        if (args.length == 3) {
            return null;
        }
        // 空白で分けて渡されるので、つなぎ直す
        String text = String.join(" ", Arrays.copyOfRange(args, 3, args.length));
        try {
            return StrictJson.object(text);
        } catch (JsonParseException e) {
            throw new IllegalArgumentException(e.getMessage(), e);
        }
    }
}
