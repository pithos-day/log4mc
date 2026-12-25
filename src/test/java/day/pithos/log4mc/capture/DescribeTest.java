package day.pithos.log4mc.capture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.Test;

class DescribeTest {
    @Test
    void 指定した桁数に丸める() {
        assertEquals(1.235, Describe.round(1.23456, 3));
        assertEquals(-60.5, Describe.round(-60.4999, 2));
        assertEquals(90.0, Describe.round(90.04, 1));
    }

    @Test
    void 桁違いに大きい値は丸めない() {
        assertEquals(Float.MAX_VALUE, Describe.round(Float.MAX_VALUE, 3));
        assertEquals(-Float.MAX_VALUE, Describe.round(-Float.MAX_VALUE, 3));
    }

    @Test
    void 文章は1行にし空ならnullにする() {
        assertEquals("a b c", Describe.plain(Component.text("a\nb\r\nc")));
        assertNull(Describe.plain(Component.text("")));
        assertNull(Describe.plain(null));
    }
}
