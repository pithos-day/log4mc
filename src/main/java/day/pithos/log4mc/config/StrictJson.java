package day.pithos.log4mc.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import java.io.IOException;
import java.io.StringReader;

/** 人やほかのツールが書いた JSON を、規格どおりのものだけ受け付ける。 */
public final class StrictJson {
    private StrictJson() {}

    /** @throws JsonParseException オブジェクト1つでなければ、理由を付けて投げる */
    public static JsonObject object(String text) {
        JsonElement root;
        try (JsonReader reader = new JsonReader(new StringReader(text))) {
            reader.setStrictness(Strictness.STRICT);
            root = JsonParser.parseReader(reader);
            reader.peek(); // 後ろに余分な内容があれば、例外になる
        } catch (IOException | JsonParseException e) {
            throw new JsonParseException("JSON が壊れています: " + e.getMessage(), e);
        }
        if (!root.isJsonObject()) {
            throw new JsonParseException("中身が JSON のオブジェクトではありません");
        }
        return root.getAsJsonObject();
    }
}
