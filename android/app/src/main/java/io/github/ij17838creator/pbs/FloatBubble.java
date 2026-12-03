package io.github.ij17838creator.pbs;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import java.util.ArrayList;
import java.util.List;

/**
 * 떠 있는 ＋1 (S펜 에어 커맨드 느낌): 다른 앱(수업 자료) 위에 작고 반투명한 동그라미 아이콘이 옆 가장자리에 반쯤 붙어 있다.
 * - 켜는 조건: 사용자가 켜 둠(bubOn) + '다른 앱 위에 표시' 권한 + 회기가 열려 있거나 앱 밖 측정 대상이 있음.
 * - 대기(열린 회기 없음, 2026-11-24): 아이콘 ○, 판은 그리기 판이고 동그라미를 그렸을 때만 회기 시작(다른 모양은 무시).
 * - 아이콘(44dp): 지금 횟수 표시, 평소 반투명. 끌면 따라오고 놓으면 가까운 옆 가장자리에 반쯤 걸쳐 붙는다. 위치 기억.
 * - 대기 중엔 아이콘에서 바로 그으면 시작 모양 그리기(맞으면 회기 시작), 0.4초 눌렀다 끌면 옮기기(2026-12-03, ver 17).
 * - 아이콘을 누르면 옆으로 작은 판이 열린다: 누르기(bubTrig=tap)면 큰 ＋1 버튼, 긋기(draw)면 그리기 판(아무 획 = ＋1). −1·닫기.
 *   판 밖을 누르거나 8초 동안 안 쓰면 닫힌다. 판·아이콘 밖의 터치는 아래 앱으로 그대로 간다.
 * - 빈도 ＋1, 지속시간 시작/끝, 지연시간 지시/반응. 강도·간격 기록은 앱을 연다. 기록은 CounterReceiver.handle(위젯·알림창과 같음).
 * 안드로이드가 백그라운드에서 끄지 않도록 작은 알림(포그라운드 서비스)을 같이 띄운다.
 */
public class FloatBubble extends Service {
    static final int NOTI_ID = 1706;
    private static volatile FloatBubble inst;
    private final Handler h = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private TextView v;
    private WindowManager.LayoutParams lp;
    /** 오른쪽 가장자리에 붙어 있는지 */
    private boolean right = true;
    /** 펼친 판(없으면 null)과 그 안의 것들 */
    private LinearLayout panel;
    private WindowManager.LayoutParams plp;
    private Pad pad;
    private TextView hit, head;
    /** 평소엔 반투명 */
    private final Runnable dim = () -> { if (v != null && panel == null) v.setAlpha(0.45f); };

    static boolean on(Context c) { return CounterStore.prefs(c).getBoolean("bubOn", false); }
    static boolean perm(Context c) { return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(c); }
    static boolean alive() { return inst != null; }
    static String trig(Context c) { return "draw".equals(CounterStore.prefs(c).getString("bubTrig", "tap")) ? "draw" : "tap"; }
    /** 대기 중 회기를 시작하는 모양(2026-11-26, 플러그인 ver 15): bubShape=circle(기본, circle()로 판단) 또는 그 밖의 이름.
     *  그 밖의 모양은 웹 화면이 보낸 본보기 획(bubTpl: "x,y,x,y..;x,y.." 본보기 여러 개)과 견줘 판단한다(shapeOk).
     *  그래서 새 모양은 index.html만 바꿔 더할 수 있다. bubMark = 아이콘·안내에 보일 글자(○·✓ 등) */
    static String shape(Context c) { String v = CounterStore.prefs(c).getString("bubShape", "circle"); return v == null || v.isEmpty() ? "circle" : v; }
    static String mark(Context c) { String v = CounterStore.prefs(c).getString("bubMark", "○"); return v == null || v.isEmpty() ? "○" : v; }
    static void setShape(Context c, String shape, String tpl, String mark) {
        boolean circ = shape == null || shape.isEmpty() || "circle".equals(shape) || tpl == null || tpl.trim().isEmpty();
        CounterStore.prefs(c).edit().putString("bubShape", circ ? "circle" : shape).putString("bubTpl", circ ? "" : tpl)
            .putString("bubMark", circ ? "○" : (mark == null || mark.isEmpty() ? "★" : mark)).apply();
        FloatBubble b = inst;
        if (b != null) b.h.post(b::rebuild);
        CounterNotifier.refreshAll(c);
    }
    /** 트리거 저장: tap(누르기) / draw(긋기) */
    static void setTrig(Context c, String trig) {
        CounterStore.prefs(c).edit().putString("bubTrig", "draw".equals(trig) ? "draw" : "tap").apply();
        FloatBubble b = inst;
        if (b != null) b.h.post(b::rebuild);
    }

    static void set(Context c, boolean on) {
        CounterStore.prefs(c).edit().putBoolean("bubOn", on).apply();
        sync(c);
    }

