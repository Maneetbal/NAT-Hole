package io.github.that1tg.nmpflib.internal;

import io.github.that1tg.nmpflib.NmpfException;
import java.util.concurrent.CompletableFuture;
import org.junit.Test;
import static org.junit.Assert.*;

public class GatewayDiscoveryTest {
    @Test public void keepsCompletedProbeWhenSharedDeadlineHasExpired() throws Exception {
        CompletableFuture<String> completed=CompletableFuture.completedFuture("gateway");
        assertEquals("gateway",GatewayDiscovery.get(completed,System.nanoTime()-1));
    }

    @Test public void cancelsPendingProbeAfterSharedDeadline() throws Exception {
        CompletableFuture<String> pending=new CompletableFuture<String>();
        assertNull(GatewayDiscovery.get(pending,System.nanoTime()-1));
        assertTrue(pending.isCancelled());
    }

    @Test public void preservesThreadInterruption() throws Exception {
        CompletableFuture<String> pending=new CompletableFuture<String>();
        Thread.currentThread().interrupt();
        try {
            GatewayDiscovery.get(pending,Long.MAX_VALUE);
            fail("Expected interrupted discovery");
        } catch (NmpfException expected) {
            assertEquals("Gateway discovery interrupted",expected.getMessage());
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }
    @Test public void interruptedThreadDoesNotAcceptCompletedProbe() throws Exception {
        CompletableFuture<String> completed=CompletableFuture.completedFuture("gateway");
        Thread.currentThread().interrupt();
        try {
            GatewayDiscovery.get(completed,Long.MAX_VALUE);
            fail("Expected interrupted discovery");
        } catch (NmpfException expected) {
            assertEquals("Gateway discovery interrupted",expected.getMessage());
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }

}
