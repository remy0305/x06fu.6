package com.swishai.mobile;

import android.app.job.*;
import android.content.*;
import java.util.concurrent.*;

/** OS-scheduled cleanup plus cleanup on each entry. Never removes items younger than 30 days. */
public final class TrainingCleanupJob extends JobService {
    private ExecutorService worker;
    static void schedule(Context c){JobScheduler jobs=c.getSystemService(JobScheduler.class);jobs.schedule(new JobInfo.Builder(14001,new ComponentName(c,TrainingCleanupJob.class)).setPeriodic(6*60*60*1000L).setPersisted(true).build());}
    @Override public boolean onStartJob(JobParameters p){ExecutorService task=Executors.newSingleThreadExecutor();worker=task;task.execute(()->{boolean retry=false;try(TrainingStore store=new TrainingStore(this)){store.purgeExpired(System.currentTimeMillis());}catch(RuntimeException e){retry=true;}finally{jobFinished(p,retry);task.shutdown();}});return true;}
    @Override public boolean onStopJob(JobParameters p){if(worker!=null)worker.shutdown();return true;}
}
