package com.swishai.mobile;

/** Monotonic training time excludes pause; the first goal boundary remains immutable. */
public final class TrainingProgress {
    private final TrainingGoal goal;
    private long elapsed,runningSince=-1,reachedMs=-1;
    private int beforeShots,beforeMade;
    public TrainingProgress(TrainingGoal goal){this.goal=goal;}
    public synchronized void running(boolean value,long now){
        if(value&&runningSince<0)runningSince=now;
        if(!value&&runningSince>=0){elapsed+=Math.max(0,now-runningSince);runningSince=-1;}
    }
    public synchronized long elapsed(long now){return elapsed+(runningSince<0?0:Math.max(0,now-runningSince));}
    public synchronized boolean observe(int shots,int made,long now){
        long duration=elapsed(now);
        if(reachedMs<0&&goal.reached(shots,made,duration)){reachedMs=duration;beforeShots=shots;beforeMade=made;return true;}
        return false;
    }
    public TrainingGoal goal(){return goal;}
    public synchronized long reachedMs(){return reachedMs;}
    public synchronized int beforeShots(){return beforeShots;}
    public synchronized int beforeMade(){return beforeMade;}
}
