package com.synapse.app;

import android.app.job.JobParameters;
import android.app.job.JobService;

/** Roda a cada ~15 min: lê o resumo do robô e avisa operações abertas ou fechadas desde a última conferência. */
public class AlertsJobService extends JobService {
    @Override
    public boolean onStartJob(JobParameters params) {
        new Thread(() -> {
            try {
                if (Api.loggedIn(this)) Alerts.check(this, Api.estado(this));
            } catch (Exception ignored) {
            }
            jobFinished(params, false);
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;
    }
}
