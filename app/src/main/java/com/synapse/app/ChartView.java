package com.synapse.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Gráfico de linha do patrimônio, com área preenchida e leitura do ponto ao arrastar o dedo. */
public class ChartView extends View {

    private final List<long[]> pontos = new ArrayList<>();   // [tempo ms, valor * 100]
    private final Paint linha = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint area = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint base = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint texto = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ponto = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint caixa = new Paint(Paint.ANTI_ALIAS_FLAG);
    private double referencia = Double.NaN;
    private int toque = -1;
    private final float d;

    public ChartView(Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        linha.setStyle(Paint.Style.STROKE);
        linha.setStrokeWidth(2.2f * d);
        linha.setStrokeJoin(Paint.Join.ROUND);
        linha.setStrokeCap(Paint.Cap.ROUND);
        base.setStyle(Paint.Style.STROKE);
        base.setStrokeWidth(1f * d);
        base.setColor(Color.parseColor("#3A4254"));
        base.setPathEffect(new DashPathEffect(new float[]{6 * d, 6 * d}, 0));
        texto.setColor(Color.parseColor("#8A93A6"));
        texto.setTextSize(11 * d);
        caixa.setColor(Color.parseColor("#262D3B"));
    }

    /** pontos: tempo em ms e valor em reais. referencia: valor inicial (linha tracejada), ou NaN. */
    public void setDados(List<long[]> p, double referencia) {
        pontos.clear();
        pontos.addAll(p);
        this.referencia = referencia;
        toque = -1;
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (pontos.size() < 2) return false;
        if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
            toque = -1;
        } else {
            getParent().requestDisallowInterceptTouchEvent(true);
            toque = indicePerto(e.getX());
        }
        invalidate();
        return true;
    }

    private float esq() { return 6 * d; }
    private float dir() { return getWidth() - 6 * d; }
    private float topo() { return 26 * d; }
    private float fundo() { return getHeight() - 18 * d; }

    private long t0() { return pontos.get(0)[0]; }
    private long t1() { return pontos.get(pontos.size() - 1)[0]; }

    private float x(long t) {
        long a = t0(), b = t1();
        if (b <= a) return esq();
        return esq() + (dir() - esq()) * (float) (t - a) / (float) (b - a);
    }

    private double[] faixa() {
        double mn = Double.MAX_VALUE, mx = -Double.MAX_VALUE;
        for (long[] p : pontos) { mn = Math.min(mn, p[1] / 100.0); mx = Math.max(mx, p[1] / 100.0); }
        if (!Double.isNaN(referencia)) { mn = Math.min(mn, referencia); mx = Math.max(mx, referencia); }
        if (mx - mn < 1) { mx += 1; mn -= 1; }
        double folga = (mx - mn) * 0.08;
        return new double[]{mn - folga, mx + folga};
    }

    private float y(double v, double[] f) {
        return fundo() - (fundo() - topo()) * (float) ((v - f[0]) / (f[1] - f[0]));
    }

    private int indicePerto(float px) {
        int melhor = 0;
        float dist = Float.MAX_VALUE;
        for (int i = 0; i < pontos.size(); i++) {
            float dx = Math.abs(x(pontos.get(i)[0]) - px);
            if (dx < dist) { dist = dx; melhor = i; }
        }
        return melhor;
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (pontos.size() < 2) {
            texto.setTextAlign(Paint.Align.CENTER);
            c.drawText("O gráfico aparece depois das primeiras operações fechadas.", getWidth() / 2f, getHeight() / 2f, texto);
            return;
        }
        double[] f = faixa();
        double primeiro = Double.isNaN(referencia) ? pontos.get(0)[1] / 100.0 : referencia;
        double ultimo = pontos.get(pontos.size() - 1)[1] / 100.0;
        int cor = ultimo >= primeiro ? MainActivity.GREEN : MainActivity.RED;
        linha.setColor(cor);

        Path p = new Path();
        Path a = new Path();
        for (int i = 0; i < pontos.size(); i++) {
            float px = x(pontos.get(i)[0]), py = y(pontos.get(i)[1] / 100.0, f);
            if (i == 0) { p.moveTo(px, py); a.moveTo(px, fundo()); a.lineTo(px, py); }
            else { p.lineTo(px, py); a.lineTo(px, py); }
        }
        a.lineTo(x(t1()), fundo());
        a.close();
        area.setShader(new LinearGradient(0, topo(), 0, fundo(),
                Color.argb(90, Color.red(cor), Color.green(cor), Color.blue(cor)),
                Color.argb(0, Color.red(cor), Color.green(cor), Color.blue(cor)), Shader.TileMode.CLAMP));
        c.drawPath(a, area);
        if (!Double.isNaN(referencia)) {
            float yr = y(referencia, f);
            c.drawLine(esq(), yr, dir(), yr, base);
        }
        c.drawPath(p, linha);

        // datas do começo e do fim
        SimpleDateFormat fd = new SimpleDateFormat("dd/MM", new Locale("pt", "BR"));
        texto.setTextAlign(Paint.Align.LEFT);
        c.drawText(fd.format(new Date(t0())), esq(), getHeight() - 3 * d, texto);
        texto.setTextAlign(Paint.Align.RIGHT);
        c.drawText(fd.format(new Date(t1())), dir(), getHeight() - 3 * d, texto);

        int i = toque >= 0 ? toque : pontos.size() - 1;
        float px = x(pontos.get(i)[0]), py = y(pontos.get(i)[1] / 100.0, f);
        ponto.setColor(Color.argb(60, Color.red(cor), Color.green(cor), Color.blue(cor)));
        c.drawCircle(px, py, 8 * d, ponto);
        ponto.setColor(cor);
        c.drawCircle(px, py, 4 * d, ponto);
        if (toque >= 0) {
            String v = NumberFormat.getCurrencyInstance(new Locale("pt", "BR")).format(pontos.get(i)[1] / 100.0)
                    + "  ·  " + new SimpleDateFormat("dd/MM HH:mm", new Locale("pt", "BR")).format(new Date(pontos.get(i)[0]));
            texto.setTextAlign(Paint.Align.LEFT);
            texto.setColor(Color.WHITE);
            float w = texto.measureText(v) + 16 * d;
            float bx = Math.max(esq(), Math.min(px - w / 2, dir() - w));
            c.drawRoundRect(new RectF(bx, 0, bx + w, 20 * d), 6 * d, 6 * d, caixa);
            c.drawText(v, bx + 8 * d, 14 * d, texto);
            texto.setColor(Color.parseColor("#8A93A6"));
            base.setPathEffect(null);
            c.drawLine(px, 20 * d, px, fundo(), base);
            base.setPathEffect(new DashPathEffect(new float[]{6 * d, 6 * d}, 0));
        }
    }
}
