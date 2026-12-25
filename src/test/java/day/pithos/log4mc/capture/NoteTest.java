package day.pithos.log4mc.capture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class NoteTest {
    private static Note parse(String line) {
        return Note.parse(line.split(" ", -1));
    }

    @Test
    void 目印にはJSONを付けられる() {
        assertEquals(new Note.Mark("Kai", "plan_start", null), parse("mark Kai plan_start"));
        assertEquals(
                new Note.Mark("Kai", "計画", JsonParser.parseString("{\"理由\":\"a  b\",\"n\":[1, 2]}").getAsJsonObject()),
                parse("mark Kai 計画 {\"理由\":\"a  b\", \"n\":[1, 2]}"));
    }

    @Test
    void 行動は横棒で終わる() {
        assertEquals(new Note.Activity("Kai", "hunt"), parse("activity Kai hunt"));
        assertEquals(new Note.Activity("Kai", null), parse("activity Kai -"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "mark", "mark Kai", "activity Kai", "activity Kai hunt cow", "help"})
    void 引数が合わなければ使い方を示す(String line) {
        assertEquals(Note.USAGE, assertThrows(IllegalArgumentException.class, () -> parse(line)).getMessage());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            mark Kai a {       | 壊れています
            mark Kai a {a:1}   | 壊れています
            mark Kai a [1]     | オブジェクトではありません
            mark Kai a {} {}   | 壊れています
            """)
    void 使えないJSONは理由を示して拒む(String line, String reason) {
        String message = assertThrows(IllegalArgumentException.class, () -> parse(line)).getMessage();
        assertTrue(message.contains(reason), message);
    }

    @Test
    void 長すぎる名前は拒む() {
        parse("activity Kai " + "a".repeat(64));
        assertThrows(IllegalArgumentException.class, () -> parse("activity Kai " + "a".repeat(65)));
        assertThrows(IllegalArgumentException.class, () -> parse("mark Kai  {}"));
    }
}
