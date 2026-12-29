package com.zeb.zebzino;
import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.media.*;
import android.os.*;
import android.view.*;
import java.util.*;

public class GameView extends View {
  static { System.loadLibrary("zebzino_core"); System.loadLibrary("game"); }
  static native int payout(int bet, int n);
  static native int spin();
  static final int[] ORDER = {0,32,15,19,4,21,2,25,17,34,6,27,13,36,11,30,8,23,10,5,24,16,33,1,20,14,31,9,22,18,29,7,28,12,35,3,26};
  static final long[] CHIP = {10000, 50000, 100000, 500000, 1000000};
  static final int ROSE = 0xffe8b79a, AQUA = 0xff5ff0e0, DARK = 0xf20d1220, ROUND = 40000;
  // table spots: x, y, width, height, bet id
  static final float[][] SPOT = {{248,1655,330,150,0},{248,1832,310,155,37},{579,1832,310,155,38},{911,1832,310,155,39},
    {207,2008,228,155,42},{455,2008,228,155,40},{703,2008,228,155,41},{951,2008,228,155,43}};
  final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
  final Random rnd = new Random();
  final Bitmap board, winners, wheel, icon, f0, f1, f2;
  Bitmap dp;
  final SharedPreferences sp;
  final SoundPool pool; final int sChip, sLock, sSpin, sWin, sLose; MediaPlayer music;
  final Vibrator vib;
  final String uname, uid;
  final long epoch, opened = SystemClock.elapsedRealtime();
  long coins, round, won, betTotal, seen = -1;
  int chip, panel, result = -1, stage = -1;       // panel: 1 rules, 2 settings, 3 numbers
  boolean sfx, bgm, buzz, closed, resumed = true;
  final long[] bets = new long[44]; long[] last = new long[44];
  final ArrayList<int[]> undo = new ArrayList<>();
  final ArrayList<Integer> history = new ArrayList<>();
  final List<Object[]> ranks = new ArrayList<>();
  float s, ox, oy;

  public GameView(Activity a) {
    super(a);
    board = bmp(R.drawable.board); winners = bmp(R.drawable.winners); wheel = bmp(R.drawable.wheel); icon = bmp(R.drawable.icon);
    f0 = bmp(R.drawable.f0); f1 = bmp(R.drawable.f1); f2 = bmp(R.drawable.f2);
    sp = a.getSharedPreferences("zebzino", 0);
    coins = sp.getLong("coins", 1000000); chip = sp.getInt("chip", 0);
    sfx = sp.getBoolean("sfx", true); bgm = sp.getBoolean("bgm", true); buzz = sp.getBoolean("buzz", true);
    epoch = sp.getLong("epoch", System.currentTimeMillis());   // round 1 starts at first launch
    int my = sp.getInt("id", 1000000 + rnd.nextInt(9000000));
    sp.edit().putLong("epoch", epoch).putInt("id", my).apply();
    for (String h : sp.getString("history", "").split(",")) if (!h.isEmpty()) history.add(Integer.parseInt(h));
    Intent in = a.getIntent();
    String v = in.getStringExtra("userName"); uname = v == null || v.isEmpty() ? "You" : v;
    v = in.getStringExtra("userId"); uid = v == null ? "" + my : v;
    v = in.getStringExtra("dpPath"); if (v != null) dp = BitmapFactory.decodeFile(v);
    pool = new SoundPool.Builder().setMaxStreams(6).build();
    sChip = pool.load(a, R.raw.click, 1); sLock = pool.load(a, R.raw.stop, 1); sSpin = pool.load(a, R.raw.spin, 1);
    sWin = pool.load(a, R.raw.win, 1); sLose = pool.load(a, R.raw.lose, 1);
    music = MediaPlayer.create(a, R.raw.song);
    if (music != null) { music.setLooping(true); music.setVolume(.55f, .55f); }
    vib = (Vibrator) a.getSystemService(Context.VIBRATOR_SERVICE);
  }
  Bitmap bmp(int id) { return BitmapFactory.decodeResource(getResources(), id); }
  void pause() { resumed = false; if (music != null && music.isPlaying()) music.pause(); pool.autoPause(); }
  void resume() { resumed = true; pool.autoResume(); invalidate(); }
  boolean back() { if (panel == 0) return false; panel = 0; return true; }
  void play(int id) { if (sfx) pool.play(id, 1, 1, 1, 0, 1); }
  String money(long v) { return v >= 1000000 ? String.format(Locale.US, "%.2fM", v / 1e6) : v >= 1000 ? v / 1000 + "K" : "" + v; }
  int colour(int n) { return n == 0 ? 0xff12945a : payout(40, n) > 0 ? 0xffc11f33 : 0xff171a22; }

