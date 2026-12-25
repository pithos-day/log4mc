package day.pithos.log4mc.session;

import java.security.SecureRandom;
import java.util.HexFormat;

/** 行ごとに繰り返し書くので、UUID より短くした ID。 */
public final class Ids {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int BYTES = 6;

    private Ids() {}

    public static String random() {
        byte[] bytes = new byte[BYTES];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }
}
