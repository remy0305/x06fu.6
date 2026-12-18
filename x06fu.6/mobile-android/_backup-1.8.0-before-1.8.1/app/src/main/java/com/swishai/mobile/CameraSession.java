package com.swishai.mobile;

/** Lifecycle and inference admission. Stopping inference never tears down preview. */
public final class CameraSession {
    private boolean foreground,permission,preview,model,loading,analyzing;
    private int generation;
    public synchronized void foreground(boolean value){foreground=value;if(!value){preview=false;generation++;}}
    public synchronized void permission(boolean value){permission=value;if(!value){preview=false;generation++;}}
    public synchronized void preview(boolean value){if(preview!=value)generation++;preview=value;}
    public synchronized void loading(){loading=true;model=false;generation++;}
    public synchronized void loaded(){loading=false;model=true;}
    public synchronized void modelFailed(){loading=false;model=false;generation++;}
    public synchronized boolean canStart(){return foreground&&permission&&preview&&model&&!loading&&!analyzing;}
    public synchronized boolean start(){if(!canStart())return false;analyzing=true;generation++;return true;}
    public synchronized void stop(){if(analyzing){analyzing=false;generation++;}}
    public synchronized int reset(){return ++generation;}
    public synchronized int frameToken(){return runnable()?generation:-1;}
    private boolean runnable(){return analyzing&&foreground&&permission&&preview&&model&&!loading;}
    public synchronized boolean accepts(int token){return token>=0&&token==generation&&foreground&&permission&&preview&&model&&analyzing;}
    public synchronized boolean analyzing(){return analyzing;}
    public synchronized boolean modelReady(){return model;}
    public synchronized boolean isLoading(){return loading;}
    public synchronized boolean previewReady(){return preview;}
    public synchronized boolean isForeground(){return foreground;}
}
