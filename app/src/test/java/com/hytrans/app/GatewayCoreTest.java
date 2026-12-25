package com.hytrans.app;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class GatewayCoreTest {

    static class FakeScheduler implements GatewayCore.Scheduler {
        final AtomicBoolean localBusy = new AtomicBoolean(false);
        final AtomicBoolean lanBusy = new AtomicBoolean(false);

        @Override
        public boolean isLocalBusy() {
            return localBusy.get();
        }

        @Override
        public void setLanBusy(boolean busy) {
            lanBusy.set(busy);
        }
    }

    static class ImmediateBackend implements GatewayCore.Backend {
        final AtomicInteger calls = new AtomicInteger();
        final AtomicReference<String> lastText = new AtomicReference<>();
        final AtomicReference<String> suffix = new AtomicReference<>("!");

        @Override
        public String modelId() {
            return "fake";
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public GatewayCore.Job start(GatewayCore.TranslateRequest req, GatewayCore.Events events) {
            calls.incrementAndGet();
            lastText.set(req.text);
            events.delta(req.text);
            events.delta(suffix.get());
            events.done(req.text + suffix.get(), 1, 2);
            return () -> {};
        }
    }

    private static GatewayCore.TranslateRequest req(String text) {
        GatewayCore.TranslateRequest r = new GatewayCore.TranslateRequest();
        r.text = text;
        r.source = "auto";
        r.target = "en";
        return r;
    }

    private static GatewayCore.JobEvent waitEvent(GatewayCore.JobHandle job, int type, long timeoutMs) throws Exception {
        long end = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < end) {
            GatewayCore.JobEvent ev = job.events().poll(50, TimeUnit.MILLISECONDS);
            if (ev != null && ev.type == type) return ev;
        }
        return null;
    }

    private static GatewayCore.JobEvent waitTerminal(GatewayCore.JobHandle job, long timeoutMs) throws Exception {
        long end = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < end) {
            GatewayCore.JobEvent ev = job.events().poll(50, TimeUnit.MILLISECONDS);
            if (ev != null && (ev.type == GatewayCore.JobEvent.DONE || ev.type == GatewayCore.JobEvent.ERROR)) return ev;
        }
        return null;
    }

    @Test
    public void immediateTranslationCollectsTextAndUsage() throws Exception {
        FakeScheduler sch = new FakeScheduler();
        ImmediateBackend be = new ImmediateBackend();
        GatewayCore core = new GatewayCore(be, sch);
        core.start();
        try {
            GatewayCore.JobHandle job = core.submit(req("你好"), 5000, 5000);
            GatewayCore.JobEvent delta = waitEvent(job, GatewayCore.JobEvent.DELTA, 2000);
            assertEquals("你好", delta.text);
            GatewayCore.JobEvent done = waitTerminal(job, 2000);
            assertEquals(GatewayCore.JobEvent.DONE, done.type);
            assertEquals("你好!", done.text);
            assertEquals(1, done.promptTokens);
            assertEquals(2, done.completionTokens);
            // DONE 事件先入队、finally 里才清 lanBusy，给调度线程一个极短的收尾时间
            long busyEnd = System.currentTimeMillis() + 500;
            while (sch.lanBusy.get() && System.currentTimeMillis() < busyEnd) Thread.sleep(5);
            assertFalse(sch.lanBusy.get());
        } finally {
            core.shutdown();
        }
    }

    @Test
    public void batchTranslatesSequentiallyWithoutDeltaEvents() throws Exception {
        FakeScheduler sch = new FakeScheduler();
        ImmediateBackend be = new ImmediateBackend();
        GatewayCore core = new GatewayCore(be, sch);
        core.start();
        try {
            GatewayCore.TranslateRequest r = req("");
            r.texts = Arrays.asList("a", "b", "c");
            GatewayCore.JobHandle job = core.submit(r, 5000, 5000);
            GatewayCore.JobEvent done = waitTerminal(job, 2000);
            assertEquals(GatewayCore.JobEvent.DONE, done.type);
            assertEquals(Arrays.asList("a!", "b!", "c!"), done.translations);
            assertEquals(3, be.calls.get());
        } finally {
            core.shutdown();
        }
    }

    @Test
    public void waitsWhileLocalBusyThenRuns() throws Exception {
        FakeScheduler sch = new FakeScheduler();
        ImmediateBackend be = new ImmediateBackend();
        GatewayCore core = new GatewayCore(be, sch);
        sch.localBusy.set(true);
        core.start();
        try {
            GatewayCore.JobHandle job = core.submit(req("x"), 5000, 5000);
            Thread.sleep(250);
            assertEquals(0, be.calls.get());
            sch.localBusy.set(false);
            GatewayCore.JobEvent done = waitTerminal(job, 2000);
            assertEquals(GatewayCore.JobEvent.DONE, done.type);
            assertEquals(1, be.calls.get());
        } finally {
            core.shutdown();
        }
    }

    @Test
    public void queuedJobTimesOutWhenLocalBusyLongerThanMaxWait() throws Exception {
        FakeScheduler sch = new FakeScheduler();
        ImmediateBackend be = new ImmediateBackend();
        GatewayCore core = new GatewayCore(be, sch);
        sch.localBusy.set(true);
        core.start();
        try {
            GatewayCore.JobHandle job = core.submit(req("x"), 5000, 200);
            GatewayCore.JobEvent ev = waitTerminal(job, 2000);
            assertEquals(GatewayCore.JobEvent.ERROR, ev.type);
            assertEquals(429, ev.httpStatus);
            assertEquals("busy", ev.code);
            assertEquals(0, be.calls.get());
        } finally {
            core.shutdown();
        }
    }

    @Test
    public void preemptsRunningJobBeforeAnyOutput() throws Exception {
        final FakeScheduler sch = new FakeScheduler();
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final CountDownLatch started = new CountDownLatch(1);
        final AtomicReference<GatewayCore.Events> evRef = new AtomicReference<>();
        GatewayCore.Backend backend = new GatewayCore.Backend() {
            @Override public String modelId() { return "slow"; }
            @Override public boolean isReady() { return true; }
            @Override public GatewayCore.Job start(GatewayCore.TranslateRequest req, GatewayCore.Events events) {
                evRef.set(events);
                started.countDown();
                return () -> cancelled.set(true);
            }
        };
        GatewayCore core = new GatewayCore(backend, sch);
        core.start();
        try {
            GatewayCore.JobHandle job = core.submit(req("long"), 5000, 5000);
            assertTrue(started.await(2, TimeUnit.SECONDS));
            assertTrue(sch.lanBusy.get());
            sch.localBusy.set(true);
            GatewayCore.JobEvent ev = waitTerminal(job, 2000);
            assertEquals(GatewayCore.JobEvent.ERROR, ev.type);
            assertEquals(503, ev.httpStatus);
            assertEquals("preempted_by_local", ev.code);
            assertTrue(cancelled.get());
        } finally {
            core.shutdown();
        }
    }

    @Test
    public void timeoutCancelsBackendAndReturns504() throws Exception {
        final FakeScheduler sch = new FakeScheduler();
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final CountDownLatch started = new CountDownLatch(1);
        GatewayCore.Backend backend = new GatewayCore.Backend() {
            @Override public String modelId() { return "slow"; }
            @Override public boolean isReady() { return true; }
            @Override public GatewayCore.Job start(GatewayCore.TranslateRequest req, GatewayCore.Events events) {
                started.countDown();
                return () -> cancelled.set(true);
            }
        };
        GatewayCore core = new GatewayCore(backend, sch);
        core.start();
        try {
            GatewayCore.JobHandle job = core.submit(req("long"), 150, 5000);
            assertTrue(started.await(2, TimeUnit.SECONDS));
            GatewayCore.JobEvent ev = waitTerminal(job, 2000);
            assertEquals(GatewayCore.JobEvent.ERROR, ev.type);
            assertEquals(504, ev.httpStatus);
            assertEquals("timeout", ev.code);
            assertTrue(cancelled.get());
        } finally {
            core.shutdown();
        }
    }

    @Test
    public void clientCancelStopsRunningBackend() throws Exception {
        final FakeScheduler sch = new FakeScheduler();
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final CountDownLatch started = new CountDownLatch(1);
        GatewayCore.Backend backend = new GatewayCore.Backend() {
            @Override public String modelId() { return "slow"; }
            @Override public boolean isReady() { return true; }
            @Override public GatewayCore.Job start(GatewayCore.TranslateRequest req, GatewayCore.Events events) {
                started.countDown();
                return () -> cancelled.set(true);
            }
        };
        GatewayCore core = new GatewayCore(backend, sch);
        core.start();
        try {
            GatewayCore.JobHandle job = core.submit(req("long"), 5000, 5000);
            assertTrue(started.await(2, TimeUnit.SECONDS));
            job.cancel();
            long end = System.currentTimeMillis() + 2000;
            while (!cancelled.get() && System.currentTimeMillis() < end) Thread.sleep(20);
            assertTrue(cancelled.get());
        } finally {
            core.shutdown();
        }
    }

    @Test
    public void queueIsBoundedAndRejectsWithBusy() throws Exception {
        final FakeScheduler sch = new FakeScheduler();
        final CountDownLatch started = new CountDownLatch(1);
        GatewayCore.Backend backend = new GatewayCore.Backend() {
            @Override public String modelId() { return "hold"; }
            @Override public boolean isReady() { return true; }
            @Override public GatewayCore.Job start(GatewayCore.TranslateRequest req, GatewayCore.Events events) {
                started.countDown();
                return () -> {};
            }
        };
        GatewayCore core = new GatewayCore(backend, sch, 2);
        core.start();
        try {
            GatewayCore.JobHandle first = core.submit(req("1"), 5000, 5000);
            assertTrue(started.await(2, TimeUnit.SECONDS));
            GatewayCore.JobHandle q1 = core.submit(req("2"), 5000, 5000);
            GatewayCore.JobHandle q2 = core.submit(req("3"), 5000, 5000);
            assertEquals(2, core.queuedCount());
            try {
                core.submit(req("4"), 5000, 5000);
                fail("expected BusyException");
            } catch (GatewayCore.BusyException expected) {
                // ok
            }
            // 取消排队请求后释放队列空位
            q1.cancel();
            assertEquals(1, core.queuedCount());
            first.cancel();
            q2.cancel();
        } finally {
            core.shutdown();
        }
    }

    @Test
    public void stopsAcceptingWhenShutdown() throws Exception {
        GatewayCore core = new GatewayCore(new ImmediateBackend(), new FakeScheduler());
        core.start();
        core.shutdown();
        try {
            core.submit(req("x"), 1000, 1000);
            fail("expected BusyException");
        } catch (GatewayCore.BusyException expected) {
            // ok
        }
    }
}
