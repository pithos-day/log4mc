package day.pithos.log4mc.session;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class DigTest {
    @Test
    void 掘り終わるまでの長さを速さから見積もる() {
        Dig dig = Dig.start(100, 0.3f);
        assertEquals(4, dig.neededTicks());
        assertEquals(3, dig.remaining(101));
        assertEquals(0, dig.remaining(110));
    }

    @Test
    void 掘り終わるはずの時を過ぎた分は掘った長さに含めない() {
        Dig dig = Dig.start(100, 0.1f);
        assertEquals(6, dig.wasted(106));
        assertEquals(10, dig.wasted(5000));
    }

    @Test
    void 壊せないブロックは掘り続けたとみなす() {
        assertEquals(5000, Dig.start(0, 0).wasted(5000));
    }
}