  void addHistory(int n) {
    history.add(n); while (history.size() > 7) history.remove(0);
    sp.edit().putString("history", android.text.TextUtils.join(",", history)).apply();
  }
  /** Betting is over: draw the number and settle at once, so closing the app cannot change it. */
  void close() {
    closed = true; result = spin(); won = 0;
    for (int b = 0; b < 44; b++) won += bets[b] * payout(b, result);
    coins += won - betTotal; sp.edit().putLong("coins", coins).apply();
    ranks.clear();
    if (won > 0) ranks.add(new Object[]{uname, won, true});
    for (int i = 1; i <= 6; i++) {
      long w = CHIP[rnd.nextInt(3)] * payout(rnd.nextInt(4) == 0 ? rnd.nextInt(37) : 37 + rnd.nextInt(7), result);
      if (w > 0) ranks.add(new Object[]{"Bot " + i, w, false});
    }
    Collections.sort(ranks, (x, y) -> Long.compare((Long) y[1], (Long) x[1]));
  }
  long clock() {        // drives the endless rounds; returns ms inside the current round
    long el = System.currentTimeMillis() - epoch, r = el / ROUND + 1, t = el % ROUND;
    if (r != round) {
      if (round > 0) {
        if (!closed && betTotal > 0) close();         // app was away when betting ended
        if (result >= 0) addHistory(result);
        for (long i = Math.min(r - round - 1, 7); i > 0; i--) addHistory(spin());
        if (betTotal > 0) last = bets.clone();
      }
      round = r; closed = false; result = -1; won = betTotal = 0; stage = -1; undo.clear(); Arrays.fill(bets, 0); ranks.clear();
    }
    if (t >= 20000 && !closed) close();
    int now = t < 20000 ? 0 : t < 23000 ? 1 : t < 31000 ? 2 : t < 35000 ? 3 : 4;
    if (now != stage) {
      if (now == 1) play(sLock);
      if (now == 2) play(sSpin);
      if (now == 3 && betTotal > 0) { play(won > 0 ? sWin : sLose); if (won > 0 && buzz) vib.vibrate(300); }
      stage = now;
    }
    return t;
  }

  void text(Canvas c, String t, float x, float y, float size, int col) {
    p.setShader(null); p.setStyle(Paint.Style.FILL); p.setTextSize(size); p.setTextAlign(Paint.Align.CENTER);
    p.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
    p.setColor(col); p.setShadowLayer(6, 0, 3, 0xcc000000); c.drawText(t, x, y + size * .35f, p); p.clearShadowLayer();
  }
  void rect(Canvas c, float x, float y, float w, float h, float round, int col) { p.setColor(col); c.drawRoundRect(x - w / 2, y - h / 2, x + w / 2, y + h / 2, round, round, p); }
  void box(Canvas c, float x, float y, float w, float h) { rect(c, x, y, w, h, 40, ROSE); rect(c, x, y, w - 8, h - 8, 36, DARK); }
  void dot(Canvas c, float x, float y, float r, int col) { p.setColor(col); c.drawCircle(x, y, r, p); }
  void glow(Canvas c, float x, float y, float r, int col) {
    p.setColor(0xff000000); p.setShader(new RadialGradient(x, y, r, col, col & 0xffffff, Shader.TileMode.CLAMP));
    c.drawCircle(x, y, r, p); p.setShader(null);
  }
  void image(Canvas c, Bitmap b, float x, float y, float w, float h) { p.setColor(0xff000000); c.drawBitmap(b, null, new RectF(x - w / 2, y - h / 2, x + w / 2, y + h / 2), p); }

