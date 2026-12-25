package day.pithos.log4mc.output;

import com.google.gson.JsonObject;
import java.time.Instant;

/**
 * 書き込みを待つ1行。
 *
 * @param at   起きた時刻
 * @param body 種類ごとの項目。渡した後に変更してはならない
 */
record Row(RecordFile file, long seq, Instant at, int tick, String type, JsonObject body) {}
