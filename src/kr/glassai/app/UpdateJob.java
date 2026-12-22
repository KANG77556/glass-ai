package kr.glassai.app;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/** 앱을 열지 않아도 12시간마다 새 버전을 확인한다. 껐다 켜도 유지된다. */
public class UpdateJob extends JobService {
    private static final int DAILY = 1;
    private static final int SOON = 2;

    static void schedule(Context c) {
        JobScheduler jobs = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        for (JobInfo j : jobs.getAllPendingJobs()) if (j.getId() == DAILY) return;
        jobs.schedule(job(c, DAILY).setPeriodic(12 * 3_600_000L).setPersisted(true).build());
    }

    /** 쓰는 중이라 미뤘을 때 15분 뒤 다시 본다. */
    static void soon(Context c) {
        JobScheduler jobs = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        jobs.schedule(job(c, SOON).setMinimumLatency(15 * 60_000L).build());
    }

    static void cancel(Context c) {
        ((JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE)).cancelAll();
    }

    private static JobInfo.Builder job(Context c, int id) {
        return new JobInfo.Builder(id, new ComponentName(c, UpdateJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY);
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        Updater.inBackground(this, () -> jobFinished(params, false));
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }
}