  protected void onDraw(Canvas c) {
    long up = SystemClock.elapsedRealtime() - opened, t = clock();
    c.drawColor(0xff0b1020);
    s = Math.min(getWidth() / 1159f, getHeight() / 2576f); ox = (getWidth() - 1159 * s) / 2; oy = (getHeight() - 2576 * s) / 2;
    c.translate(ox, oy); c.scale(s, s);
    if (up < 3000) loading(c, up);
    else {
      if (music != null && resumed) { if (bgm && !music.isPlaying()) music.start(); else if (!bgm && music.isPlaying()) music.pause(); }
      if (t >= 35000 && seen != round && !ranks.isEmpty() && panel == 0) winnersScreen(c);
      else table(c, t);
    }
    if (resumed) postInvalidateOnAnimation();
  }

  void loading(Canvas c, long up) {
    float k = up / 3000f;
    for (int i = 0; i < 5; i++) glow(c, 579 + 420 * (float) Math.sin(up / 900.0 + i * 1.3), 500 + i * 420, 520, i % 2 == 0 ? 0x553fe0d0 : 0x55a050f0);
    image(c, icon, 579, 1100, 1040, 1040);
    for (int i = 0; i < 24; i++) glow(c, i * 397 % 1159, i * 911 % 2500, 8 + 14 * (float) Math.abs(Math.sin(up / 300.0 + i)), 0xccffe2cc);
    rect(c, 579, 2100, 848, 62, 31, ROSE); rect(c, 579, 2100, 836, 50, 25, DARK);
    p.setShader(new LinearGradient(167, 0, 991, 0, AQUA, 0xffb06cff, Shader.TileMode.CLAMP)); p.setColor(0xff000000);
    c.drawRoundRect(167, 2081, 167 + 824 * k, 2119, 19, 19, p); p.setShader(null);
    glow(c, 167 + 824 * k, 2100, 70, 0xffffffff);
    text(c, "Loading " + (int) (k * 100) + "%", 579, 1980, 60, ROSE);
    text(c, "Verified by Zeb Voice", 579, 2250, 40, AQUA);
  }

  void drawWheel(Canvas c, long t) {
    float k = Math.max(0, Math.min(1, (t - 23000) / 8000f)), e = 1 - (1 - k) * (1 - k) * (1 - k);
    float turn = (System.currentTimeMillis() % 24000) * .015f, step = 360f / 37, R = 330;
    image(c, wheel, 579, 1017, R * 2, R * 2);
    c.save(); c.rotate(turn, 579, 1017);
    RectF ring = new RectF(579 - R * .75f, 1017 - R * .75f, 579 + R * .75f, 1017 + R * .75f);
    for (int i = 0; i < 37; i++) {
      p.setColor(colour(ORDER[i])); c.drawArc(ring, -90 - step / 2 + i * step, step - .5f, true, p);
      c.save(); c.rotate(i * step, 579, 1017); text(c, "" + ORDER[i], 579, 1017 - R * .67f, 27, -1); c.restore();
    }
    dot(c, 579, 1017, R * .445f, ROSE); c.save(); c.clipPath(circle(579, 1017, R * .435f)); image(c, wheel, 579, 1017, R * 2, R * 2); c.restore();
    c.restore();
    if (t >= 23000) {       // ball circles backwards, then drops into the winning pocket
      int at = 0; while (ORDER[at] != result) at++;
      double a = Math.toRadians(turn + at * step - (1 - e) * 2160 - 90);
      float r = R * (.9f - .33f * Math.max(0, (k - .6f) / .4f));
      float x = 579 + r * (float) Math.cos(a), y = 1017 + r * (float) Math.sin(a);
      glow(c, x, y, 40, 0xaaffffff); dot(c, x, y, 17, -1);
    }
  }
  Path circle(float x, float y, float r) { Path o = new Path(); o.addCircle(x, y, r, Path.Direction.CW); return o; }

