package com.hytrans.app;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 局域网翻译调度核心（纯 Java，可 JVM 单测）：
 * - 有界等待队列 + 单 Dispatcher 串行执行（不并发 llama-server）
 * - 本机翻译空闲时才出队；执行中本机开始忙碌时抢占（未输出立即；已输出最多等 5 秒）
 * - 超时 / 客户端断开取消 / 服务停止
 */
public class GatewayCore {
    public interface Backend {
        String modelId();
        boolean isReady();
        Job start(TranslateRequest req, Events events);
    }

    public interface Job {
        void cancel();
    }

    public interface Events {
        void delta(String text);
        void done(String fullText, int promptTokens, int completionTokens);
        void error(String code, String message);
    }

    public interface Scheduler {
        boolean isLocalBusy();
        void setLanBusy(boolean busy);
    }

    public static class TranslateRequest {
        public String text = "";
        public List<String> texts = null; // 批量输入（非 null 时按批量串行）
        public String source = "auto";
        public String target = "";
        public String style = "general";
        public List<String[]> glossary = null;
        public boolean chat = false;
        public String rawChatBody = null;

        public boolean isBatch() {
            return texts != null;
        }
    }

    public static class JobEvent {
        public static final int DELTA = 1;
        public static final int DONE = 2;
        public static final int ERROR = 3;

        public final int type;
        public final String text;
        public final List<String> translations;
        public final String code;
        public final String message;
        public final int httpStatus;
        public final int index;
        public final long elapsedMs;
        public final int promptTokens;
        public final int completionTokens;

        private JobEvent(int type, String text, List<String> translations, String code, String message,
                         int httpStatus, int index, long elapsedMs, int promptTokens, int completionTokens) {
            this.type = type;
            this.text = text;
            this.translations = translations;
            this.code = code;
            this.message = message;
            this.httpStatus = httpStatus;
            this.index = index;
            this.elapsedMs = elapsedMs;
            this.promptTokens = promptTokens;
            this.completionTokens = completionTokens;
        }

        public static JobEvent delta(String text) {
            return new JobEvent(DELTA, text, null, null, null, 0, -1, 0, 0, 0);
        }

        public static JobEvent done(String text, List<String> translations, long elapsedMs, int promptTokens, int completionTokens) {
            return new JobEvent(DONE, text, translations, null, null, 200, -1, elapsedMs, promptTokens, completionTokens);
        }

        public static JobEvent error(int httpStatus, String code, String message, int index) {
            return new JobEvent(ERROR, null, null, code, message == null ? "" : message, httpStatus, index, 0, 0, 0);
        }
    }

    public static class BusyException extends Exception {
        public BusyException(String msg) {
            super(msg);
        }
    }

    private static class SingleOutcome {
        String text;
        String code;
        String message;
        int status;
        int index = -1;
        int promptTokens;
        int completionTokens;

        static SingleOutcome ok(String t) {
            SingleOutcome o = new SingleOutcome();
            o.text = t == null ? "" : t;
            return o;
        }

        static SingleOutcome err(int status, String code, String message) {
            SingleOutcome o = new SingleOutcome();
            o.status = status;
            o.code = code;
            o.message = message;
            return o;
        }

        boolean isError() {
            return code != null;
        }
    }

    public class JobHandle {
        public final TranslateRequest request;
        final int timeoutMs;
        final int maxWaitMs;
        final long submittedAt = System.currentTimeMillis();
        final BlockingQueue<JobEvent> events = new ArrayBlockingQueue<>(128);
        volatile boolean cancelRequested = false;
        volatile boolean started = false;
        volatile boolean finished = false;
        volatile Job backendJob;

        JobHandle(TranslateRequest request, int timeoutMs, int maxWaitMs) {
            this.request = request;
            this.timeoutMs = timeoutMs;
            this.maxWaitMs = maxWaitMs;
        }

        public BlockingQueue<JobEvent> events() {
            return events;
        }

        public boolean isFinished() {
            return finished;
        }

        /** 客户端断开 / 调用方主动取消（任意线程调用，不阻塞）。 */
        public void cancel() {
            GatewayCore.this.cancel(this);
        }
    }

    private final Backend backend;
    private final Scheduler scheduler;
    private final int queueCapacity;
    private final ArrayBlockingQueue<JobHandle> queue;
    private final AtomicLong totalRequests = new AtomicLong();
    private final AtomicLong completedRequests = new AtomicLong();
    private volatile boolean running = false;
    private volatile JobHandle active;
    private Thread dispatcher;

    public GatewayCore(Backend backend, Scheduler scheduler) {
        this(backend, scheduler, 8);
    }

