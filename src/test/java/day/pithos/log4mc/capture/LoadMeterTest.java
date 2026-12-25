package day.pithos.log4mc.capture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

class LoadMeterTest {
    @Test
    void 処理時間の分布と1秒あたりのtick数をまとめる() {
        LoadMeter meter = new LoadMeter(20, 1_000_000_000L);
        for (int duration = 1; duration <= 19; duration++) {
            meter.add(duration);
        }
        assertFalse(meter.isFull());
        meter.add(210);
        assertTrue(meter.isFull());

        JsonObject body = new JsonObject();
        meter.describe(body, 2_250_000_000L);
        assertEquals(JsonParser.parseString("""
                {"tps":16.0,"mspt":{"avg":20.0,"p95":19.0,"max":210.0},"slowTicks":1}"""),
                JsonParser.parseString(body.toString()));
    }

    @Test
    void ちょうど50ミリ秒は遅れに含めない() {
        LoadMeter meter = new LoadMeter(1, 0);
        meter.add(50);
        JsonObject body = new JsonObject();
        meter.describe(body, 50_000_000L);
        assertEquals(0, body.get("slowTicks").getAsInt());
        assertEquals(20.0, body.get("tps").getAsDouble());
    }
}
