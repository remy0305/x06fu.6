package com.swishai.mobile;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/** Exactly one pending frame; the consumer owns frames returned by take(). */
public final class LatestFrameBuffer<T> {
    private final AtomicReference<T> latest=new AtomicReference<>();
    private final Consumer<T> release;
    public LatestFrameBuffer(Consumer<T> release){this.release=release;}
    public void offer(T frame){T old=latest.getAndSet(frame);if(old!=null)release.accept(old);}
    public T take(){return latest.getAndSet(null);}
    public boolean pending(){return latest.get()!=null;}
    public void clear(){T old=take();if(old!=null)release.accept(old);}
}