    public GatewayCore(Backend backend, Scheduler scheduler, int queueCapacity) {
        this.backend = backend;
        this.scheduler = scheduler;
        this.queueCapacity = Math.max(1, queueCapacity);
        this.queue = new ArrayBlockingQueue<>(this.queueCapacity);
    }

    public synchronized void start() {
        if (running) return;
        running = true;
        dispatcher = new Thread(this::dispatchLoop, "lan-dispatcher");
        dispatcher.setDaemon(true);
        dispatcher.start();
    }

    public void shutdown() {
        running = false;
        JobHandle h;
        while ((h = queue.poll()) != null) {
            offerEvent(h, JobEvent.error(503, "service_unavailable", "服务已停止", -1), 200);
            h.finished = true;
        }
        JobHandle a = active;
        if (a != null) {
            a.cancelRequested = true;
            Job bj = a.backendJob;
            if (bj != null) {
                try {
                    bj.cancel();
                } catch (Throwable ignored) {
                }
            }
        }
        Thread d = dispatcher;
        if (d != null) d.interrupt();
    }

    public boolean isRunning() {
        return running;
    }

    public JobHandle submit(TranslateRequest req, int timeoutMs, int maxWaitMs) throws BusyException {
        if (!running) throw new BusyException("服务未运行");
        JobHandle h = new JobHandle(req, timeoutMs, maxWaitMs);
        if (!queue.offer(h)) throw new BusyException("等待队列已满");
        totalRequests.incrementAndGet();
        return h;
    }

    public int queuedCount() {
        return queue.size();
    }

    public int activeCount() {
        return active == null ? 0 : 1;
    }

    public long totalRequests() {
        return totalRequests.get();
    }

    public long completedRequests() {
        return completedRequests.get();
    }

