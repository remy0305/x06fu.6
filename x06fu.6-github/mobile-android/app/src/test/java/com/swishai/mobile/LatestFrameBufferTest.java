package com.swishai.mobile;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
public class LatestFrameBufferTest {
    @Test public void olderPendingFramesAreReleasedAndNewestIsTaken(){List<Integer> freed=new ArrayList<>();LatestFrameBuffer<Integer> buffer=new LatestFrameBuffer<>(freed::add);for(int i=0;i<100;i++)buffer.offer(i);assertEquals(99,freed.size());assertEquals(Integer.valueOf(99),buffer.take());assertFalse(buffer.pending());assertNull(buffer.take());assertEquals(99,freed.size());}
    @Test public void clearReleasesPendingFrameOnlyOnce(){List<Integer> freed=new ArrayList<>();LatestFrameBuffer<Integer> buffer=new LatestFrameBuffer<>(freed::add);buffer.offer(1);buffer.clear();buffer.clear();assertEquals(List.of(1),freed);}
    @Test public void consumerOwnsTakenFrameUntilItFinishes(){List<Integer> freed=new ArrayList<>();LatestFrameBuffer<Integer> buffer=new LatestFrameBuffer<>(freed::add);buffer.offer(1);Integer working=buffer.take();buffer.offer(2);buffer.offer(3);buffer.clear();assertEquals(List.of(2,3),freed);assertEquals(Integer.valueOf(1),working);}
}
