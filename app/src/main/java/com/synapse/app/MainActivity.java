package com.synapse.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.synapse.app.update.Updater;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Telas do app: login e o acompanhamento das duas estratégias do robô (tudo montado em código, sem XML). */
public class MainActivity extends Activity {

    static final int BG = Color.parseColor("#0E1117");
    static final int CARD = Color.parseColor("#171C27");
    static final int LINE = Color.parseColor("#262D3B");
    static final int TEXT = Color.parseColor("#E6E9EF");
    static final int MUTED = Color.parseColor("#8A93A6");
    static final int GREEN = Color.parseColor("#22C55E");
    static final int RED = Color.parseColor("#EF4444");
    static final int ACCENT = Color.parseColor("#7C5CFF");
    static final int AMBER = Color.parseColor("#F59E0B");

    private static final Locale BR = new Locale("pt", "BR");
    private static final long ATUALIZA_MS = 10_000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::carregar;
    private LinearLayout content;
    private LinearLayout abasView;
    private String abasDesenhadas = "";
    private TextView status;
    private JSONObject estado;
    private String erro;
    private boolean carregando, semDados;
    private int aba = 2;
    private long recebidoEm;
    private Updater.Release pendingUpdate;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        aba = getSharedPreferences("tela", MODE_PRIVATE).getInt("aba", 2);
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        }
        Updater.schedule(this);
        if (Api.loggedIn(this)) montarPainel(); else montarLogin();
        if (getIntent() != null && getIntent().getBooleanExtra(Updater.EXTRA_UPDATE, false)) abrirAtualizacao();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent.getBooleanExtra(Updater.EXTRA_UPDATE, false)) abrirAtualizacao();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Api.loggedIn(this) && content != null) carregar();
        procurarAtualizacao();
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
    }

    // =====================================================================
    // Login
    // =====================================================================

    private void montarLogin() {
        content = null;
        LinearLayout box = vbox();
        box.setPadding(dp(28), dp(80), dp(28), dp(28));
        box.setBackgroundColor(BG);
        TextView t = text("Synapse", 34, TEXT, true);
        box.addView(t);
        TextView s = text("Acompanhe o robô do seu PC pelo celular. Entre com a mesma conta configurada no robô.", 15, MUTED, false);
        s.setPadding(0, dp(8), 0, dp(28));
        box.addView(s);
        EditText email = campo("E-mail", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        email.setText(Api.email(this));
        EditText senha = campo("Senha", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(email);
        box.addView(espaco(12));
        box.addView(senha);
        box.addView(espaco(20));
        TextView msg = text("", 14, RED, false);
        Button entrar = botao("Entrar", ACCENT);
        box.addView(entrar);
        box.addView(espaco(12));
        box.addView(msg);
        entrar.setOnClickListener(v -> {
            String e = email.getText().toString(), p = senha.getText().toString();
            if (e.trim().isEmpty() || p.isEmpty()) { msg.setText("Preencha o e-mail e a senha."); return; }
            entrar.setEnabled(false);
            entrar.setText("Entrando…");
            msg.setText("");
            new Thread(() -> {
                try {
                    Api.login(this, e, p);
                    runOnUiThread(() -> { Alerts.schedule(this); montarPainel(); carregar(); });
                } catch (Api.ApiException ex) {
                    runOnUiThread(() -> { entrar.setEnabled(true); entrar.setText("Entrar"); msg.setText(ex.getMessage()); });
                }
            }).start();
        });
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        sv.setFillViewport(true);
        sv.addView(box);
        setContentView(sv);
    }

    // =====================================================================
    // Painel
    // =====================================================================

    private void montarPainel() {
        Alerts.schedule(this);
        LinearLayout root = vbox();
        root.setBackgroundColor(BG);

        LinearLayout top = vbox();
        top.setPadding(dp(18), dp(18), dp(18), dp(8));
        LinearLayout linha = hbox();
        TextView titulo = text("Synapse", 26, TEXT, true);
        linha.addView(titulo, new LinearLayout.LayoutParams(0, -2, 1));
        TextView menu = text("⋮", 26, MUTED, true);
        menu.setPadding(dp(16), 0, dp(4), 0);
        menu.setOnClickListener(v -> menu());
        linha.addView(menu);
        top.addView(linha);
        status = text("Carregando…", 13, MUTED, false);
        status.setPadding(0, dp(4), 0, dp(10));
        status.setOnClickListener(v -> carregar());
        top.addView(status);

        LinearLayout abas = hbox();
        abasView = abas;
        abasDesenhadas = "";
        top.addView(abas);
        root.addView(top);

        ScrollView sv = new ScrollView(this);
        content = vbox();
        content.setPadding(dp(14), dp(4), dp(14), dp(30));
        sv.addView(content);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        render();
    }

    /** Estratégias que o robô está enviando (a Estratégia 1 pode estar desligada no PC). */
    private int[] disponiveis() {
        JSONObject est = estado == null ? null : estado.optJSONObject("estrategias");
        if (est == null) return new int[]{1, 2};
        boolean t1 = est.has("1"), t2 = est.has("2");
        if (t1 && t2) return new int[]{1, 2};
        if (t2) return new int[]{2};
        if (t1) return new int[]{1};
        return new int[]{1, 2};
    }

    private void desenharAbas(LinearLayout abas) {
        int[] lista = disponiveis();
        boolean temAba = false;
        for (int n : lista) if (n == aba) temAba = true;
        if (!temAba) aba = lista[0];
        String chave = java.util.Arrays.toString(lista) + aba;
        if (chave.equals(abasDesenhadas)) return;
        abasDesenhadas = chave;
        abas.removeAllViews();
        abas.setVisibility(lista.length > 1 ? View.VISIBLE : View.GONE);
        if (lista.length == 1) return;
        for (int n : lista) {
            final int num = n;
            TextView b = text("Estratégia " + n, 15, n == aba ? Color.WHITE : MUTED, true);
            b.setGravity(Gravity.CENTER);
            b.setPadding(0, dp(10), 0, dp(10));
            b.setBackground(round(n == aba ? ACCENT : CARD, 10));
            b.setOnClickListener(v -> {
                aba = num;
                getSharedPreferences("tela", MODE_PRIVATE).edit().putInt("aba", aba).apply();
                render();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            if (n == 1) lp.rightMargin = dp(8);
            abas.addView(b, lp);
        }
    }

    private void carregar() {
        handler.removeCallbacks(tick);
        if (!Api.loggedIn(this)) return;
        if (carregando) return;
        carregando = true;
        new Thread(() -> {
            JSONObject e = null;
            String err = null;
            boolean vazio = false;
            try {
                e = Api.estado(this);
                vazio = e == null;
                if (e != null) Alerts.check(this, e);
            } catch (Api.ApiException ex) {
                err = ex.getMessage();
                if (ex.code == 400 || ex.getMessage().contains("expirou")) {
                    runOnUiThread(() -> { Api.logout(this); Alerts.cancel(this); montarLogin(); });
                }
            }
            final JSONObject fe = e;
            final String ferr = err;
            final boolean fv = vazio;
            runOnUiThread(() -> {
                carregando = false;
                if (isFinishing() || content == null) return;
                if (fe != null) { estado = fe; recebidoEm = System.currentTimeMillis(); }
                erro = ferr;
                semDados = fv;
                render();
                handler.postDelayed(tick, ATUALIZA_MS);
            });
        }).start();
    }

    private void render() {
        if (content == null) return;
        if (abasView != null) desenharAbas(abasView);
        content.removeAllViews();
        atualizarStatus();
        if (pendingUpdate != null) {
            LinearLayout c = card();
            c.addView(text("Atualização disponível: " + pendingUpdate.name, 15, TEXT, true));
            Button b = botao("Atualizar agora", ACCENT);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(10);
            c.addView(b, lp);
            b.setOnClickListener(v -> iniciarAtualizacao(pendingUpdate));
            content.addView(c);
        }
        if (estado == null) {
            LinearLayout c = card();
            if (semDados) {
                c.addView(text("O robô ainda não enviou nada para esta conta", 16, TEXT, true));
                TextView t = text("No painel do robô no PC, abra a aba Conta → \"📱 Celular — app Synapse\" e entre com este mesmo e-mail ("
                        + Api.email(this) + "). Os dados aparecem aqui em poucos segundos.", 14, MUTED, false);
                t.setPadding(0, dp(6), 0, 0);
                c.addView(t);
            } else if (erro != null) {
                c.addView(text(erro, 15, RED, false));
            } else {
                c.addView(text("Carregando…", 15, MUTED, false));
            }
            content.addView(c);
            return;
        }
        JSONObject est = estado.optJSONObject("estrategias");
        JSONObject e = est == null ? null : est.optJSONObject(String.valueOf(aba));
        if (e == null) {
            LinearLayout c = card();
            c.addView(text("Sem dados desta estratégia.", 15, MUTED, false));
            content.addView(c);
            return;
        }
        resumo(e);
        abertas(e.optJSONArray("abertas"));
        historico(e.optJSONArray("fechadas"));
        avisos(e.optJSONArray("avisos"));
        TextView v = text("Versão " + Updater.currentVersionName(this) + " · " + Api.email(this), 12, MUTED, false);
        v.setGravity(Gravity.CENTER);
        v.setPadding(0, dp(18), 0, 0);
        content.addView(v);
    }

    private void atualizarStatus() {
        if (status == null) return;
        if (estado == null) {
            status.setText(erro != null ? "⚠ " + erro : "Carregando…");
            status.setTextColor(erro != null ? AMBER : MUTED);
            return;
        }
        long enviado = estado.optLong("enviado_ts", 0) * 1000L;
        long atraso = System.currentTimeMillis() - enviado;
        String hora = new SimpleDateFormat("dd/MM HH:mm:ss", BR).format(new Date(enviado));
        if (atraso < 3 * 60_000L) {
            status.setText("● Robô online · atualizado às " + hora.substring(6));
            status.setTextColor(GREEN);
        } else {
            status.setText("● Robô sem enviar dados desde " + hora + " (PC desligado, sem internet ou robô fechado)");
            status.setTextColor(AMBER);
        }
        if (erro != null) status.append("\n⚠ " + erro);
    }

    private void resumo(JSONObject e) {
        JSONObject r = e.optJSONObject("resumo");
        if (r == null) return;
        LinearLayout c = card();
        LinearLayout l1 = hbox();
        l1.addView(text("Patrimônio", 13, MUTED, false), new LinearLayout.LayoutParams(0, -2, 1));
        if (e.optBoolean("pausado")) l1.addView(chip("PAUSADA", AMBER));
        c.addView(l1);
        c.addView(text(brl(r.optDouble("patrimonio")), 28, TEXT, true));
        double inicial = r.optDouble("inicial", 0);
        if (inicial > 0) {
            double var = 100 * (r.optDouble("patrimonio") - inicial) / inicial;
            c.addView(text(pct(var) + " desde o início (" + brl(inicial) + ")", 13, cor(var), false));
        }
        c.addView(espaco(12));
        LinearLayout g1 = hbox();
        g1.addView(metric("Saldo", brl(r.optDouble("saldo")), TEXT), new LinearLayout.LayoutParams(0, -2, 1));
        g1.addView(metric("Em aberto", brl(r.optDouble("em_aberto")), cor(r.optDouble("em_aberto"))), new LinearLayout.LayoutParams(0, -2, 1));
        c.addView(g1);
        c.addView(espaco(10));
        LinearLayout g2 = hbox();
        int n = r.optInt("n"), ganhos = r.optInt("ganhos");
        g2.addView(metric("Realizado", brl(r.optDouble("realizado")), cor(r.optDouble("realizado"))), new LinearLayout.LayoutParams(0, -2, 1));
        g2.addView(metric("Acerto", n > 0 ? String.format(BR, "%.0f%% (%d de %d)", 100.0 * ganhos / n, ganhos, n) : "—", TEXT),
                new LinearLayout.LayoutParams(0, -2, 1));
        c.addView(g2);
        c.addView(espaco(10));
        LinearLayout g3 = hbox();
        g3.addView(metric("Custos pagos/estimados", brl(r.optDouble("custos")), MUTED), new LinearLayout.LayoutParams(0, -2, 1));
        g3.addView(metric("Livre para operar", brl(r.optDouble("livre")), TEXT), new LinearLayout.LayoutParams(0, -2, 1));
        c.addView(g3);
        content.addView(c);
    }

    private void abertas(JSONArray a) {
        int n = a == null ? 0 : a.length();
        secao("Operações ativas (" + n + ")");
        if (n == 0) {
            LinearLayout c = card();
            c.addView(text("Nenhuma operação aberta agora.", 14, MUTED, false));
            content.addView(c);
            return;
        }
        for (int i = 0; i < n; i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            LinearLayout c = card();
            double lucro = o.optDouble("lucro", 0), p = o.optDouble("pct", 0);
            LinearLayout l1 = hbox();
            l1.setGravity(Gravity.CENTER_VERTICAL);
            l1.addView(text(o.optString("ticker"), 17, TEXT, true));
            l1.addView(espacoH(8));
            l1.addView(chip(o.optString("lado"), "COMPRA".equals(o.optString("lado")) ? GREEN : RED));
            if ("trava".equals(o.optString("stop_por"))) { l1.addView(espacoH(6)); l1.addView(chip("🔒 TRAVA", ACCENT)); }
            View fill = new View(this);
            l1.addView(fill, new LinearLayout.LayoutParams(0, 1, 1));
            l1.addView(text(brl(lucro), 17, cor(lucro), true));
            c.addView(l1);
            LinearLayout l2 = hbox();
            l2.addView(text("Entrada " + preco(o.optDouble("entrada")) + " → " + preco(o.optDouble("preco_atual")), 13, MUTED, false),
                    new LinearLayout.LayoutParams(0, -2, 1));
            l2.addView(text(pct(p), 13, cor(p), true));
            c.addView(l2);
            String custo = "Stop " + preco(o.optDouble("stop")) + " · Custo " + brl(o.optDouble("custo", 0));
            if (o.optDouble("juros", 0) > 0) custo += " (juros " + brl(o.optDouble("juros")) + ")";
            c.addView(text(custo, 12, MUTED, false));
            c.addView(text("Posição " + brl(o.optDouble("valor", 0)) + " · desde " + data(o.optString("aberta_em")), 12, MUTED, false));
            content.addView(c);
        }
    }

    private void historico(JSONArray a) {
        int n = a == null ? 0 : a.length();
        if (n == 0) return;
        secao("Últimas operações fechadas");
        LinearLayout c = card();
        for (int i = 0; i < n; i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            if (i > 0) c.addView(divisor());
            double lucro = o.optDouble("lucro", 0), p = o.optDouble("pct", 0);
            LinearLayout l1 = hbox();
            l1.addView(text(o.optString("ticker") + "  " + ("COMPRA".equals(o.optString("lado")) ? "▲" : "▼"), 15, TEXT, true),
                    new LinearLayout.LayoutParams(0, -2, 1));
            l1.addView(text(brl(lucro), 15, cor(lucro), true));
            c.addView(l1);
            LinearLayout l2 = hbox();
            l2.addView(text(o.optString("motivo") + " · " + data(o.optString("fechada_em")), 12, MUTED, false),
                    new LinearLayout.LayoutParams(0, -2, 1));
            l2.addView(text(pct(p), 12, cor(p), false));
            c.addView(l2);
        }
        content.addView(c);
    }

    private void avisos(JSONArray a) {
        int n = a == null ? 0 : a.length();
        if (n == 0) return;
        secao("Avisos do robô");
        LinearLayout c = card();
        for (int i = 0; i < n; i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            if (i > 0) c.addView(divisor());
            c.addView(text(o.optString("icone") + " " + o.optString("texto"), 13, TEXT, false));
            c.addView(text(data(o.optString("quando")), 11, MUTED, false));
        }
        content.addView(c);
    }

    private void menu() {
        String[] itens = {"Atualizar agora", "Procurar atualização do app", "Sair da conta"};
        new AlertDialog.Builder(this).setItems(itens, (d, w) -> {
            if (w == 0) carregar();
            else if (w == 1) procurarAtualizacaoManual();
            else {
                new AlertDialog.Builder(this).setMessage("Sair da conta " + Api.email(this) + "?")
                        .setPositiveButton("Sair", (x, y) -> {
                            handler.removeCallbacks(tick);
                            Api.logout(this);
                            Alerts.cancel(this);
                            estado = null;
                            montarLogin();
                        })
                        .setNegativeButton("Cancelar", null).show();
            }
        }).show();
    }

    // =====================================================================
    // Atualização do app (GitHub Releases)
    // =====================================================================

    private void procurarAtualizacao() {
        long agora = System.currentTimeMillis();
        android.content.SharedPreferences p = getSharedPreferences("tela", MODE_PRIVATE);
        if (agora - p.getLong("ultima_busca", 0) < 3 * 3600_000L) return;
        p.edit().putLong("ultima_busca", agora).apply();
        new Thread(() -> {
            Updater.Release r = Updater.checkForUpdate(this);
            runOnUiThread(() -> { pendingUpdate = r; if (content != null) render(); });
        }).start();
    }

    private void procurarAtualizacaoManual() {
        toast("Procurando atualização…");
        new Thread(() -> {
            Updater.Release r = Updater.checkForUpdate(this);
            runOnUiThread(() -> {
                pendingUpdate = r;
                if (r == null) toast("Você já está na versão mais nova.");
                if (content != null) render();
            });
        }).start();
    }

    private void abrirAtualizacao() {
        new Thread(() -> {
            Updater.Release r = Updater.checkForUpdate(this);
            runOnUiThread(() -> {
                if (r == null) { toast("Você já está na versão mais nova."); return; }
                pendingUpdate = r;
                if (content != null) render();
                iniciarAtualizacao(r);
            });
        }).start();
    }

    private void iniciarAtualizacao(Updater.Release r) {
        if (!getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(this).setTitle("Permitir atualizações")
                    .setMessage("Para o app se atualizar sozinho, ative \"Permitir desta fonte\" na próxima tela. Depois volte e toque em Atualizar de novo.")
                    .setPositiveButton("Abrir", (d, w) -> {
                        try {
                            startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
                        } catch (Exception e) {
                            startActivity(new Intent(Settings.ACTION_SETTINGS));
                        }
                    })
                    .setNegativeButton("Agora não", null).show();
            return;
        }
        TextView st = text("Baixando… 0%", 15, Color.BLACK, false);
        st.setPadding(dp(24), dp(16), dp(24), dp(8));
        AlertDialog dlg = new AlertDialog.Builder(this).setTitle("Atualizando").setView(st).setCancelable(false).create();
        dlg.show();
        new Thread(() -> {
            try {
                Updater.downloadAndInstall(this, r, pc -> runOnUiThread(() -> st.setText("Baixando… " + pc + "%")));
                runOnUiThread(dlg::dismiss);
            } catch (Exception e) {
                runOnUiThread(() -> {
                    dlg.dismiss();
                    new AlertDialog.Builder(this).setTitle("Não deu pra atualizar")
                            .setMessage("Confira a internet e tente de novo.\n\n" + e.getMessage())
                            .setPositiveButton("OK", null).show();
                });
            }
        }).start();
    }

    // =====================================================================
    // Formatação e peças de tela
    // =====================================================================

    static String brl(double v) {
        if (Double.isNaN(v)) return "—";
        return NumberFormat.getCurrencyInstance(BR).format(v);
    }

    static String pct(double v) {
        if (Double.isNaN(v)) return "—";
        return String.format(BR, "%+.2f%%", v);
    }

    static String preco(double v) {
        if (Double.isNaN(v) || v == 0) return "—";
        double a = Math.abs(v);
        String f = a >= 1000 ? "%,.2f" : a >= 1 ? "%,.4f" : a >= 0.01 ? "%.6f" : "%.8f";
        String s = String.format(BR, f, v);
        if (a < 1000 && s.contains(",")) s = s.replaceAll("0+$", "").replaceAll(",$", "");
        return s;
    }

    static String data(String s) {
        // "2026-12-05 13:52:47" -> "05/12 13:52"
        if (s == null || s.length() < 16) return s == null ? "" : s;
        return s.substring(8, 10) + "/" + s.substring(5, 7) + " " + s.substring(11, 16);
    }

    static int cor(double v) {
        return v > 0.005 ? GREEN : v < -0.005 ? RED : TEXT;
    }

    private void secao(String t) {
        TextView tv = text(t, 14, MUTED, true);
        tv.setPadding(dp(4), dp(18), 0, dp(8));
        content.addView(tv);
    }

    private LinearLayout metric(String rotulo, String valor, int corValor) {
        LinearLayout b = vbox();
        b.addView(text(rotulo, 12, MUTED, false));
        b.addView(text(valor, 16, corValor, true));
        return b;
    }

    private TextView chip(String t, int c) {
        TextView v = text(t, 11, c, true);
        v.setPadding(dp(8), dp(2), dp(8), dp(2));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(20));
        g.setColor(Color.argb(40, Color.red(c), Color.green(c), Color.blue(c)));
        v.setBackground(g);
        return v;
    }

    private LinearLayout card() {
        LinearLayout c = vbox();
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        c.setBackground(round(CARD, 14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(10);
        c.setLayoutParams(lp);
        return c;
    }

    private View divisor() {
        View v = new View(this);
        v.setBackgroundColor(LINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(1));
        lp.topMargin = dp(10);
        lp.bottomMargin = dp(10);
        v.setLayoutParams(lp);
        return v;
    }

    private GradientDrawable round(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private EditText campo(String hint, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(type);
        e.setTextColor(TEXT);
        e.setHintTextColor(MUTED);
        e.setTextSize(16);
        e.setSingleLine(true);
        e.setPadding(dp(14), dp(12), dp(14), dp(12));
        e.setBackground(round(CARD, 10));
        return e;
    }

    private Button botao(String t, int color) {
        Button b = new Button(this);
        b.setText(t);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(16);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackground(round(color, 10));
        b.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(50)));
        return b;
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private LinearLayout vbox() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setLayoutParams(new ViewGroup.LayoutParams(-1, -2));
        return l;
    }

    private LinearLayout hbox() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        return l;
    }

    private View espaco(int h) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(h)));
        return v;
    }

    private View espacoH(int w) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(w), 1));
        return v;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