    public void cancel(JobHandle job) {
        if (job == null) return;
        job.cancelRequested = true;
        if (!job.started) {
            if (queue.remove(job)) {
                job.finished = true;
            }
        } else {
            Job bj = job.backendJob;
            if (bj != null) {
                try {
                    bj.cancel();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private void dispatchLoop() {
        JobHandle pending = null;
        while (running) {
            try {
                if (pending == null) {
                    pending = queue.poll(80, TimeUnit.MILLISECONDS);
                    if (pending == null) continue;
                }
                if (pending.cancelRequested) {
                    pending.finished = true;
                    pending = null;
                    continue;
                }
                long now = System.currentTimeMillis();
                if (now - pending.submittedAt > pending.maxWaitMs) {
                    offerEvent(pending, JobEvent.error(429, "busy", "服务繁忙，请稍后重试", -1), 500);
                    pending.finished = true;
                    pending = null;
                    continue;
                }
                if (scheduler.isLocalBusy()) {
                    Thread.sleep(50);
                    continue;
                }
                if (!backend.isReady()) {
                    offerEvent(pending, JobEvent.error(503, "engine_not_ready", "翻译引擎未就绪", -1), 500);
                    pending.finished = true;
                    pending = null;
                    continue;
                }
                JobHandle job = pending;
                pending = null;
                executeJob(job);
            } catch (InterruptedException ie) {
                break;
            } catch (Throwable ignored) {
                // 保持调度线程存活
            }
        }
        JobHandle p = pending;
        if (p != null) p.finished = true;
    }

    private void executeJob(JobHandle job) {
        job.started = true;
        active = job;
        scheduler.setLanBusy(true);
        long start = System.currentTimeMillis();
        try {
            if (job.request.isBatch()) {
                List<String> texts = job.request.texts;
                List<String> outs = new ArrayList<>();
                for (int i = 0; i < texts.size(); i++) {
                    if (job.cancelRequested || !running) break;
                    TranslateRequest single = copySingle(job.request, texts.get(i));
                    SingleOutcome oc = runSingle(job, single, i, false);
                    if (oc.isError()) {
                        offerEvent(job, JobEvent.error(oc.status, oc.code, oc.message, i), 1500);
                        return;
                    }
                    outs.add(oc.text);
                }
                if (!job.cancelRequested && running) {
                    long elapsed = System.currentTimeMillis() - start;
                    offerEvent(job, JobEvent.done(null, outs, elapsed, 0, 0), 1500);
                }
            } else {
                SingleOutcome oc = runSingle(job, job.request, -1, true);
                if (oc.isError()) {
                    offerEvent(job, JobEvent.error(oc.status, oc.code, oc.message, -1), 1500);
                } else {
                    long elapsed = System.currentTimeMillis() - start;
                    offerEvent(job, JobEvent.done(oc.text, null, elapsed, oc.promptTokens, oc.completionTokens), 1500);
                }
            }
        } finally {
            active = null;
            scheduler.setLanBusy(false);
            job.finished = true;
            completedRequests.incrementAndGet();
        }
    }

    private TranslateRequest copySingle(TranslateRequest base, String text) {
        TranslateRequest r = new TranslateRequest();
        r.text = text;
        r.source = base.source;
        r.target = base.target;
        r.style = base.style;
        r.glossary = base.glossary;
        return r;
    }

    private SingleOutcome runSingle(JobHandle job, TranslateRequest req, int index, boolean emitDeltas) {
        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicBoolean terminal = new AtomicBoolean(false);
        final StringBuilder full = new StringBuilder();
        final SingleOutcome[] result = new SingleOutcome[1];
        final int[] tokens = new int[2];
        final Job[] handleRef = new Job[1];

        Events ev = new Events() {
            @Override
            public void delta(String text) {
                if (text == null || text.isEmpty() || job.cancelRequested) return;
                full.append(text);
                if (emitDeltas) {
                    if (!offerEvent(job, JobEvent.delta(text), 0)) {
                        // 订阅队列满（慢客户端）：取消任务，由看门狗断开连接
                        job.cancelRequested = true;
                        Job bj = job.backendJob;
                        if (bj != null) {
                            try {
                                bj.cancel();
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                }
            }

            @Override
            public void done(String text, int promptTokens, int completionTokens) {
                if (!terminal.compareAndSet(false, true)) return;
                tokens[0] = promptTokens;
                tokens[1] = completionTokens;
                result[0] = SingleOutcome.ok(text == null ? full.toString() : text);
                latch.countDown();
            }

            @Override
            public void error(String code, String message) {
                if (!terminal.compareAndSet(false, true)) return;
                String c = code == null || code.isEmpty() ? "upstream_error" : code;
                int st = "timeout".equals(c) ? 504 : ("engine_not_ready".equals(c) ? 503 : 502);
                result[0] = SingleOutcome.err(st, c, message);
                latch.countDown();
            }
        };

        long start = System.currentTimeMillis();
        try {
            Job jb = backend.start(req, ev);
            handleRef[0] = jb;
            job.backendJob = jb;
        } catch (Throwable t) {
            return SingleOutcome.err(502, "upstream_error", String.valueOf(t));
        }

        long localBusySince = 0;
        try {
            while (!latch.await(40, TimeUnit.MILLISECONDS)) {
                long now = System.currentTimeMillis();
                if (job.cancelRequested || !running) {
                    cancelHandle(handleRef);
                    SingleOutcome o = result[0];
                    if (o != null) return withIndex(o, index, tokens);
                    return SingleOutcome.err(503, "cancelled", "请求已取消");
                }
                if (scheduler.isLocalBusy()) {
                    if (full.length() == 0) {
                        cancelHandle(handleRef);
                        if (terminal.compareAndSet(false, true)) {
                            return SingleOutcome.err(503, "preempted_by_local", "本机正在翻译，请稍后重试");
                        }
                    } else {
                        if (localBusySince == 0) {
                            localBusySince = now;
                        } else if (now - localBusySince > 5000) {
                            cancelHandle(handleRef);
                            if (terminal.compareAndSet(false, true)) {
                                return SingleOutcome.err(503, "preempted_by_local", "本机正在翻译，请稍后重试");
                            }
                        }
                    }
                } else {
                    localBusySince = 0;
                }
                if (now - start > job.timeoutMs) {
                    cancelHandle(handleRef);
                    if (terminal.compareAndSet(false, true)) {
                        return SingleOutcome.err(504, "timeout", "生成超时");
                    }
                }
                if (!backend.isReady()) {
                    cancelHandle(handleRef);
                    if (terminal.compareAndSet(false, true)) {
                        return SingleOutcome.err(503, "engine_not_ready", "翻译引擎未就绪");
                    }
                }
            }
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            cancelHandle(handleRef);
            return SingleOutcome.err(503, "cancelled", "请求已取消");
        }

        SingleOutcome o = result[0];
        if (o == null) o = SingleOutcome.err(502, "upstream_error", "未获得翻译结果");
        return withIndex(o, index, tokens);
    }

    private SingleOutcome withIndex(SingleOutcome o, int index, int[] tokens) {
        o.index = index;
        o.promptTokens = tokens[0];
        o.completionTokens = tokens[1];
        return o;
    }

    private void cancelHandle(Job[] ref) {
        if (ref[0] != null) {
            try {
                ref[0].cancel();
            } catch (Throwable ignored) {
            }
            ref[0] = null;
        }
    }

    private boolean offerEvent(JobHandle job, JobEvent ev, long timeoutMs) {
        try {
            if (timeoutMs <= 0) return job.events.offer(ev);
            return job.events.offer(ev, timeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