  void table(Canvas c, long t) {
    image(c, board, 579.5f, 1288, 1159, 2576);
    text(c, money(coins - (closed ? (t < 31000 ? won : 0) : betTotal)), 579, 213, 68, ROSE);
    text(c, "Round " + round, 579, 330, 42, AQUA);
    dot(c, 120, 335, 45, DARK); text(c, "?", 120, 335, 56, ROSE);
    dot(c, 1039, 335, 45, DARK); text(c, sfx ? "♪" : "×", 1039, 335, 56, ROSE);
    for (int i = 0; i < history.size(); i++) { int n = history.get(i); dot(c, 171 + 136.2f * i, 452, 46, colour(n)); text(c, "" + n, 171 + 136.2f * i, 452, 42, -1); }
    drawWheel(c, t);
    for (int i = 0; i < 6; i++) {
      float x = i < 3 ? 135 : 1024, y = 740 + 281 * (i % 3);
      dot(c, x, y, 72, 0xff25304a); text(c, "B" + (i + 1), x, y, 56, AQUA); text(c, "Bot " + (i + 1), x, y + 98, 34, -1);
      for (Object[] w : ranks) if (t >= 31000 && w[0].equals("Bot " + (i + 1))) { glow(c, x, y, 110, 0x88ffd27a); text(c, "+" + money((Long) w[1]), x, y - 100, 36, 0xffffd27a); }
    }
    String status = t < 20000 ? "BET  " + (20 - t / 1000) + "s" : t < 23000 ? "NO MORE BETS" : t < 31000 ? "SPINNING" : "NUMBER " + result;
    text(c, status, 579, 1443, t < 20000 ? 46 : 34, t >= 15000 && t < 20000 ? 0xffff6b6b : -1);
    text(c, "My bet " + money(betTotal), 579, 1535, 40, ROSE);
    box(c, 800, 1655, 490, 130); text(c, "NUMBERS 0-36  x36", 800, 1655, 40, AQUA);
    String[] name = {"0  x36", "1-12  x3", "13-24  x3", "25-36  x3", "ODD x2", "RED x2", "BLACK x2", "EVEN x2"};
    for (int i = 0; i < 8; i++) {
      float[] q = SPOT[i]; int b = (int) q[4];
      if (t >= 31000 && payout(b, result) > 0) rect(c, q[0], q[1], q[2], q[3], 30, ((int) (100 + 90 * Math.sin(t / 90.0)) << 24) | 0xffd27a);
      text(c, name[i], q[0], q[1], 42, -1);
      if (bets[b] > 0) { dot(c, q[0] + q[2] / 2 - 45, q[1] - q[3] / 2 + 40, 38, ROSE); text(c, money(bets[b]), q[0] + q[2] / 2 - 45, q[1] - q[3] / 2 + 40, 24, 0xff101420); }
    }
    for (int i = 0; i < 5; i++) {
      float x = 226 + 176.5f * i;
      if (i == chip) glow(c, x, 2230, 125, 0xcc5ff0e0);
      if (i == chip) { dot(c, x, 2230, 48, AQUA); }
      text(c, money(CHIP[i]), x, 2230, 34, i == chip ? 0xff101420 : -1);
    }
    if (t >= 31000 && t < 35000) {
      boolean win = won > 0; long ratio = betTotal > 0 ? won / betTotal : 0;
      Bitmap f = ratio >= 10 ? f2 : ratio >= 2 ? f1 : f0;
      float pop = Math.min(1, (t - 31000) / 300f), w = 800 * pop;
      image(c, f, 579, 1017, w, w * f.getHeight() / f.getWidth());
      dot(c, 579, 970, 80 * pop, colour(result)); text(c, "" + result, 579, 970, 90 * pop, -1);
      text(c, win ? (ratio >= 10 ? "JACKPOT " : "WIN ") + money(won) : betTotal > 0 ? "Try again" : "Next round soon", 579, 1100, 48 * pop, ROSE);
      if (win) for (int i = 0; i < 60; i++) rect(c, i * 173 % 1159, (t / 2 + i * 197) % 2576, 14, 28, 4, i % 2 == 0 ? AQUA : ROSE);
    }
    if (panel > 0) sheet(c);
  }

