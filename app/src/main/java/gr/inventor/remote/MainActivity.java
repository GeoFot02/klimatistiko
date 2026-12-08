package gr.inventor.remote;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.ConsumerIrManager;
import android.os.Bundle;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    private static final int BG = 0xFF0F172A, CARD = 0xFF1E293B, CHIP = 0xFF334155,
            ACCENT = 0xFF38BDF8, TEXT = 0xFFF1F5F9, MUTED = 0xFF94A3B8,
            ON_C = 0xFF16A34A, OFF_C = 0xFFDC2626;

    private static final String[] MODES = {"❄ Ψύξη", "☀ Θέρμανση", "💧 Αφύγρανση", "🌀 Ανεμιστήρας", "A Αυτόματο"};
    private static final String[] FANS = {"Αυτόματο", "Χαμηλή", "Μεσαία", "Υψηλή"};

    private ConsumerIrManager ir;
    private final ExecutorService irThread = Executors.newSingleThreadExecutor();
    private SharedPreferences prefs;
    private int protocol, mode, temp, fan;
    private boolean isOn;

    private TextView tempView, statusView;
    private final Button[] modeBtns = new Button[MODES.length];
    private final Button[] fanBtns = new Button[FANS.length];
    private final Button[] protoBtns = new Button[IrProtocols.NAMES.length];

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        prefs = getSharedPreferences("ac", MODE_PRIVATE);
        protocol = prefs.getInt("protocol", IrProtocols.PROTO_MIDEA);
        mode = prefs.getInt("mode", IrProtocols.MODE_COOL);
        temp = prefs.getInt("temp", 24);
        fan = prefs.getInt("fan", IrProtocols.FAN_AUTO);
        isOn = prefs.getBoolean("on", false);

        ir = (ConsumerIrManager) getSystemService(Context.CONSUMER_IR_SERVICE);

        setContentView(buildUi());
        refresh();

        if (ir == null || !ir.hasIrEmitter()) {
            setStatus("⚠ Δεν βρέθηκε πομπός υπερύθρων σε αυτό το κινητό.");
        }
    }

    // ------------------------------------------------------------------ UI

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(24), dp(20), dp(24));
        root.setBackgroundColor(BG);

        TextView title = text("Κλιματιστικό", 26, TEXT, true);
        root.addView(title);
        TextView sub = text("Inventor Life ION · 12.000 BTU", 14, MUTED, false);
        root.addView(sub, margins(0, dp(2), 0, dp(20)));

        // Power
        LinearLayout powerRow = row();
        Button on = bigButton("ON", ON_C);
        on.setOnClickListener(v -> { isOn = true; send(v); });
        Button off = bigButton("OFF", OFF_C);
        off.setOnClickListener(v -> { isOn = false; send(v); });
        powerRow.addView(on, weight(0, 0, dp(6), 0));
        powerRow.addView(off, weight(dp(6), 0, 0, 0));
        root.addView(powerRow);

        // Temperature card
        LinearLayout tempCard = card();
        tempCard.setGravity(Gravity.CENTER_VERTICAL);
        tempCard.setOrientation(LinearLayout.HORIZONTAL);
        Button minus = roundButton("−");
        minus.setOnClickListener(v -> changeTemp(-1, v));
        Button plus = roundButton("+");
        plus.setOnClickListener(v -> changeTemp(+1, v));
        tempView = text("", 56, TEXT, true);
        tempView.setGravity(Gravity.CENTER);
        tempCard.addView(minus, new LinearLayout.LayoutParams(dp(64), dp(64)));
        tempCard.addView(tempView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        tempCard.addView(plus, new LinearLayout.LayoutParams(dp(64), dp(64)));
        root.addView(tempCard, margins(0, dp(16), 0, 0));

        // Mode
        root.addView(label("Λειτουργία"));
        LinearLayout modeRow1 = row(), modeRow2 = row();
        for (int i = 0; i < MODES.length; i++) {
            final int idx = i;
            modeBtns[i] = chip(MODES[i]);
            modeBtns[i].setOnClickListener(v -> { mode = idx; save(); refresh(); sendIfOn(v); });
            (i < 3 ? modeRow1 : modeRow2).addView(modeBtns[i], weight(dp(3), dp(3), dp(3), dp(3)));
        }
        root.addView(modeRow1);
        root.addView(modeRow2);

        // Fan
        root.addView(label("Ανεμιστήρας"));
        LinearLayout fanRow = row();
        for (int i = 0; i < FANS.length; i++) {
            final int idx = i;
            fanBtns[i] = chip(FANS[i]);
            fanBtns[i].setOnClickListener(v -> { fan = idx; save(); refresh(); sendIfOn(v); });
            fanRow.addView(fanBtns[i], weight(dp(3), dp(3), dp(3), dp(3)));
        }
        root.addView(fanRow);

        // Protocol
        root.addView(label("Κωδικός τηλεχειριστηρίου"));
        LinearLayout protoRow = row();
        for (int i = 0; i < protoBtns.length; i++) {
            final int idx = i;
            protoBtns[i] = chip((i + 1) + " · " + IrProtocols.NAMES[i]);
            protoBtns[i].setOnClickListener(v -> {
                protocol = idx; save(); refresh();
                setStatus("Κωδικός " + (idx + 1) + " (" + IrProtocols.NAMES[idx] + "). Πατήστε ON για δοκιμή.");
            });
            protoRow.addView(protoBtns[i], weight(dp(3), dp(3), dp(3), dp(3)));
        }
        root.addView(protoRow);
        TextView hint = text("Αν το κλιματιστικό δεν αντιδρά, διαλέξτε τον επόμενο κωδικό "
                + "και πατήστε ξανά ON. Η επιλογή αποθηκεύεται.", 13, MUTED, false);
        root.addView(hint, margins(dp(4), dp(8), dp(4), 0));

        statusView = text("Στρέψτε το κινητό προς το κλιματιστικό.", 14, ACCENT, false);
        statusView.setGravity(Gravity.CENTER);
        root.addView(statusView, margins(0, dp(24), 0, 0));

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);
        scroll.addView(root);
        return scroll;
    }

    private void refresh() {
        tempView.setText(mode == IrProtocols.MODE_FAN ? "—" : temp + "°");
        for (int i = 0; i < modeBtns.length; i++) select(modeBtns[i], i == mode);
        for (int i = 0; i < fanBtns.length; i++) select(fanBtns[i], i == fan);
        for (int i = 0; i < protoBtns.length; i++) select(protoBtns[i], i == protocol);
    }

    // ------------------------------------------------------------------ actions

    private void changeTemp(int delta, View v) {
        int t = Math.max(IrProtocols.MIN_TEMP, Math.min(IrProtocols.MAX_TEMP, temp + delta));
        if (t == temp) return;
        temp = t;
        save();
        refresh();
        sendIfOn(v);
    }

    private void sendIfOn(View v) {
        if (isOn) send(v);
    }

    private void send(View v) {
        save();
        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        if (ir == null || !ir.hasIrEmitter()) {
            setStatus("⚠ Δεν βρέθηκε πομπός υπερύθρων σε αυτό το κινητό.");
            return;
        }
        final boolean power = isOn;
        final int[] pattern = IrProtocols.build(protocol, power, mode, temp, fan);
        irThread.execute(() -> {
            String msg;
            try {
                ir.transmit(IrProtocols.CARRIER_HZ, pattern);
                msg = power
                        ? "✓ Στάλθηκε: " + MODES[mode].substring(MODES[mode].indexOf(' ') + 1)
                          + (mode == IrProtocols.MODE_FAN ? "" : " " + temp + "°")
                          + " · ανεμ. " + FANS[fan].toLowerCase()
                        : "✓ Στάλθηκε: OFF";
            } catch (Exception e) {
                msg = "⚠ Σφάλμα αποστολής: " + e.getMessage();
            }
            final String m = msg;
            runOnUiThread(() -> setStatus(m));
        });
    }

    private void save() {
        prefs.edit().putInt("protocol", protocol).putInt("mode", mode).putInt("temp", temp)
                .putInt("fan", fan).putBoolean("on", isOn).apply();
    }

    private void setStatus(String s) {
        statusView.setText(s);
    }

    // ------------------------------------------------------------------ view helpers

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        return d;
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView label(String s) {
        TextView t = text(s, 13, MUTED, true);
        t.setAllCaps(true);
        t.setLetterSpacing(0.08f);
        t.setLayoutParams(margins(dp(4), dp(22), 0, dp(6)));
        return t;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        return r;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setPadding(dp(16), dp(16), dp(16), dp(16));
        c.setBackground(rounded(CARD, dp(20)));
        return c;
    }

    private Button baseButton(String s) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(TEXT);
        b.setStateListAnimator(null);
        return b;
    }

    private Button bigButton(String s, int color) {
        Button b = baseButton(s);
        b.setTextSize(22);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackground(rounded(color, dp(20)));
        b.setMinHeight(dp(76));
        return b;
    }

    private Button roundButton(String s) {
        Button b = baseButton(s);
        b.setTextSize(28);
        b.setPadding(0, 0, 0, 0);
        b.setBackground(rounded(CHIP, dp(32)));
        return b;
    }

    private Button chip(String s) {
        Button b = baseButton(s);
        b.setTextSize(13);
        b.setPadding(dp(4), 0, dp(4), 0);
        b.setMinHeight(dp(48));
        b.setMinimumHeight(dp(48));
        b.setSingleLine(true);
        return b;
    }

    private void select(Button b, boolean selected) {
        b.setBackground(rounded(selected ? ACCENT : CARD, dp(14)));
        b.setTextColor(selected ? BG : TEXT);
    }

    private LinearLayout.LayoutParams margins(int l, int t, int r, int bm) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.setMargins(l, t, r, bm);
        return p;
    }

    private LinearLayout.LayoutParams weight(int l, int t, int r, int bm) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        p.setMargins(l, t, r, bm);
        return p;
    }
}
