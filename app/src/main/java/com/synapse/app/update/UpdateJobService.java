package com.synapse.app.update;

import android.app.job.JobParameters;
import android.app.job.JobService;

/** Roda a cada ~12h: se tem versão nova no GitHub, mostra a notificação. */
public class UpdateJobService extends JobService {
    @Override
    public boolean onStartJob(JobParameters params) {
        new Thread(() -> {
            Updater.Release r = Updater.checkForUpdate(this);
            if (r != null) Updater.notifyUpdate(this, r);
            jobFinished(params, false);
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;
    }
}
