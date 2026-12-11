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
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Telas do app: login e o acompanhamento do robô (Resumo, Operações, Histórico e Avisos), montadas em código. */
public class MainActivity extends Activity {

    static final int BG = Color.parseColor("#0B0E14");
    static final int CARD = Color.parseColor("#141924");
    static final int CARD2 = Color.parseColor("#1B2130");
    static final int LINE = Color.parseColor("#262D3B");
    static final int TEXT = Color.parseColor("#E6E9EF");
    static final int MUTED = Color.parseColor("#8A93A6");
    static final int GREEN = Color.parseColor("#22C55E");
    static final int RED = Color.parseColor("#EF4444");
    static final int ACCENT = Color.parseColor("#7C5CFF");
    static final int AMBER = Color.parseColor("#F59E0B");

    private static final Locale BR = new Locale("pt", "BR");
    private static final long ATUALIZA_MS = 10_000;
    private static final String[] ABAS = {"Resumo", "Operações", "Histórico", "Avisos"};
    private static final String[] ICONES = {"◉", "⇅", "☰", "🔔"};
    private static final Map<String, String> MERCADOS = new LinkedHashMap<>();
    static {
        MERCADOS.put("binance", "Cripto");
        MERCADOS.put("eua", "Ações EUA");
        MERCADOS.put("b3", "Ações B3");
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::carregar;
    private LinearLayout content, nav;
    private ScrollView scroll;
    private TextView status;
    private JSONObject estado;
    private String erro;
    private boolean carregando, semDados;
    private int aba = 0;
    private int periodo = 2;                     // 0 = 7 dias, 1 = 30 dias, 2 = tudo
    private final Set<String> encerrando = new HashSet<>();
    private boolean pedidoRobo;
    private Updater.Release pendingUpdate;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(CARD);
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

    @Override
    public void onBackPressed() {
        if (content != null && aba != 0) { trocarAba(0); return; }
        super.onBackPressed();
    }

    // =====================================================================
    // Login
    // =====================================================================

    private void montarLogin() {
        content = null;
        LinearLayout box = vbox();
        box.setPadding(dp(28), dp(90), dp(28), dp(28));
        box.setBackgroundColor(BG);
        TextView logo = text("◉", 44, ACCENT, true);
        box.addView(logo);
        box.addView(text("Synapse", 34, TEXT, true));
        TextView s = text("Acompanhe e controle o robô do seu PC pelo celular. Entre com a mesma conta configurada no robô.",
                15, MUTED, false);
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
    // Estrutura do painel: topo, conteúdo e barra de abas embaixo
    // =====================================================================

    private void montarPainel() {
        Alerts.schedule(this);
        LinearLayout root = vbox();
        root.setBackgroundColor(BG);

        LinearLayout top = hbox();
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(18), dp(16), dp(8), dp(6));
        LinearLayout tit = vbox();
        LinearLayout marca = hbox();
        marca.setGravity(Gravity.CENTER_VERTICAL);
        marca.addView(text("◉ ", 20, ACCENT, true));
        marca.addView(text("Synapse", 22, TEXT, true));
        tit.addView(marca);
        status = text("Carregando…", 12, MUTED, false);
        status.setPadding(0, dp(2), 0, 0);
        status.setOnClickListener(v -> carregar());
        tit.addView(status);
        top.addView(tit, new LinearLayout.LayoutParams(0, -2, 1));
        TextView menu = text("⋮", 26, MUTED, true);
        menu.setPadding(dp(16), dp(4), dp(12), dp(4));
        menu.setOnClickListener(v -> menu());
        top.addView(menu);
        root.addView(top);

        scroll = new ScrollView(this);
        content = vbox();
        content.setPadding(dp(14), dp(6), dp(14), dp(24));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        nav = hbox();
        nav.setBackgroundColor(CARD);
        nav.setPadding(0, dp(6), 0, dp(8));
        root.addView(nav, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
        desenharNav();
        render();
    }

    private void desenharNav() {
        nav.removeAllViews();
        for (int i = 0; i < ABAS.length; i++) {
            final int n = i;
            LinearLayout b = vbox();
            b.setGravity(Gravity.CENTER_HORIZONTAL);
            b.setPadding(0, dp(4), 0, dp(2));
            int cor = i == aba ? ACCENT : MUTED;
            TextView ic = text(ICONES[i], 18, cor, true);
            ic.setGravity(Gravity.CENTER);
            TextView lb = text(ABAS[i], 11, cor, i == aba);
            lb.setGravity(Gravity.CENTER);
            b.addView(ic);
            b.addView(lb);
            b.setOnClickListener(v -> trocarAba(n));
            nav.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
        }
    }

    private void trocarAba(int n) {
        aba = n;
        desenharNav();
        render();
        if (scroll != null) scroll.scrollTo(0, 0);
    }

    private void carregar() {
        handler.removeCallbacks(tick);
        if (!Api.loggedIn(this) || carregando) return;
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
                if (fe != null) estado = fe;
                erro = ferr;
                semDados = fv;
                limparEncerrando();
                render();
                handler.postDelayed(tick, ATUALIZA_MS);
            });
        }).start();
    }

    /** Operações que já sumiram do resumo não estão mais "encerrando". */
    private void limparEncerrando() {
        JSONObject e = estrategia();
        if (e == null || encerrando.isEmpty()) return;
        Set<String> abertas = new HashSet<>();
        JSONArray a = e.optJSONArray("abertas");
        for (int i = 0; a != null && i < a.length(); i++) abertas.add(a.optJSONObject(i).optString("id"));
        encerrando.retainAll(abertas);
    }

    private JSONObject estrategia() {
        JSONObject est = estado == null ? null : estado.optJSONObject("estrategias");
        if (est == null) return null;
        JSONObject e = est.optJSONObject("2");
        if (e == null && est.names() != null && est.names().length() > 0) e = est.optJSONObject(est.names().optString(0));
        return e;
    }

    private boolean roboOnline() {
        return estado != null && System.currentTimeMillis() - estado.optLong("enviado_ts", 0) * 1000L < 3 * 60_000L;
    }

    private void render() {
        if (content == null) return;
        content.removeAllViews();
        atualizarStatus();
        if (pendingUpdate != null) {
            LinearLayout c = card();
            LinearLayout l = hbox();
            l.setGravity(Gravity.CENTER_VERTICAL);
            l.addView(text("Atualização disponível: " + pendingUpdate.name, 14, TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
            TextView b = pilulaBotao("Atualizar", ACCENT, true);
            b.setOnClickListener(v -> iniciarAtualizacao(pendingUpdate));
            l.addView(b);
            c.addView(l);
            content.addView(c);
        }
        JSONObject e = estrategia();
        if (e == null) {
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
        if (aba == 0) telaResumo(e);
        else if (aba == 1) telaOperacoes(e.optJSONArray("abertas"));
        else if (aba == 2) telaHistorico(e.optJSONArray("fechadas"), e.optJSONObject("resumo"));
        else telaAvisos(e.optJSONArray("avisos"));
        TextView v = text("Versão " + Updater.currentVersionName(this) + " · " + Api.email(this), 11, MUTED, false);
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
        String hora = new SimpleDateFormat("dd/MM HH:mm:ss", BR).format(new Date(enviado));
        if (roboOnline()) {
            status.setText("● Robô online · atualizado às " + hora.substring(6));
            status.setTextColor(GREEN);
        } else {
            status.setText("● Robô sem enviar dados desde " + hora);
            status.setTextColor(AMBER);
        }
        if (erro != null) status.append("  ⚠ " + erro);
    }

    // =====================================================================
    // Aba Resumo
    // =====================================================================

    private void telaResumo(JSONObject e) {
        JSONObject r = e.optJSONObject("resumo");
        if (r == null) r = new JSONObject();
        double inicial = r.optDouble("inicial", 0), patr = r.optDouble("patrimonio", 0);

        // patrimônio + gráfico
        LinearLayout c = card();
        c.addView(text("Patrimônio", 13, MUTED, false));
        c.addView(text(brl(patr), 30, TEXT, true));
        if (inicial > 0) {
            double var = patr - inicial;
            LinearLayout l = hbox();
            l.setGravity(Gravity.CENTER_VERTICAL);
            l.setPadding(0, dp(4), 0, 0);
            l.addView(chip((var >= 0 ? "▲ " : "▼ ") + pct(100 * var / inicial), cor(var)));
            l.addView(espacoH(8));
            l.addView(text(brlSinal(var) + " desde o início", 13, MUTED, false));
            c.addView(l);
        }
        c.addView(espaco(12));
        ChartView chart = new ChartView(this);
        chart.setDados(curva(e.optJSONArray("curva")), periodo == 2 ? inicial : Double.NaN);
        c.addView(chart, new LinearLayout.LayoutParams(-1, dp(180)));
        LinearLayout per = hbox();
        per.setGravity(Gravity.CENTER);
        per.setPadding(0, dp(10), 0, 0);
        String[] nomes = {"7 dias", "30 dias", "Tudo"};
        for (int i = 0; i < 3; i++) {
            final int n = i;
            TextView b = pilulaBotao(nomes[i], i == periodo ? ACCENT : CARD2, i == periodo);
            b.setOnClickListener(v -> { periodo = n; render(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.leftMargin = dp(4);
            lp.rightMargin = dp(4);
            per.addView(b, lp);
        }
        c.addView(per);
        content.addView(c);

        // robô ligado / pausado
        boolean pausado = e.optBoolean("pausado");
        LinearLayout rb = card();
        LinearLayout l = hbox();
        l.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout info = vbox();
        info.addView(text(pausado ? "⏸  Robô pausado" : "▶  Robô ligado", 16, pausado ? AMBER : GREEN, true));
        info.addView(text(pausado ? "Não abre operações novas. As abertas continuam acompanhadas."
                : "Procurando entradas. Stop, trava de lucro e saídas sempre ativos.", 12, MUTED, false));
        l.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        TextView bt = pilulaBotao(pedidoRobo ? "Enviando…" : pausado ? "Ligar" : "Pausar", pausado ? GREEN : AMBER, true);
        bt.setEnabled(!pedidoRobo);
        bt.setOnClickListener(v -> confirmarRobo(pausado));
        l.addView(bt);
        rb.addView(l);
        content.addView(rb);

        // números
        int n = r.optInt("n"), ganhos = r.optInt("ganhos");
        grade(new String[][]{
                {"Saldo", brl(r.optDouble("saldo"))},
                {"Em aberto", brlSinal(r.optDouble("em_aberto"))},
                {"Realizado", brlSinal(r.optDouble("realizado"))},
                {"Acerto", n > 0 ? String.format(BR, "%.0f%%", 100.0 * ganhos / n) : "—"},
                {"Livre para operar", brl(r.optDouble("livre"))},
                {"Custos", brl(r.optDouble("custos"))},
        }, new int[]{TEXT, cor(r.optDouble("em_aberto")), cor(r.optDouble("realizado")), TEXT, TEXT, MUTED},
                new String[]{null, null, null, n > 0 ? ganhos + " de " + n + " operações" : null, null, "taxas e juros"});

        // atalho para as operações
        JSONArray ab = e.optJSONArray("abertas");
        int qtd = ab == null ? 0 : ab.length();
        LinearLayout at = card();
        LinearLayout la = hbox();
        la.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout ia = vbox();
        ia.addView(text(qtd + (qtd == 1 ? " operação aberta" : " operações abertas"), 15, TEXT, true));
        ia.addView(text("Resultado em aberto " + brlSinal(r.optDouble("em_aberto")), 12, cor(r.optDouble("em_aberto")), false));
        la.addView(ia, new LinearLayout.LayoutParams(0, -2, 1));
        la.addView(text("Ver  ›", 14, ACCENT, true));
        at.addView(la);
        at.setOnClickListener(v -> trocarAba(1));
        content.addView(at);
    }

    private List<long[]> curva(JSONArray a) {
        List<long[]> out = new ArrayList<>();
        if (a == null) return out;
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm", BR);
        long corte = periodo == 0 ? System.currentTimeMillis() - 7L * 86400_000L
                : periodo == 1 ? System.currentTimeMillis() - 30L * 86400_000L : 0;
        long[] antes = null;
        for (int i = 0; i < a.length(); i++) {
            JSONArray p = a.optJSONArray(i);
            if (p == null) continue;
            try {
                long t = f.parse(p.optString(0)).getTime();
                long v = Math.round(p.optDouble(1) * 100);
                if (t < corte) { antes = new long[]{corte, v}; continue; }
                if (antes != null && out.isEmpty()) out.add(antes);
                out.add(new long[]{t, v});
            } catch (Exception ignored) {
            }
        }
        if (out.isEmpty() && antes != null) {
            out.add(antes);
            out.add(new long[]{System.currentTimeMillis(), antes[1]});
        }
        return out;
    }

    private void grade(String[][] itens, int[] cores, String[] subs) {
        for (int i = 0; i < itens.length; i += 2) {
            LinearLayout linha = hbox();
            for (int j = i; j < i + 2 && j < itens.length; j++) {
                LinearLayout c = vbox();
                c.setPadding(dp(14), dp(12), dp(14), dp(12));
                c.setBackground(round(CARD, 14));
                c.addView(text(itens[j][0], 12, MUTED, false));
                c.addView(text(itens[j][1], 17, cores[j], true));
                if (subs[j] != null) c.addView(text(subs[j], 11, MUTED, false));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
                if (j == i) lp.rightMargin = dp(5); else lp.leftMargin = dp(5);
                linha.addView(c, lp);
            }
            LinearLayout.LayoutParams lpl = new LinearLayout.LayoutParams(-1, -2);
            lpl.bottomMargin = dp(10);
            content.addView(linha, lpl);
        }
    }

    // =====================================================================
    // Aba Operações
    // =====================================================================

    private void telaOperacoes(JSONArray a) {
        int n = a == null ? 0 : a.length();
        double total = 0;
        for (int i = 0; i < n; i++) total += a.optJSONObject(i).optDouble("lucro", 0);
        titulo(n + (n == 1 ? " operação aberta" : " operações abertas"), "Resultado em aberto " + brlSinal(total), cor(total));
        if (n == 0) {
            LinearLayout c = card();
            c.addView(text("Nenhuma operação aberta agora. O robô abre quando todas as regras forem cumpridas.", 14, MUTED, false));
            content.addView(c);
            return;
        }
        Map<String, List<JSONObject>> grupos = new LinkedHashMap<>();
        for (String m : MERCADOS.keySet()) grupos.put(m, new ArrayList<>());
        for (int i = 0; i < n; i++) {
            JSONObject o = a.optJSONObject(i);
            String m = o.optString("mercado");
            if (!grupos.containsKey(m)) grupos.put(m, new ArrayList<>());
            grupos.get(m).add(o);
        }
        for (Map.Entry<String, List<JSONObject>> g : grupos.entrySet()) {
            List<JSONObject> ops = g.getValue();
            if (ops.isEmpty()) continue;
            double soma = 0;
            for (JSONObject o : ops) soma += o.optDouble("lucro", 0);
            String nome = MERCADOS.containsKey(g.getKey()) ? MERCADOS.get(g.getKey()) : g.getKey();
            LinearLayout h = hbox();
            h.setGravity(Gravity.CENTER_VERTICAL);
            h.setPadding(dp(4), dp(14), dp(2), dp(8));
            LinearLayout ht = vbox();
            ht.addView(text(nome + " (" + ops.size() + ")", 15, TEXT, true));
            ht.addView(text("em aberto " + brlSinal(soma), 12, cor(soma), false));
            h.addView(ht, new LinearLayout.LayoutParams(0, -2, 1));
            if (ops.size() > 1) {
                TextView todas = pilulaBotao("Encerrar todas", RED, false);
                todas.setOnClickListener(v -> confirmarMercado(g.getKey(), nome, ops.size(), ops));
                h.addView(todas);
            }
            content.addView(h);
            for (JSONObject o : ops) cartaoOperacao(o);
        }
        TextView nota = text("Encerrar fecha a operação no último preço que o robô leu (até alguns segundos atrás na cripto; "
                + "até 2 minutos nas ações). O pedido vai para o robô no PC, que precisa estar ligado.", 11, MUTED, false);
        nota.setPadding(dp(4), dp(8), dp(4), 0);
        content.addView(nota);
    }

    private void cartaoOperacao(JSONObject o) {
        LinearLayout c = card();
        double lucro = o.optDouble("lucro", 0), p = o.optDouble("pct", 0);
        String id = o.optString("id");
        boolean compra = "COMPRA".equals(o.optString("lado"));
        LinearLayout l1 = hbox();
        l1.setGravity(Gravity.CENTER_VERTICAL);
        l1.addView(text(o.optString("ticker"), 17, TEXT, true));
        l1.addView(espacoH(8));
        l1.addView(chip(compra ? "COMPRA" : "VENDA", compra ? GREEN : RED));
        if ("trava".equals(o.optString("stop_por"))) { l1.addView(espacoH(6)); l1.addView(chip("🔒 TRAVA", ACCENT)); }
        l1.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        LinearLayout res = vbox();
        res.setGravity(Gravity.END);
        TextView tl = text(brlSinal(lucro), 17, cor(lucro), true);
        tl.setGravity(Gravity.END);
        res.addView(tl);
        TextView tp = text(pct(p), 12, cor(p), true);
        tp.setGravity(Gravity.END);
        res.addView(tp);
        l1.addView(res);
        c.addView(l1);
        c.addView(divisor());
        LinearLayout g = hbox();
        g.addView(par("Entrada", preco(o.optDouble("entrada"))), new LinearLayout.LayoutParams(0, -2, 1));
        g.addView(par("Atual", preco(o.optDouble("preco_atual"))), new LinearLayout.LayoutParams(0, -2, 1));
        g.addView(par("Stop", preco(o.optDouble("stop"))), new LinearLayout.LayoutParams(0, -2, 1));
        c.addView(g);
        c.addView(espaco(8));
        LinearLayout g2 = hbox();
        g2.addView(par("Posição", brl(o.optDouble("valor", 0))), new LinearLayout.LayoutParams(0, -2, 1));
        String custo = brl(o.optDouble("custo", 0));
        g2.addView(par("Custo", custo + (o.optDouble("juros", 0) > 0 ? " (juros " + brl(o.optDouble("juros")) + ")" : "")),
                new LinearLayout.LayoutParams(0, -2, 2));
        c.addView(g2);
        c.addView(espaco(10));
        LinearLayout l4 = hbox();
        l4.setGravity(Gravity.CENTER_VERTICAL);
        l4.addView(text("Desde " + data(o.optString("aberta_em")), 12, MUTED, false), new LinearLayout.LayoutParams(0, -2, 1));
        boolean pend = encerrando.contains(id);
        TextView enc = pilulaBotao(pend ? "Encerrando…" : "Encerrar", RED, false);
        enc.setEnabled(!pend);
        enc.setOnClickListener(v -> confirmarEncerrar(o));
        l4.addView(enc);
        c.addView(l4);
        content.addView(c);
    }

    // =====================================================================
    // Abas Histórico e Avisos
    // =====================================================================

    private void telaHistorico(JSONArray a, JSONObject r) {
        int n = a == null ? 0 : a.length();
        String sub = r != null && r.optInt("n") > 0
                ? String.format(BR, "%d no total · acerto %.0f%% · realizado %s", r.optInt("n"),
                100.0 * r.optInt("ganhos") / r.optInt("n"), brlSinal(r.optDouble("realizado"))) : "";
        titulo("Últimas operações fechadas", sub, r == null ? MUTED : cor(r.optDouble("realizado")));
        if (n == 0) {
            LinearLayout c = card();
            c.addView(text("Nenhuma operação fechada ainda.", 14, MUTED, false));
            content.addView(c);
            return;
        }
        LinearLayout c = card();
        for (int i = 0; i < n; i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            if (i > 0) c.addView(divisor());
            double lucro = o.optDouble("lucro", 0), p = o.optDouble("pct", 0);
            boolean compra = "COMPRA".equals(o.optString("lado"));
            LinearLayout l1 = hbox();
            l1.setGravity(Gravity.CENTER_VERTICAL);
            TextView seta = text(compra ? "▲" : "▼", 13, compra ? GREEN : RED, true);
            seta.setPadding(0, 0, dp(8), 0);
            l1.addView(seta);
            l1.addView(text(o.optString("ticker"), 15, TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
            l1.addView(text(brlSinal(lucro), 15, cor(lucro), true));
            c.addView(l1);
            LinearLayout l2 = hbox();
            l2.addView(text(o.optString("motivo") + " · " + data(o.optString("fechada_em")), 12, MUTED, false),
                    new LinearLayout.LayoutParams(0, -2, 1));
            l2.addView(text(pct(p), 12, cor(p), false));
            c.addView(l2);
        }
        content.addView(c);
    }

    private void telaAvisos(JSONArray a) {
        int n = a == null ? 0 : a.length();
        titulo("Avisos do robô", "Operações abertas e fechadas, das mais recentes para as mais antigas", MUTED);
        if (n == 0) {
            LinearLayout c = card();
            c.addView(text("Nenhum aviso ainda.", 14, MUTED, false));
            content.addView(c);
            return;
        }
        LinearLayout c = card();
        for (int i = 0; i < n; i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) continue;
            if (i > 0) c.addView(divisor());
            LinearLayout l = hbox();
            TextView ic = text(o.optString("icone"), 16, TEXT, false);
            ic.setPadding(0, 0, dp(10), 0);
            l.addView(ic);
            LinearLayout t = vbox();
            t.addView(text(o.optString("texto"), 13, TEXT, false));
            t.addView(text(data(o.optString("quando")), 11, MUTED, false));
            l.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
            c.addView(l);
        }
        content.addView(c);
    }

    // =====================================================================
    // Comandos para o robô
    // =====================================================================

    private boolean podeComandar() {
        if (estado != null && !estado.optBoolean("comandos")) {
            new AlertDialog.Builder(this).setTitle("Atualize o robô no PC")
                    .setMessage("O robô do PC ainda está numa versão que não recebe pedidos do celular. Feche e abra o robô de novo pelo iniciar.bat.")
                    .setPositiveButton("OK", null).show();
            return false;
        }
        return true;
    }

    private String avisoOffline() {
        return roboOnline() ? "" : "\n\n⚠ O robô parece desligado agora. O pedido fica guardado por 10 minutos e é feito quando ele voltar.";
    }

    private void confirmarRobo(boolean pausado) {
        if (!podeComandar()) return;
        String acao = pausado ? "ligar" : "pausar";
        new AlertDialog.Builder(this).setTitle(pausado ? "Ligar o robô?" : "Pausar o robô?")
                .setMessage((pausado ? "Ele volta a abrir operações novas quando houver sinal."
                        : "Ele para de abrir operações novas. As abertas continuam sendo acompanhadas (stop, trava de lucro e saídas).")
                        + avisoOffline())
                .setPositiveButton(pausado ? "Ligar" : "Pausar", (d, w) -> {
                    pedidoRobo = true;
                    render();
                    enviar(acao, () -> { pedidoRobo = false; render(); });
                })
                .setNegativeButton("Cancelar", null).show();
    }

    private void confirmarEncerrar(JSONObject o) {
        if (!podeComandar()) return;
        String id = o.optString("id");
        double lucro = o.optDouble("lucro", 0);
        new AlertDialog.Builder(this).setTitle("Encerrar " + o.optString("ticker") + "?")
                .setMessage("Fecha a operação no preço atual. Resultado agora: " + brlSinal(lucro) + " (" + pct(o.optDouble("pct", 0))
                        + "). Não dá para desfazer." + avisoOffline())
                .setPositiveButton("Encerrar", (d, w) -> {
                    encerrando.add(id);
                    render();
                    enviar("encerrar", () -> { encerrando.remove(id); render(); }, "op_id", id);
                })
                .setNegativeButton("Cancelar", null).show();
    }

    private void confirmarMercado(String mercado, String nome, int qtd, List<JSONObject> ops) {
        if (!podeComandar()) return;
        double soma = 0;
        for (JSONObject o : ops) soma += o.optDouble("lucro", 0);
        new AlertDialog.Builder(this).setTitle("Encerrar todas de " + nome + "?")
                .setMessage("Fecha as " + qtd + " operações no preço atual. Resultado em aberto: " + brlSinal(soma)
                        + ". Não dá para desfazer." + avisoOffline())
                .setPositiveButton("Encerrar " + qtd, (d, w) -> {
                    for (JSONObject o : ops) encerrando.add(o.optString("id"));
                    render();
                    enviar("encerrar_mercado", () -> { for (JSONObject o : ops) encerrando.remove(o.optString("id")); render(); },
                            "mercado", mercado);
                })
                .setNegativeButton("Cancelar", null).show();
    }

    /** Manda o pedido e acompanha o resultado (até 2 minutos). seFalhar desfaz o estado "enviando" da tela. */
    private void enviar(String acao, Runnable seFalhar, String... extras) {
        toast("Pedido enviado ao robô…");
        new Thread(() -> {
            String nome;
            try {
                nome = Api.comando(this, acao, extras);
            } catch (Api.ApiException e) {
                runOnUiThread(() -> { seFalhar.run(); erroDialogo(e.getMessage()); });
                return;
            }
            long fim = System.currentTimeMillis() + 120_000;
            while (System.currentTimeMillis() < fim) {
                try { Thread.sleep(2500); } catch (InterruptedException ignored) { }
                try {
                    String[] st = Api.statusComando(this, nome);
                    if ("feito".equals(st[0])) {
                        runOnUiThread(() -> {
                            if ("pausar".equals(acao) || "ligar".equals(acao)) pedidoRobo = false;
                            toast(st[1].isEmpty() ? "Feito." : st[1]);
                            carregar();
                        });
                        return;
                    }
                    if ("erro".equals(st[0])) {
                        runOnUiThread(() -> { seFalhar.run(); erroDialogo(st[1]); carregar(); });
                        return;
                    }
                } catch (Api.ApiException ignored) {
                }
            }
            runOnUiThread(() -> {
                seFalhar.run();
                erroDialogo("O robô ainda não respondeu. Se ele estiver desligado, o pedido é feito quando voltar (vale por 10 minutos).");
            });
        }).start();
    }

    private void erroDialogo(String msg) {
        if (isFinishing()) return;
        new AlertDialog.Builder(this).setTitle("Não deu certo").setMessage(msg).setPositiveButton("OK", null).show();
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
    // =====================================================================

    private void procurarAtualizacao() {
        long agora = System.currentTimeMillis();
        android.content.SharedPreferences p = getSharedPreferences("tela", MODE_PRIVATE);
        if (agora - p.getLong("ultima_busca", 0) < 30 * 60_000L) return;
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

    static String brlSinal(double v) {
        if (Double.isNaN(v)) return "—";
        String s = NumberFormat.getCurrencyInstance(BR).format(Math.abs(v));
        return (v > 0.005 ? "+" : v < -0.005 ? "−" : "") + s;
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
        if (s == null || s.length() < 16) return s == null ? "" : s;
        return s.substring(8, 10) + "/" + s.substring(5, 7) + " " + s.substring(11, 16);
    }

    static int cor(double v) {
        return v > 0.005 ? GREEN : v < -0.005 ? RED : TEXT;
    }

    private void titulo(String t, String sub, int corSub) {
        LinearLayout b = vbox();
        b.setPadding(dp(4), dp(8), 0, dp(10));
        b.addView(text(t, 20, TEXT, true));
        if (sub != null && !sub.isEmpty()) b.addView(text(sub, 13, corSub, false));
        content.addView(b);
    }

    private LinearLayout par(String rotulo, String valor) {
        LinearLayout b = vbox();
        b.addView(text(rotulo, 11, MUTED, false));
        b.addView(text(valor, 14, TEXT, true));
        return b;
    }

    private TextView chip(String t, int c) {
        TextView v = text(t, 11, c, true);
        v.setPadding(dp(8), dp(3), dp(8), dp(3));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(20));
        g.setColor(Color.argb(40, Color.red(c), Color.green(c), Color.blue(c)));
        v.setBackground(g);
        return v;
    }

    /** Botão em pílula: cheio (cor de fundo) ou contornado (borda e texto na cor). */
    private TextView pilulaBotao(String t, int c, boolean cheio) {
        TextView v = text(t, 13, cheio ? Color.WHITE : c, true);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(14), dp(7), dp(14), dp(7));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(20));
        if (cheio) g.setColor(c);
        else { g.setColor(Color.argb(25, Color.red(c), Color.green(c), Color.blue(c))); g.setStroke(dp(1), c); }
        v.setBackground(g);
        return v;
    }

    private LinearLayout card() {
        LinearLayout c = vbox();
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        c.setBackground(round(CARD, 16));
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
        e.setBackground(round(CARD, 12));
        return e;
    }

    private Button botao(String t, int color) {
        Button b = new Button(this);
        b.setText(t);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(16);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackground(round(color, 12));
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