  void sheet(Canvas c) {
    rect(c, 579, 1288, 1159, 2576, 0, 0xbb000000);
    glow(c, 579, 700, 800, 0x665ff0e0); box(c, 579, 1340, 1060, 1960);
    dot(c, 1040, 430, 50, ROSE); text(c, "×", 1040, 430, 70, 0xff101420);
    if (panel == 3) {
      text(c, "PICK A NUMBER  x36", 579, 520, 56, ROSE);
      for (int n = 0; n <= 36; n++) {
        float x = n == 0 ? 579 : 219 + 144 * ((n - 1) % 6), y = n == 0 ? 660 : 800 + 170 * ((n - 1) / 6);
        dot(c, x, y, 62, colour(n)); text(c, "" + n, x, y, 50, -1);
        if (bets[n] > 0) text(c, money(bets[n]), x, y + 84, 30, AQUA);
      }
      text(c, "My bet " + money(betTotal), 579, 1950, 48, -1);
    } else if (panel == 2) {
      text(c, "SETTINGS", 579, 540, 80, ROSE);
      String[] n = {"Sound effects", "Music", "Vibration"}; boolean[] on = {sfx, bgm, buzz};
      for (int i = 0; i < 3; i++) {
        float y = 760 + i * 220; box(c, 579, y, 920, 170); text(c, n[i], 420, y, 50, -1);
        rect(c, 870, y, 200, 90, 45, on[i] ? 0xff1fbf9f : 0xff4a5068); dot(c, on[i] ? 925 : 815, y, 38, -1);
      }
      box(c, 579, 1440, 920, 150); text(c, "HOW TO PLAY", 579, 1440, 52, AQUA);
      if (dp != null) { c.save(); c.clipPath(circle(579, 1700, 100)); image(c, dp, 579, 1700, 200, 200); c.restore(); }
      text(c, uname, 579, 1870, 52, -1); text(c, "ID " + uid, 579, 1950, 40, ROSE);
    } else {
      text(c, "HOW TO PLAY", 579, 500, 80, ROSE);
      text(c, "ZEBZINO  •  Verified by Zeb Voice", 579, 600, 40, AQUA);
      String[][] rows = {{"1", "Choose a chip, then tap the table"}, {"2", "Bet in 20s, then no more bets"}, {"3", "The wheel has numbers 0 to 36"}, {"4", "Result is random, after betting closes"}};
      for (int i = 0; i < 4; i++) { float y = 730 + i * 110; dot(c, 150, y, 40, ROSE); text(c, rows[i][0], 150, y, 44, 0xff101420); text(c, rows[i][1], 620, y, 38, -1); }
      String[][] odds = {{"BET", "WINS", "CHANCE"}, {"One number", "x36", "2.70%"}, {"1-12 / 13-24 / 25-36", "x3", "32.43%"}, {"Red / Black", "x2", "48.65%"}, {"Odd / Even", "x2", "48.65%"}};
      for (int i = 0; i < 5; i++) {
        float y = 1220 + i * 130; box(c, 579, y, 960, 112); int col = i == 0 ? ROSE : -1;
        text(c, odds[i][0], 360, y, 38, col); text(c, odds[i][1], 720, y, 42, i == 0 ? ROSE : AQUA); text(c, odds[i][2], 930, y, 38, col);
      }
      text(c, "Returns 97.30% over time (house 2.70%)", 579, 1940, 38, ROSE);
      text(c, "0 wins only the 0 bet. x includes your stake.", 579, 2020, 34, -1);
      text(c, "Bot players are computer players", 579, 2090, 34, -1);
      text(c, "Rounds run non-stop, every 40 seconds", 579, 2160, 34, -1);
    }
  }

