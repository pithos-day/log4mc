package day.pithos.log4mc.session;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SessionTest {
    private final Session session = new Session(new UUID(0, 0), "Kai", new SessionTotals(Map.of()));

    @Test
    void 動きは変わったときだけ書く() {
        assertTrue(session.updateTrackIfChanged("a"));
        assertFalse(session.updateTrackIfChanged("a"));
        assertTrue(session.updateTrackIfChanged("b"));
    }

    @Test
    void 途切れた後の動きは同じでも書く() {
        session.updateTrackIfChanged("a");
        session.forgetTrack();
        assertTrue(session.updateTrackIfChanged("a"));
    }
}
