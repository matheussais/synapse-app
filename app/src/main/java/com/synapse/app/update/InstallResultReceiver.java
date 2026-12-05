package com.synapse.app.update;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.widget.Toast;

/**
 * Recebe a resposta do instalador do Android: abre a confirmação "Atualizar" ou,
 * se o Android recusar, abre o download da versão nova no navegador (plano B).
 */
public class InstallResultReceiver extends BroadcastReceiver {
    @Override
    @SuppressWarnings("deprecation")
    public void onReceive(Context c, Intent intent) {
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) {
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    c.startActivity(confirm);
                    return;
                } catch (Exception ignored) {
                    // cai no plano B
                }
            } else {
                return;
            }
        } else if (status == PackageInstaller.STATUS_SUCCESS) {
            return;
        }
        if (status == PackageInstaller.STATUS_FAILURE_ABORTED && intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) == null) {
            return; // você tocou em "Cancelar"
        }
        String url = c.getSharedPreferences("prefs", Context.MODE_PRIVATE)
                .getString(Updater.PREF_LAST_URL, Updater.releasesPage());
        Toast.makeText(c, "O Android não deixou atualizar por aqui. Abrindo o download para instalar por cima…",
                Toast.LENGTH_LONG).show();
        try {
            c.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ignored) {
            // sem navegador
        }
    }
}
