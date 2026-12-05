package com.synapse.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Notificações de operação aberta/fechada. Confere o resumo do robô a cada ~15 minutos em segundo plano (o menor
 * intervalo que o Android permite sem servidor de push) e sempre que o app está aberto.
 */
public final class Alerts {
    private Alerts() {}

    private static final String CHANNEL = "operacoes";
    private static final int JOB_ID = 5301;
    private static final String PREFS = "alertas";

    public static void schedule(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        for (JobInfo j : js.getAllPendingJobs()) if (j.getId() == JOB_ID) return;
        JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(c, AlertsJobService.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(15L * 60 * 1000)
                .setPersisted(true)
                .build();
        try {
            js.schedule(job);
        } catch (RuntimeException ignored) {
        }
    }

    public static void cancel(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js != null) js.cancel(JOB_ID);
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply();
    }

    /** Avisos de abrir/fechar que ainda não foram notificados. Na primeira vez só marca tudo como visto. */
    public static void check(Context c, JSONObject estado) {
        if (estado == null) return;
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        boolean primeira = !p.contains("vistos");
        Set<String> vistos = new HashSet<>(p.getStringSet("vistos", new HashSet<>()));
        Set<String> agora = new HashSet<>();
        List<String[]> novos = new ArrayList<>();
        JSONObject est = estado.optJSONObject("estrategias");
        if (est == null) return;
        for (String n : new String[]{"1", "2"}) {
            JSONObject e = est.optJSONObject(n);
            if (e == null) continue;
            JSONArray av = e.optJSONArray("avisos");
            if (av == null) continue;
            for (int i = 0; i < av.length(); i++) {
                JSONObject a = av.optJSONObject(i);
                if (a == null) continue;
                String tipo = a.optString("tipo");
                if (!tipo.equals("abriu") && !tipo.equals("fechou")) continue;
                String chave = n + "|" + a.optString("quando") + "|" + a.optString("ticker") + "|" + tipo;
                agora.add(chave);
                if (!vistos.contains(chave)) novos.add(new String[]{n, a.optString("icone"), a.optString("texto"), chave});
            }
        }
        // guarda só o que ainda aparece no resumo (a lista não cresce para sempre)
        p.edit().putStringSet("vistos", agora).apply();
        if (primeira) return;
        for (String[] a : novos) notify(c, "Estratégia " + a[0], (a[1].isEmpty() ? "" : a[1] + " ") + a[2], a[3].hashCode());
    }

    private static void notify(Context c, String titulo, String texto, int id) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Operações do robô", NotificationManager.IMPORTANCE_HIGH));
        Intent open = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 1, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_trade)
                .setContentTitle(titulo)
                .setContentText(texto)
                .setStyle(new Notification.BigTextStyle().bigText(texto))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
        try {
            nm.notify(id, n);
        } catch (SecurityException ignored) {
        }
    }
}
