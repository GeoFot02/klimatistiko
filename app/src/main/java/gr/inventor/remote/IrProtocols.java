package gr.inventor.remote;

import java.util.ArrayList;

/**
 * Κωδικοποίηση εντολών κλιματιστικού σε παλμούς υπερύθρων (μικροδευτερόλεπτα).
 * Τα πρωτόκολλα βασίζονται στη βιβλιοθήκη IRremoteESP8266.
 */
public final class IrProtocols {

    public static final int MODE_COOL = 0, MODE_HEAT = 1, MODE_DRY = 2, MODE_FAN = 3, MODE_AUTO = 4;
    public static final int FAN_AUTO = 0, FAN_LOW = 1, FAN_MED = 2, FAN_HIGH = 3;

    public static final int PROTO_MIDEA = 0, PROTO_COOLIX = 1, PROTO_GREE = 2;
    public static final String[] NAMES = {"Midea", "Coolix", "Gree"};

    public static final int CARRIER_HZ = 38000;
    public static final int MIN_TEMP = 17, MAX_TEMP = 30;

    private IrProtocols() {}

    public static int[] build(int protocol, boolean power, int mode, int temp, int fan) {
        temp = Math.max(MIN_TEMP, Math.min(MAX_TEMP, temp));
        switch (protocol) {
            case PROTO_COOLIX: return coolix(coolixState(power, mode, temp, fan));
            case PROTO_GREE:   return gree(greeState(power, mode, temp, fan));
            default:           return midea(mideaState(power, mode, temp, fan));
        }
    }

    // ---------------------------------------------------------------- Midea (48 bit)

    static long mideaState(boolean power, int mode, int temp, int fan) {
        int m;
        switch (mode) {
            case MODE_DRY:  m = 1; break;
            case MODE_AUTO: m = 2; break;
            case MODE_HEAT: m = 3; break;
            case MODE_FAN:  m = 4; break;
            default:        m = 0; // cool
        }
        long b5 = 0xA1;                                     // header + type "command"
        long b4 = (power ? 0x80 : 0) | ((fan & 3) << 3) | m; // power, fan, mode
        long b3 = 0x40 | ((temp - 17) & 0x1F);              // θερμοκρασία σε °C
        long b2 = 0xFF, b1 = 0xFF;                          // χωρίς timer, χωρίς αισθητήρα
        long state = (b5 << 40) | (b4 << 32) | (b3 << 24) | (b2 << 16) | (b1 << 8);
        return state | mideaChecksum(state);
    }

    static int mideaChecksum(long state) {
        int sum = 0;
        for (int i = 1; i <= 5; i++) sum += reverse8((int) ((state >> (8 * i)) & 0xFF));
        return reverse8((256 - (sum & 0xFF)) & 0xFF);
    }

    static int[] midea(long state) {
        Pattern p = new Pattern();
        for (int pass = 0; pass < 2; pass++) {               // κανονικό + ανεστραμμένο
            long data = pass == 0 ? state : (~state & 0xFFFFFFFFFFFFL);
            p.mark(4480).space(4480);
            for (int i = 47; i >= 0; i--) p.mark(560).space(((data >> i) & 1) == 1 ? 1680 : 560);
            p.mark(560).space(5600);
        }
        return p.toArray();
    }

    // ---------------------------------------------------------------- Coolix (24 bit)

    private static final int[] COOLIX_TEMP = {
            0b0000, 0b0001, 0b0011, 0b0010, 0b0110, 0b0111, 0b0101,
            0b0100, 0b1100, 0b1101, 0b1001, 0b1000, 0b1010, 0b1011}; // 17..30 °C

    static int coolixState(boolean power, int mode, int temp, int fan) {
        if (!power) return 0xB27BE0;                         // σταθερή εντολή OFF
        int fanCode;
        switch (fan) {
            case FAN_LOW:  fanCode = 0b100; break;
            case FAN_MED:  fanCode = 0b010; break;
            case FAN_HIGH: fanCode = 0b001; break;
            default:       fanCode = 0b101; // auto
        }
        int modeCode, tempCode = COOLIX_TEMP[temp - 17];
        switch (mode) {
            case MODE_HEAT: modeCode = 0b11; break;
            case MODE_AUTO: modeCode = 0b10; fanCode = 0b000; break;
            case MODE_DRY:  modeCode = 0b01; fanCode = 0b000; break;
            case MODE_FAN:  modeCode = 0b01; tempCode = 0b1110; break;
            default:        modeCode = 0b00; // cool
        }
        return 0xB20000 | (((fanCode << 5) | 0x1F) << 8) | (tempCode << 4) | (modeCode << 2);
    }