    /** '다른 앱 위에 표시' 설정 화면 열기 */
    static void askPerm(Context c) {
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + c.getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
        } catch (Exception ignored) {}
    }

    /** 상태가 바뀔 때마다 부른다(CounterNotifier.refreshAll): 필요하면 띄우고, 아니면 닫는다, 떠 있으면 글자만 고친다 */
    static void sync(Context c) {
        Context a = c.getApplicationContext();
        boolean want = on(a) && perm(a) && CounterStore.anything(a); // 회기가 열려 있거나 앱 밖 측정 대상이 있을 때(대기 중엔 동그라미로 회기 시작)
        FloatBubble b = inst;
        if (want) {
            if (b != null) b.h.post(b::refresh);
            else {
                try { ContextCompat.startForegroundService(a, new Intent(a, FloatBubble.class)); } catch (Exception ignored) {}
            }
        } else if (b != null) {
            try { a.stopService(new Intent(a, FloatBubble.class)); } catch (Exception ignored) {}
        }
    }

    private Notification note() {
        Intent open = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 61, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        CounterNotifier.ensureChannel(this);
        return new NotificationCompat.Builder(this, CounterNotifier.CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_pbs)
            .setContentTitle("떠 있는 ＋1 켜짐")
            .setContentText(CounterStore.active(this) ? "앱의 앱 밖 측정에서 끌 수 있어요" : "대기 중 · 아이콘에서 바로 " + mark(this) + " 그리면 회기 시작")
            .setOngoing(true).setSilent(true).setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pi)
            .build();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(NOTI_ID, note(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            else startForeground(NOTI_ID, note());
        } catch (Exception e) {
            stopSelf();
            return START_NOT_STICKY;
        }
        inst = this;
        if (!(on(this) && perm(this) && CounterStore.anything(this))) { stopSelf(); return START_NOT_STICKY; }
        if (v == null) show();
        else refresh();
        return START_STICKY;
    }

    private int dp(float x) { return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, x, getResources().getDisplayMetrics()); }

    private int overlayType() {
        return Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE;
    }

    /* ---------- 아이콘: 작고 반투명, 놓으면 가까운 옆 가장자리에 반쯤 붙는다(S펜 에어 커맨드처럼) ---------- */

    @SuppressLint("ClickableViewAccessibility")
    @SuppressWarnings("deprecation")
    private void show() {
        try {
            wm = (WindowManager) getSystemService(WINDOW_SERVICE);
            v = new TextView(this);
            v.setGravity(Gravity.CENTER);
            v.setTextColor(Color.WHITE);
            v.setIncludeFontPadding(false);
            v.setTypeface(v.getTypeface(), android.graphics.Typeface.BOLD);
            int size = dp(44);
            lp = new WindowManager.LayoutParams(size, size, overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START;
            SharedPreferences p = CounterStore.prefs(this);
            DisplayMetrics m = getResources().getDisplayMetrics();
            right = p.getBoolean("bubR", true);
            lp.y = p.getInt("bubY", m.heightPixels / 3);
            v.setOnTouchListener(new View.OnTouchListener() {
                float sx, sy; int ox, oy; boolean moved, drawing, held, waitDown;
                // 대기 중(2026-12-03, 플러그인 ver 17): 아이콘에서 바로 그으면 시작 모양 그리기, 0.4초 눌렀다(징) 끌면 옮기기
                final Runnable hold = () -> { held = true; try { v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING); } catch (Exception ignored) {} };
                @Override public boolean onTouch(View view, MotionEvent e) {
                    switch (e.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            sx = e.getRawX(); sy = e.getRawY(); ox = lp.x; oy = lp.y; moved = false; drawing = false; held = false;
                            waitDown = !CounterStore.active(FloatBubble.this);
                            if (inkV != null) inkRemove(); // 펼쳐 둔 영역이 있으면 닫고 새로
                            h.removeCallbacks(dim); v.setAlpha(1f);
                            h.removeCallbacks(hold);
                            if (waitDown) h.postDelayed(hold, 400);
                            return true;
                        case MotionEvent.ACTION_MOVE: {
                            float dx = e.getRawX() - sx, dy = e.getRawY() - sy;
                            if (drawing) { ink(e); return true; }
                            if (!moved && Math.hypot(dx, dy) < dp(8)) return true;
                            h.removeCallbacks(hold);
                            if (!moved && waitDown && !held) { // 바로 그음 → 그리기
                                drawing = true; closePanel(); inkStart(sx, sy, e.getDownTime()); ink(e); return true;
                            }
                            if (!moved) { moved = true; closePanel(); }
                            lp.x = (int) (ox + dx); lp.y = (int) (oy + dy);
                            try { wm.updateViewLayout(v, lp); } catch (Exception ignored) {}
                            return true;
                        }
                        case MotionEvent.ACTION_UP:
                            h.removeCallbacks(hold);
                            if (drawing) { ink(e); inkEnd(true); }
                            else if (moved) {
                                right = lp.x + lp.width / 2 > getResources().getDisplayMetrics().widthPixels / 2;
                                snap();
                            } else if (panel != null) closePanel();
                            else openPanel();
                            return true;
                        case MotionEvent.ACTION_CANCEL:
                            h.removeCallbacks(hold);
                            if (drawing) inkEnd(false);
                            snap();
                            return true;
                    }
                    return false;
                }
            });
            wm.addView(v, lp);
            snap();
            refresh();
        } catch (Exception e) {
            v = null;
            stopSelf();
        }
    }

    /* ---------- 대기 중 아이콘에서 바로 그리기: 원을 움직이기 시작하면 원 테두리에서 둥근 사각형 판정 영역이 펼쳐지고(사용자 설계 2026-12-03),
       그 안에 손가락 자국을 보여 준다. 막은 터치를 받지 않는다(그리는 터치는 아이콘이 계속 받음). 떼면 시작 모양인지 본다 ---------- */
    private Ink inkV;
    private final List<Float> inkPts = new ArrayList<>();
    /** 점마다 찍힌 시각(ms): 시작점에서 잠깐 멈춘 곳을 찾는 데 쓴다 */
    private final List<Long> inkTs = new ArrayList<>();
    private final Runnable inkGone = this::inkRemove;
    /** 판정 영역(화면 좌표): 원에서 펼쳐질 때의 처음(원 크기)과 끝 */
    private final android.graphics.RectF areaFrom = new android.graphics.RectF(), areaTo = new android.graphics.RectF();
    private float areaT = 1f;

    /** 원을 감싸며 화면 안쪽으로 펼쳐지는 둥근 사각형: 원이 영역의 옆 가장자리 가운데에 오게 */
    private void areaCalc() {
        DisplayMetrics m = getResources().getDisplayMetrics();
        float s = lp.width, cx = lp.x + s / 2f, cy = lp.y + s / 2f;
        float W = Math.min(dp(260), m.widthPixels - dp(24)), H = Math.min(dp(230), m.heightPixels - dp(80));
        float l = right ? Math.min(cx + s / 2f, m.widthPixels - dp(4)) - W : Math.max(cx - s / 2f, dp(4));
        float t = Math.max(dp(24), Math.min(cy - H / 2f, m.heightPixels - H - dp(24)));
        areaTo.set(l, t, l + W, t + H);
        areaFrom.set(cx - s / 2f, cy - s / 2f, cx + s / 2f, cy + s / 2f);
    }

    @SuppressWarnings("deprecation")
    private void inkStart(float x, float y, long t0) {
        h.removeCallbacks(inkGone);
        inkRemove();
        inkPts.clear(); inkPts.add(x); inkPts.add(y);
        inkTs.clear(); inkTs.add(t0);
        try {
            inkV = new Ink(this);
            WindowManager.LayoutParams il = new WindowManager.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
            il.gravity = Gravity.TOP | Gravity.START;
            il.alpha = 0.8f; // 안드로이드 12+: 0.8 넘는 막은 아래 앱 터치를 막으므로
            wm.addView(inkV, il); // 아이콘을 다시 붙이면 그리던 터치가 끊기므로 그대로 둔다(자국 막은 투명·터치 통과)
            areaCalc();
            android.animation.ValueAnimator an = android.animation.ValueAnimator.ofFloat(0f, 1f).setDuration(180);
            an.setInterpolator(new android.view.animation.DecelerateInterpolator());
            an.addUpdateListener(a -> { areaT = (float) a.getAnimatedValue(); if (inkV != null) inkV.invalidate(); });
            areaT = 0f;
            an.start();
        } catch (Exception e) { inkV = null; }
    }

    private void ink(MotionEvent e) {
        for (int i = 0; i < e.getHistorySize(); i++) { inkPts.add(e.getHistoricalX(i) + e.getRawX() - e.getX()); inkPts.add(e.getHistoricalY(i) + e.getRawY() - e.getY()); inkTs.add(e.getHistoricalEventTime(i)); }
        inkPts.add(e.getRawX()); inkPts.add(e.getRawY()); inkTs.add(e.getEventTime());
        if (inkV != null) inkV.invalidate();
    }

    /** 떼었을 때: 충분히 길고 고른 시작 모양이면 회기 시작. 아니면 '모양이 아니에요'만 잠깐 보이고 아무 일 없음 */
    private void inkEnd(boolean judgeIt) {
        float[] st = new float[inkPts.size()];
        for (int i = 0; i < st.length; i++) st[i] = inkPts.get(i);
        float L = 0;
        for (int i = 2; i + 1 < st.length; i += 2) L += (float) Math.hypot(st[i] - st[i - 2], st[i + 1] - st[i - 1]);
        if (inkV == null) return;
        if (!judgeIt || CounterStore.active(this)) { inkRemove(); return; }
        long[] ts = new long[inkTs.size()];
        for (int i = 0; i < ts.length; i++) ts[i] = inkTs.get(i);
        int cut = L >= dp(60) ? leadStart(st, ts, lp.x + lp.width / 2f, lp.y + lp.height / 2f, lp.width / 2f + dp(4), dp(50), dp(10),
            shape(this), CounterStore.prefs(this).getString("bubTpl", "")) : -1;
        if (cut >= 0) { inkV.cut = cut; inkDone(); return; }
        // 한 붓에 안 맞았거나 끌어서 펼치기만 했으면: 영역이 남아 손을 떼고 그 안에 새로 그릴 수 있다(여러 획도)
        boolean miss = L >= dp(60);
        inkV.res = miss ? 2 : 0;
        if (!miss) inkPts.clear();
        inkArm();
        inkV.invalidate();
        if (miss) h.postDelayed(inkClear, 900);
    }

    /** 맞음: 회기 시작, 잠깐 '회기 시작'을 보이고 닫는다 */
    private void inkDone() {
        CounterReceiver.handle(getApplicationContext(), CounterReceiver.BEGIN);
        if (inkV == null) return;
        inkV.res = 1;
        inkV.invalidate();
        h.removeCallbacks(inkGone); h.removeCallbacks(inkClear); h.removeCallbacks(inkJudge);
        h.postDelayed(inkGone, 700);
    }
    private final Runnable inkClear = () -> { if (inkV != null && inkV.res == 2) { inkV.res = 0; inkV.strokes.clear(); inkPts.clear(); inkV.invalidate(); } };

    /** 영역을 터치 받는 판으로: 창을 영역 크기로 줄이고 터치를 받는다. 영역 밖을 누르거나 6초 동안 안 쓰면 닫힘 */
    @SuppressWarnings("deprecation")
    private void inkArm() {
        if (inkV == null || inkV.armed) return;
        inkV.armed = true;
        try {
            WindowManager.LayoutParams il = (WindowManager.LayoutParams) inkV.getLayoutParams();
            il.width = (int) areaTo.width(); il.height = (int) areaTo.height();
            il.x = (int) areaTo.left; il.y = (int) areaTo.top;
            il.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
            il.alpha = 1f;
            wm.updateViewLayout(inkV, il);
        } catch (Exception e) { inkRemove(); return; }
        inkPoke();
    }
    private void inkPoke() { h.removeCallbacks(inkGone); h.postDelayed(inkGone, 6000); }

    /** 펼친 영역에 새로 그린 획들(손 뗀 뒤 0.7초 쉬면) 판정 */
    private final Runnable inkJudge = () -> {
        if (inkV == null) return;
        List<float[]> drawn = new ArrayList<>(inkV.strokes);
        float L = 0;
        for (float[] st : drawn) for (int i = 2; i + 1 < st.length; i += 2) L += (float) Math.hypot(st[i] - st[i - 2], st[i + 1] - st[i - 1]);
        if (L < dp(30) || CounterStore.active(this)) { inkV.strokes.clear(); inkV.invalidate(); return; }
        String sh = shape(this);
        boolean ok = "circle".equals(sh) ? circle(drawn) : shapeOk(drawn, CounterStore.prefs(this).getString("bubTpl", ""));
        if (ok) { inkDone(); return; }
        inkV.res = 2; inkV.invalidate();
        h.postDelayed(inkClear, 900);
    };

    /** 원에서 시작한 한 붓에서 '모양만 똑 떼어' 판정한다(사용자 제안 2026-12-03).
     *  사람들은 손을 댄 채 모양의 시작점까지 간 뒤 그리므로 앞에 '가는 줄'이 붙는다.
     *  1) 시작점: 손가락이 잠깐(90ms 이상, 반경 still 안) 멈춘 곳 = 가는 줄이 끝나고 모양이 시작되는 곳. 그 뒤부터 먼저 견줌.
     *  2) 멈춤 없이 이어 그렸으면: 원 밖으로 나온 뒤 모든 점(still/2 간격)을 시작점 후보로 끝까지 견줘 본다.
     *  맞으면 모양이 시작된 점 번호(점 단위), 아니면 -1. 끝은 손 뗀 곳 그대로. */
    static int leadStart(float[] st, long[] ts, float cx, float cy, float rr, float minL, float still, String sh, String tpl) {
        int n = Math.min(st.length / 2, ts.length);
        if (n < 8) return -1;
        int i0 = 0;
        while (i0 < n - 1 && Math.hypot(st[2 * i0] - cx, st[2 * i0 + 1] - cy) < rr) i0++;
        float[] cum = new float[n];
        for (int i = 1; i < n; i++) cum[i] = cum[i - 1] + (float) Math.hypot(st[2 * i] - st[2 * i - 2], st[2 * i + 1] - st[2 * i - 1]);
        float L = cum[n - 1];
        List<Integer> cand = new ArrayList<>();
        // 1) 멈춘 곳: j에서 거꾸로 반경 still 안에 머문 시간이 90ms 이상이고, 다음 점부터 벗어나면 그 끝(j)을 후보로
        boolean in = false;
        for (int j = i0, b = i0; j < n; j++) {
            while (b < j && Math.hypot(st[2 * b] - st[2 * j], st[2 * b + 1] - st[2 * j + 1]) > still) b++;
            // 완전히 멈추면 안드로이드는 점을 안 보내므로, 다음 점까지 시간 간격이 큰 것도 멈춤으로 본다
            boolean dwell = ts[j] - ts[b] >= 90 || (j + 1 < n && ts[j + 1] - ts[j] >= 90);
            if (dwell) { if (in) cand.set(cand.size() - 1, j); else cand.add(j); in = true; }
            else in = false;
        }
        // 2) 이어 그린 경우: 모든 점(still/2 간격)
        float lastC = -1e9f;
        for (int j = i0; j < n; j++) if (cum[j] - lastC >= still / 2f) { cand.add(j); lastC = cum[j]; }
        java.util.HashSet<Integer> seen = new java.util.HashSet<>();
        for (int s0 : cand) {
            if (!seen.add(s0)) continue;
            if (L - cum[s0] < minL || n - s0 < 8) continue;
            float[] part = java.util.Arrays.copyOfRange(st, 2 * s0, 2 * n);
            List<float[]> drawn = new ArrayList<>();
            drawn.add(part);
            if ("circle".equals(sh) ? circle(drawn) : shapeOk(drawn, tpl)) return s0;
        }
        return -1;
    }

    private void inkRemove() {
        h.removeCallbacks(inkGone); h.removeCallbacks(inkClear); h.removeCallbacks(inkJudge);
        if (inkV != null && wm != null) { try { wm.removeView(inkV); } catch (Exception ignored) {} }
        inkV = null;
    }

    private class Ink extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), t = new Paint(Paint.ANTI_ALIAS_FLAG), bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        int res;
        boolean armed;
        /** 맞았을 때 모양이 시작된 점 번호: 그 앞(가는 줄)은 옅게 */
        int cut = -1;
        final List<float[]> strokes = new ArrayList<>();
        @SuppressLint("ClickableViewAccessibility")
        Ink(Context c) {
            super(c);
            setOnTouchListener((x, e) -> {
                if (!armed) return false;
                float ox = e.getRawX() - e.getX(), oy = e.getRawY() - e.getY();
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_OUTSIDE: inkRemove(); return true;
                    case MotionEvent.ACTION_DOWN:
                        h.removeCallbacks(inkJudge); h.removeCallbacks(inkClear);
                        if (res == 2) { res = 0; strokes.clear(); }
                        inkPts.clear(); inkPts.add(e.getRawX()); inkPts.add(e.getRawY()); inkPoke(); invalidate(); return true;
                    case MotionEvent.ACTION_MOVE:
                        for (int i = 0; i < e.getHistorySize(); i++) { inkPts.add(e.getHistoricalX(i) + ox); inkPts.add(e.getHistoricalY(i) + oy); }
                        inkPts.add(e.getRawX()); inkPts.add(e.getRawY()); invalidate(); return true;
                    case MotionEvent.ACTION_UP: {
                        float[] f = new float[inkPts.size()]; for (int i = 0; i < f.length; i++) f[i] = inkPts.get(i);
                        if (f.length >= 4) strokes.add(f);
                        inkPts.clear(); invalidate(); inkPoke();
                        h.removeCallbacks(inkJudge); h.postDelayed(inkJudge, 700); return true;
                    }
                    case MotionEvent.ACTION_CANCEL: inkPts.clear(); strokes.clear(); invalidate(); return true;
                }
                return false;
            });
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp(5)); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
            t.setTextSize(dp(15)); t.setTextAlign(Paint.Align.CENTER); t.setColor(Color.WHITE); t.setFakeBoldText(true);
        }
        @Override protected void onDraw(Canvas c) {
            int[] o = new int[2];
            getLocationOnScreen(o);
            // 판정 영역: 원 크기에서 펼쳐진다
            float k = areaT, r = dp(22) + (dp(20) - dp(22)) * k;
            android.graphics.RectF a = new android.graphics.RectF(
                areaFrom.left + (areaTo.left - areaFrom.left) * k - o[0], areaFrom.top + (areaTo.top - areaFrom.top) * k - o[1],
                areaFrom.right + (areaTo.right - areaFrom.right) * k - o[0], areaFrom.bottom + (areaTo.bottom - areaFrom.bottom) * k - o[1]);
            bg.setStyle(Paint.Style.FILL); bg.setColor(Color.argb(235, 250, 252, 251));
            c.drawRoundRect(a, r, r, bg);
            bg.setStyle(Paint.Style.STROKE); bg.setStrokeWidth(dp(2)); bg.setColor(res == 1 ? Color.parseColor("#1B6862") : Color.parseColor("#9DB5B1"));
            c.drawRoundRect(a, r, r, bg);
            bg.setStyle(Paint.Style.FILL);
            if (k >= 1f && res == 0 && inkPts.size() <= 4 && strokes.isEmpty()) { t.setColor(Color.parseColor("#7A8C8E")); c.drawText(mark(getContext()) + " 그리면 회기 시작", a.centerX(), a.centerY() + dp(5), t); }
            c.save();
            Path clip = new Path(); clip.addRoundRect(a, r, r, Path.Direction.CW); c.clipPath(clip);
            p.setColor(res == 1 ? Color.parseColor("#1B6862") : res == 2 ? Color.argb(150, 120, 130, 132) : Color.parseColor("#2A8C83"));
            Path path = new Path();
            for (float[] st : strokes) for (int i = 0; i + 1 < st.length; i += 2) {
                float x = st[i] - o[0], y = st[i + 1] - o[1];
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            Path lead = new Path();
            for (int i = 0; i + 1 < inkPts.size(); i += 2) {
                float x = inkPts.get(i) - o[0], y = inkPts.get(i + 1) - o[1];
                if (cut > 0 && i / 2 <= cut) { if (i == 0) lead.moveTo(x, y); else lead.lineTo(x, y); if (i / 2 == cut) path.moveTo(x, y); }
                else if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            if (cut > 0) { int pc = p.getColor(); float pw = p.getStrokeWidth(); p.setColor(Color.argb(110, 120, 130, 132)); p.setStrokeWidth(dp(3)); c.drawPath(lead, p); p.setColor(pc); p.setStrokeWidth(pw); }
            c.drawPath(path, p);
            c.restore();
            if (res != 0) {
                String s = res == 1 ? "회기 시작" : mark(getContext()) + " 모양이 아니에요";
                t.setColor(Color.WHITE);
                float w = t.measureText(s) + dp(28), cx = a.centerX(), cy = a.centerY();
                bg.setColor(res == 1 ? Color.parseColor("#1B6862") : Color.argb(220, 43, 58, 60));
                c.drawRoundRect(cx - w / 2, cy - dp(22), cx + w / 2, cy + dp(22), dp(22), dp(22), bg);
                c.drawText(s, cx, cy + dp(5), t);
            }
        }
    }

    /** 가까운 옆 가장자리에 반쯤 걸쳐 붙이고 흐리게 */
    private void snap() {
        if (v == null) return;
        DisplayMetrics m = getResources().getDisplayMetrics();
        int s = lp.width;
        lp.x = right ? m.widthPixels - s / 2 : -s / 2;
        lp.y = Math.max(dp(24), Math.min(lp.y, m.heightPixels - s - dp(48)));
        try { wm.updateViewLayout(v, lp); } catch (Exception ignored) {}
        h.removeCallbacks(dim);
        h.postDelayed(dim, 800);
        CounterStore.prefs(this).edit().putBoolean("bubR", right).putInt("bubY", lp.y).apply();
    }

    /* ---------- 펼친 판: 아이콘을 누르면 옆으로 열린다. 밖을 누르거나 8초 동안 안 쓰면 닫힌다 ---------- */

    @SuppressLint("ClickableViewAccessibility")
    @SuppressWarnings("deprecation")
    private void openPanel() {
        if (panel != null || v == null) return;
        try {
            boolean wait = !CounterStore.active(this); // 대기: 동그라미를 그리면 회기 시작
            boolean draw = wait || "draw".equals(trig(this));
            String mode = CounterStore.uiMode(this);
            boolean freq = !wait && CounterStore.FREQ.equals(mode);
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(dp(10), dp(8), dp(10), dp(10));
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(16));
            bg.setColor(Color.argb(240, 250, 252, 251));
            bg.setStroke(dp(1), Color.parseColor("#9DB5B1"));
            box.setBackground(bg);
            box.setElevation(dp(8));

            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            head = new TextView(this);
            head.setTextColor(Color.parseColor("#152426"));
            head.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            head.setTypeface(head.getTypeface(), android.graphics.Typeface.BOLD);
            top.addView(head, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (freq) top.addView(small("−1", () -> { CounterReceiver.handle(getApplicationContext(), CounterReceiver.DEC); poke(); }));
            top.addView(small("✕", this::closePanel));
            box.addView(top);

            View main;
            boolean lvl = !wait && CounterStore.LVL.equals(mode), iv = !wait && CounterStore.INT.equals(mode);
            if (lvl) top.addView(small("↶", () -> { CounterReceiver.handle(getApplicationContext(), CounterReceiver.LV_UNDO); poke(); }), 1);
            if (lvl || iv) { // 강도 1·2·3 / 간격 신호 있음·없음: 판에 버튼을 늘어놓는다(긋기 대신)
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                if (lvl) {
                    row.addView(pick("1", CounterReceiver.LV1));
                    row.addView(pick("2", CounterReceiver.LV2));
                    row.addView(pick("3", CounterReceiver.LV3));
                } else {
                    row.addView(pick("있음", CounterReceiver.IV_YES));
                    row.addView(pick("없음", CounterReceiver.IV_NO));
                }
                main = row;
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rl.topMargin = dp(6);
                box.addView(row, rl);
            } else if (draw) {
                pad = new Pad(this);
                main = pad;
                box.addView(pad, new LinearLayout.LayoutParams(dp(190), dp(140)));
            } else {
                hit = new TextView(this);
                hit.setGravity(Gravity.CENTER);
                hit.setTextColor(Color.WHITE);
                hit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
                hit.setTypeface(hit.getTypeface(), android.graphics.Typeface.BOLD);
                hit.setOnClickListener(x -> { act(); poke(); });
                main = hit;
                LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(dp(150), dp(96));
                hl.topMargin = dp(6);
                box.addView(hit, hl);
            }
            if (main != null) main.setTag("main");

            plp = new WindowManager.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                PixelFormat.TRANSLUCENT);
            plp.gravity = Gravity.TOP | (right ? Gravity.END : Gravity.START);
            plp.x = lp.width / 2 + dp(6); // 아이콘 옆
            plp.y = Math.max(dp(16), lp.y - dp(70));
            box.setOnTouchListener((x, e) -> { if (e.getActionMasked() == MotionEvent.ACTION_OUTSIDE) closePanel(); return false; });
            panel = box;
            wm.addView(panel, plp);
            v.setAlpha(1f);
            h.removeCallbacks(dim);
            refresh();
            poke();
        } catch (Exception e) {
            panel = null; pad = null; hit = null; head = null;
        }
    }

    /** 강도·간격 기록 판의 큰 버튼 */
    private TextView pick(String t, String action) {
        TextView b = new TextView(this);
        b.setText(t);
        b.setGravity(Gravity.CENTER);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, t.length() > 1 ? 18 : 24);
        b.setTypeface(b.getTypeface(), android.graphics.Typeface.BOLD);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(14));
        g.setColor(Color.parseColor("#1B6862"));
        b.setBackground(g);
        b.setOnClickListener(x -> {
            b.animate().scaleX(1.08f).scaleY(1.08f).setDuration(80).withEndAction(() -> b.animate().scaleX(1f).scaleY(1f).setDuration(110)).start();
            CounterReceiver.handle(getApplicationContext(), action);
            poke();
        });
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(dp(t.length() > 1 ? 76 : 56), dp(80));
        l.leftMargin = dp(4); l.rightMargin = dp(4);
        b.setLayoutParams(l);
        return b;
    }

    private TextView small(String t, Runnable r) {
        TextView b = new TextView(this);
        b.setText(t);
        b.setGravity(Gravity.CENTER);
        b.setTextColor(Color.parseColor("#152426"));
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        b.setTypeface(b.getTypeface(), android.graphics.Typeface.BOLD);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(10));
        g.setColor(Color.WHITE);
        g.setStroke(dp(1), Color.parseColor("#9DB5B1"));
        b.setBackground(g);
        b.setOnClickListener(x -> r.run());
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(dp(44), dp(36));
        l.leftMargin = dp(6);
        b.setLayoutParams(l);
        return b;
    }

    /** 쓰는 중이면 닫힘 시간을 미룬다 */
    private void poke() { h.removeCallbacks(autoClose); h.postDelayed(autoClose, 8000); }
    private final Runnable autoClose = this::closePanel;

    void closePanel() {
        h.removeCallbacks(autoClose);
        h.removeCallbacks(judge);
        if (panel != null && wm != null) { try { wm.removeView(panel); } catch (Exception ignored) {} }
        panel = null; pad = null; hit = null; head = null;
        h.removeCallbacks(dim);
        h.postDelayed(dim, 800);
    }

    /** ＋1(빈도) / 시작·끝(지속시간) / 지시·반응(지연시간). 강도·간격 기록은 판의 버튼으로. 그 밖은 앱을 연다 */
    private void act() {
        String mode = CounterStore.uiMode(this);
        String a;
        if (CounterStore.FREQ.equals(mode)) a = CounterReceiver.INC;
        else if (CounterStore.DUR.equals(mode)) a = CounterReceiver.DUR;
        else if (CounterStore.LAT.equals(mode)) a = CounterReceiver.LAT;
        else {
            closePanel();
            Intent open = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            try { startActivity(open); } catch (Exception ignored) {}
            return;
        }
        View t = hit != null ? hit : pad;
        if (t != null) t.animate().scaleX(1.06f).scaleY(1.06f).setDuration(80).withEndAction(() -> t.animate().scaleX(1f).scaleY(1f).setDuration(110)).start();
        CounterReceiver.handle(getApplicationContext(), a); // 기록·진동·알림/위젯 갱신·refresh까지
    }

    void refresh() {
        if (v == null) return;
        String mode = CounterStore.uiMode(this);
        boolean run = CounterStore.running(this);
        boolean freq = CounterStore.FREQ.equals(mode);
        int n = CounterStore.count(this);
        String big;
        if (freq) big = "＋1";
        else if (CounterStore.DUR.equals(mode)) big = run ? "행동 끝" : "행동 시작";
        else if (CounterStore.LAT.equals(mode)) big = run ? "반응" : "지시";
        else if (CounterStore.LVL.equals(mode)) big = "강도 " + n + "회";
        else if (CounterStore.INT.equals(mode)) big = CounterStore.ivPend(this) > 0 ? "지금 신호" : "간격 " + CounterStore.ivYes(this) + "/" + CounterStore.ivTot(this);
        else big = "앱 열기";
        boolean wait = !CounterStore.active(this);
        String mk = mark(this);
        if (wait) big = "대기 · " + mk + "=시작";
        // 아이콘: 지금 횟수(빈도) 또는 ＋, 대기 중엔 시작 모양(○ 등)
        v.setText(wait ? mk : freq ? String.valueOf(n) : "＋");
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, freq && n >= 100 ? 12 : 15);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(run ? Color.parseColor("#B3402A") : Color.parseColor("#2B3A3C"));
        bg.setStroke(dp(2), Color.argb(200, 255, 255, 255));
        v.setBackground(bg);
        if (head != null) head.setText(wait ? big : freq ? n + "회" : big);
        if (hit != null) {
            hit.setText(big);
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(14));
            g.setColor(run ? Color.parseColor("#B3402A") : Color.parseColor("#1B6862"));
            hit.setBackground(g);
        }
        if (pad != null) { pad.run = run; pad.invalidate(); }
    }

    /** 트리거가 바뀌면 열린 판을 닫는다(다음에 열 때 새 모양) */
    void rebuild() { closePanel(); refresh(); }

    /** 판에 획을 다 그은 뒤(0.7초 쉬면) ＋1. 너무 짧은 것(톡 닿음·손바닥)은 세지 않는다 */
    private final Runnable judge = () -> {
        if (pad == null) return;
        List<float[]> drawn = pad.take();
        float L = 0;
        for (float[] st : drawn) for (int i = 2; i + 1 < st.length; i += 2) L += (float) Math.hypot(st[i] - st[i - 2], st[i + 1] - st[i - 1]);
        if (L < dp(14)) { pad.flash(0); return; }
        if (!CounterStore.active(this)) { // 대기: 고른 시작 모양일 때만 회기 시작(다른 모양은 무시)
            String sh = shape(this);
            boolean ok = "circle".equals(sh) ? circle(drawn) : shapeOk(drawn, CounterStore.prefs(this).getString("bubTpl", ""));
            if (!ok) { pad.flash(2); return; }
            pad.flash(1);
            CounterReceiver.handle(getApplicationContext(), CounterReceiver.BEGIN);
            h.postDelayed(this::rebuild, 600); // 다음에 열면 회기 중 판(＋1 등)
            return;
        }
        pad.flash(1);
        act();
    };

    /** 한 붓(또는 이어 그은 획)이 동그라미인지: 크기가 있고, 끝이 처음 가까이 돌아오고, 중심에서 거리가 고르고, 한 바퀴쯤 돈다 */
    static boolean circle(List<float[]> drawn) {
        int n = 0;
        for (float[] st : drawn) n += st.length / 2;
        if (n < 8) return false;
        float[] x = new float[n], y = new float[n];
        int k = 0;
        for (float[] st : drawn) for (int i = 0; i + 1 < st.length; i += 2) { x[k] = st[i]; y[k] = st[i + 1]; k++; }
        float minX = x[0], maxX = x[0], minY = y[0], maxY = y[0], cx = 0, cy = 0;
        for (int i = 0; i < n; i++) { minX = Math.min(minX, x[i]); maxX = Math.max(maxX, x[i]); minY = Math.min(minY, y[i]); maxY = Math.max(maxY, y[i]); cx += x[i]; cy += y[i]; }
        cx /= n; cy /= n;
        float w = maxX - minX, hgt = maxY - minY;
        if (Math.min(w, hgt) < 30 || Math.max(w, hgt) > 3.0f * Math.min(w, hgt)) return false;
        float diag = (float) Math.hypot(w, hgt);
        if (Math.hypot(x[n - 1] - x[0], y[n - 1] - y[0]) > 0.4f * diag) return false; // 닫혀야 함
        double mean = 0, sq = 0;
        for (int i = 0; i < n; i++) { double r = Math.hypot(x[i] - cx, y[i] - cy); mean += r; sq += r * r; }
        mean /= n;
        double sd = Math.sqrt(Math.max(0, sq / n - mean * mean));
        if (mean <= 0 || sd / mean > 0.35) return false; // 중심에서 거리가 고름
        double turn = 0, prev = Math.atan2(y[0] - cy, x[0] - cx);
        for (int i = 1; i < n; i++) {
            double a = Math.atan2(y[i] - cy, x[i] - cx), d = a - prev;
            while (d > Math.PI) d -= 2 * Math.PI;
            while (d < -Math.PI) d += 2 * Math.PI;
            turn += d; prev = a;
        }
        return Math.abs(turn) > 1.6 * Math.PI; // 0.8바퀴 넘게 돎
    }

    /* ---------- 고른 모양 견주기(index.html shpMatch와 같은 계산): 획을 이어 붙여 N점으로 고르게 다시 찍고,
       긴 변을 1로 맞춰(가로세로 비율 유지) 무게중심을 0에 둔 뒤, 본보기(정방향·거꾸로)와 점마다 거리의 평균이 SHP_TOL보다 작으면 맞음 ---------- */
    static final int SHP_N = 32;
    static final double SHP_TOL = 0.18;
    static double[] shpNorm(double[] p) {
        int m = p.length / 2;
        if (m < 2) return null;
        double L = 0;
        for (int i = 1; i < m; i++) L += Math.hypot(p[2 * i] - p[2 * i - 2], p[2 * i + 1] - p[2 * i - 1]);
        if (L <= 0) return null;
        double step = L / (SHP_N - 1), acc = 0;
        double[] o = new double[SHP_N * 2];
        int k = 0;
        o[k++] = p[0]; o[k++] = p[1];
        double px = p[0], py = p[1];
        int i = 1;
        while (i < m && k < SHP_N * 2) {
            double qx = p[2 * i], qy = p[2 * i + 1], d = Math.hypot(qx - px, qy - py);
            if (d > 0 && acc + d >= step) {
                double t = (step - acc) / d, nx = px + t * (qx - px), ny = py + t * (qy - py);
                o[k++] = nx; o[k++] = ny; px = nx; py = ny; acc = 0;
            } else { acc += d; px = qx; py = qy; i++; }
        }
        while (k < SHP_N * 2) { o[k++] = p[2 * m - 2]; o[k++] = p[2 * m - 1]; }
        double minX = o[0], maxX = o[0], minY = o[1], maxY = o[1], cx = 0, cy = 0;
        for (int j = 0; j < SHP_N; j++) { minX = Math.min(minX, o[2 * j]); maxX = Math.max(maxX, o[2 * j]); minY = Math.min(minY, o[2 * j + 1]); maxY = Math.max(maxY, o[2 * j + 1]); }
        double s = Math.max(maxX - minX, maxY - minY);
        if (s <= 0) return null;
        for (int j = 0; j < SHP_N; j++) { o[2 * j] /= s; o[2 * j + 1] /= s; cx += o[2 * j]; cy += o[2 * j + 1]; }
        cx /= SHP_N; cy /= SHP_N;
        for (int j = 0; j < SHP_N; j++) { o[2 * j] -= cx; o[2 * j + 1] -= cy; }
        return o;
    }
    static double shpDist(double[] a, double[] b) {
        double f = 0, r = 0;
        for (int j = 0; j < SHP_N; j++) {
            f += Math.hypot(a[2 * j] - b[2 * j], a[2 * j + 1] - b[2 * j + 1]);
            int q = SHP_N - 1 - j;
            r += Math.hypot(a[2 * j] - b[2 * q], a[2 * j + 1] - b[2 * q + 1]);
        }
        return Math.min(f, r) / SHP_N;
    }
    static boolean shapeOk(List<float[]> drawn, String tpl) {
        if (tpl == null || tpl.trim().isEmpty()) return circle(drawn);
        int n = 0;
        for (float[] st : drawn) n += st.length;
        double[] p = new double[n];
        int k = 0;
        for (float[] st : drawn) for (float f : st) p[k++] = f;
        double[] a = shpNorm(p);
        if (a == null) return false;
        for (String one : tpl.split(";")) {
            String[] xs = one.trim().split(",");
            if (xs.length < 4) continue;
            double[] t = new double[xs.length - xs.length % 2];
            try { for (int j = 0; j < t.length; j++) t[j] = Double.parseDouble(xs[j].trim()); } catch (Exception e) { continue; }
            double[] b = shpNorm(t);
            if (b != null && shpDist(a, b) < SHP_TOL) return true;
        }
        return false;
    }

    /** 긋기 판: 아무 획이나 그으면 ＋1 */
    private class Pad extends View {
        final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG), box = new Paint(Paint.ANTI_ALIAS_FLAG), txt = new Paint(Paint.ANTI_ALIAS_FLAG);
        final List<float[]> strokes = new ArrayList<>();
        final List<Float> cur = new ArrayList<>();
        final Path path = new Path();
        boolean run;
        int fl;
        @SuppressLint("ClickableViewAccessibility")
        Pad(Context c) {
            super(c);
            ink.setStyle(Paint.Style.STROKE); ink.setStrokeWidth(dp(4)); ink.setStrokeCap(Paint.Cap.ROUND); ink.setStrokeJoin(Paint.Join.ROUND); ink.setColor(Color.parseColor("#1B6862"));
            txt.setColor(Color.parseColor("#7A8C8E")); txt.setTextSize(dp(13)); txt.setTextAlign(Paint.Align.CENTER);
            setOnTouchListener((x, e) -> {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN: h.removeCallbacks(judge); fl = 0; cur.clear(); cur.add(e.getX()); cur.add(e.getY()); path.moveTo(e.getX(), e.getY()); poke(); invalidate(); return true;
                    case MotionEvent.ACTION_MOVE:
                        for (int i = 0; i < e.getHistorySize(); i++) { cur.add(e.getHistoricalX(i)); cur.add(e.getHistoricalY(i)); path.lineTo(e.getHistoricalX(i), e.getHistoricalY(i)); }
                        cur.add(e.getX()); cur.add(e.getY()); path.lineTo(e.getX(), e.getY()); invalidate(); return true;
                    case MotionEvent.ACTION_UP: {
                        float[] f = new float[cur.size()]; for (int i = 0; i < f.length; i++) f[i] = cur.get(i);
                        if (f.length >= 2) strokes.add(f);
                        cur.clear(); h.removeCallbacks(judge); h.postDelayed(judge, 700); return true;
                    }
                    case MotionEvent.ACTION_CANCEL: cur.clear(); strokes.clear(); path.reset(); invalidate(); return true;
                }
                return false;
            });
        }
        List<float[]> take() { List<float[]> r = new ArrayList<>(strokes); strokes.clear(); return r; }
        void flash(int f) { fl = f; path.reset(); invalidate(); h.postDelayed(() -> { fl = 0; invalidate(); }, 500); }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), hh = getHeight(), r = dp(12);
            box.setStyle(Paint.Style.FILL);
            box.setColor(fl == 1 ? Color.parseColor("#D2E9E5") : Color.WHITE);
            c.drawRoundRect(0, 0, w, hh, r, r, box);
            box.setStyle(Paint.Style.STROKE); box.setStrokeWidth(dp(2));
            box.setColor(run ? Color.parseColor("#B3402A") : Color.parseColor("#1B6862"));
            c.drawRoundRect(dp(1), dp(1), w - dp(1), hh - dp(1), r, r, box);
            boolean wait = !CounterStore.active(getContext());
            String mk = mark(getContext());
            if (path.isEmpty() && fl == 0) c.drawText(wait ? mk + " 그리면 회기 시작" : "그으면 ＋1", w / 2, hh / 2 + dp(5), txt);
            if (fl == 2) c.drawText("circle".equals(shape(getContext())) ? "동그라미를 그려 주세요" : mk + " 모양을 그려 주세요", w / 2, hh / 2 + dp(5), txt);
            c.drawPath(path, ink);
        }
    }

    @Override
    public void onDestroy() {
        if (inst == this) inst = null;
        closePanel();
        inkRemove();
        h.removeCallbacksAndMessages(null);
        if (v != null && wm != null) { try { wm.removeView(v); } catch (Exception ignored) {} }
        v = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