  void winnersScreen(Canvas c) {
    image(c, winners, 579.5f, 1288, 1159, 2576);
    dot(c, 579, 703, 105, colour(result)); text(c, "" + result, 579, 703, 110, -1);
    text(c, won > 0 ? "You won " + money(won) : "Round " + round, 579, 1008, 68, ROSE);
    float[][] at = {{579,1412,1553,1787},{264,1475,1622,1843},{893,1528,1685,1898}};
    for (int i = 0; i < 3 && i < ranks.size(); i++) {
      Object[] w = ranks.get(i); float x = at[i][0];
      if ((Boolean) w[2] && dp != null) { c.save(); c.clipPath(circle(x, at[i][1], 80)); image(c, dp, x, at[i][1], 160, 160); c.restore(); }
      else text(c, ((String) w[0]).substring(0, 1), x, at[i][1], 80, AQUA);
      text(c, (String) w[0], x, at[i][2], 36, 0xff2a1710); text(c, money((Long) w[1]), x, at[i][3], 46, ROSE);
    }
  }

  boolean near(float x, float y, float cx, float cy, float w, float h) { return Math.abs(x - cx) < w / 2 && Math.abs(y - cy) < h / 2; }
  void place(int bet, long amount) {
    if (closed || amount <= 0) return;
    if (betTotal + amount > coins) { play(sLose); return; }
    bets[bet] += amount; betTotal += amount; undo.add(new int[]{bet, (int) amount}); play(sChip);
  }

  public boolean onTouchEvent(MotionEvent e) {
    if (e.getAction() != MotionEvent.ACTION_DOWN || SystemClock.elapsedRealtime() - opened < 3000) return true;
    float x = (e.getX() - ox) / s, y = (e.getY() - oy) / s; long t = clock();
    if (t >= 35000 && seen != round && !ranks.isEmpty() && panel == 0) {
      if (near(x, y, 337, 2362, 340, 140) || near(x, y, 820, 2362, 340, 140)) seen = round;
    } else if (panel > 0) {
      if (near(x, y, 1040, 430, 130, 130)) panel = 0;
      else if (panel == 3) {
        for (int n = 0; n <= 36; n++)
          if (near(x, y, n == 0 ? 579 : 219 + 144 * ((n - 1) % 6), n == 0 ? 660 : 800 + 170 * ((n - 1) / 6), 130, 130)) place(n, CHIP[chip]);
      } else if (panel == 2) {
        if (near(x, y, 579, 760, 920, 170)) sfx = !sfx;
        if (near(x, y, 579, 980, 920, 170)) bgm = !bgm;
        if (near(x, y, 579, 1200, 920, 170)) buzz = !buzz;
        if (near(x, y, 579, 1440, 920, 150)) panel = 1;
        sp.edit().putBoolean("sfx", sfx).putBoolean("bgm", bgm).putBoolean("buzz", buzz).apply();
      }
    } else {
      for (float[] q : SPOT) if (near(x, y, q[0], q[1], q[2], q[3])) place((int) q[4], CHIP[chip]);
      for (int i = 0; i < 5; i++) if (near(x, y, 226 + 176.5f * i, 2230, 160, 160)) { chip = i; sp.edit().putInt("chip", i).apply(); play(sChip); }
      if (near(x, y, 800, 1655, 490, 130)) panel = 3;
      if (near(x, y, 120, 213, 140, 140)) ((Activity) getContext()).finish();
      if (near(x, y, 1039, 213, 140, 130)) panel = 2;
      if (near(x, y, 120, 335, 110, 110)) panel = 1;
      if (near(x, y, 1039, 335, 110, 110)) { sfx = !sfx; sp.edit().putBoolean("sfx", sfx).apply(); }
      if (!closed && near(x, y, 379, 2434, 150, 150) && !undo.isEmpty()) { int[] u = undo.remove(undo.size() - 1); bets[u[0]] -= u[1]; betTotal -= u[1]; play(sChip); }
      if (!closed && near(x, y, 579, 2434, 150, 150)) { Arrays.fill(bets, 0); betTotal = 0; undo.clear(); play(sChip); }
      if (near(x, y, 780, 2434, 150, 150) && betTotal == 0) for (int b = 0; b < 44; b++) place(b, last[b]);
    }
    return true;
  }
}