    static int[] coolix(int state) {
        Pattern p = new Pattern();
        for (int rep = 0; rep < 2; rep++) {
            p.mark(4692).space(4416);
            for (int shift = 16; shift >= 0; shift -= 8) {
                int b = (state >> shift) & 0xFF;
                for (int i = 7; i >= 0; i--) p.mark(552).space(((b >> i) & 1) == 1 ? 1656 : 552);
                int inv = ~b & 0xFF;
                for (int i = 7; i >= 0; i--) p.mark(552).space(((inv >> i) & 1) == 1 ? 1656 : 552);
            }
            p.mark(552).space(5244);
        }
        return p.toArray();
    }

    // ---------------------------------------------------------------- Gree (64 bit)

    static int[] greeState(boolean power, int mode, int temp, int fan) {
        int m;
        switch (mode) {
            case MODE_AUTO: m = 0; break;
            case MODE_DRY:  m = 2; break;
            case MODE_FAN:  m = 3; break;
            case MODE_HEAT: m = 4; break;
            default:        m = 1; // cool
        }
        int[] s = new int[8];
        s[0] = m | (power ? 0x08 : 0) | ((fan & 3) << 4);
        s[1] = (temp - 16) & 0x0F;
        s[2] = 0x20 | (power ? 0x40 : 0); // φως οθόνης + δεύτερο bit ενεργοποίησης (απαραίτητο σε πολλά Gree)
        s[3] = 0x50;
        s[4] = 0x00;
        s[5] = 0x20;
        s[6] = 0x00;
        int sum = 10;
        for (int i = 0; i < 4; i++) sum += s[i] & 0x0F;
        for (int i = 4; i < 7; i++) sum += s[i] >> 4;
        s[7] = (sum & 0x0F) << 4;
        return s;
    }

    static int[] gree(int[] s) {
        Pattern p = new Pattern();
        for (int rep = 0; rep < 2; rep++) {      // δύο φορές για σιγουριά
            p.mark(9000).space(4500);
            for (int k = 0; k < 4; k++) greeByte(p, s[k]);
            int[] footer = {0, 1, 0};
            for (int bit : footer) p.mark(620).space(bit == 1 ? 1600 : 540);
            p.mark(620).space(19980);
            for (int k = 4; k < 8; k++) greeByte(p, s[k]);
            p.mark(620).space(rep == 0 ? 40000 : 19980);
        }
        return p.toArray();
    }

    private static void greeByte(Pattern p, int b) {
        for (int i = 0; i < 8; i++) p.mark(620).space(((b >> i) & 1) == 1 ? 1600 : 540); // LSB first
    }

    // ---------------------------------------------------------------- βοηθητικά

    static int reverse8(int b) {
        int r = 0;
        for (int i = 0; i < 8; i++) { r = (r << 1) | (b & 1); b >>= 1; }
        return r;
    }

    /** Λίστα εναλλασσόμενων mark/space που ενώνει διαδοχικά ίδιου τύπου. */
    static final class Pattern {
        private final ArrayList<Integer> list = new ArrayList<>();
        private boolean lastIsMark = false;

        Pattern mark(int us)  { add(us, true);  return this; }
        Pattern space(int us) { add(us, false); return this; }

        private void add(int us, boolean isMark) {
            if (!list.isEmpty() && lastIsMark == isMark) {
                list.set(list.size() - 1, list.get(list.size() - 1) + us);
            } else if (list.isEmpty() && !isMark) {
                return; // το μοτίβο πρέπει να ξεκινά με mark
            } else {
                list.add(us);
            }
            lastIsMark = isMark;
        }

        int[] toArray() {
            int[] a = new int[list.size()];
            for (int i = 0; i < a.length; i++) a[i] = list.get(i);
            return a;
        }
    }
}
