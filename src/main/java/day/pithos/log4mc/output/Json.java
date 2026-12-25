package day.pithos.log4mc.output;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.Strictness;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/** 出力する JSON の表記をそろえる。 */
final class Json {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSSxxx");
    private static final Gson COMPACT = builder().create();
    private static final Gson PRETTY = builder().setPrettyPrinting().create();

    private Json() {}

    private static GsonBuilder builder() {
        // 分からない値は null と書く取り決めなので、項目ごと省かない
        return new GsonBuilder().serializeNulls().disableHtmlEscaping().setStrictness(Strictness.STRICT);
    }

    static String compact(JsonElement value) {
        return COMPACT.toJson(value);
    }

    static String pretty(JsonElement value) {
        return PRETTY.toJson(value);
    }

    static String time(Instant instant) {
        return TIME.format(instant.atZone(ZoneId.systemDefault()));
    }

    static boolean isObject(String text) {
        try {
            return COMPACT.fromJson(text, JsonObject.class) != null;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
