import java.util.concurrent.atomic.AtomicLong;

/**
 * Reproducer for jni-rs issue #701: Deadlock due to DetachCurrentThread on Windows
 *
 * This program attempts to trigger a deadlock that occurs when:
 * 1. A native thread attached to the JVM terminates
 * 2. Windows kernel invokes the TLS destructor while holding the Loader Lock
 * 3. jni-rs's InternalAttachGuard calls DetachCurrentThread
 * 4. Concurrently, another thread creates a new Java thread
 * 5. The detaching thread gets trapped at a JVM safepoint while holding the loader lock
 * 6. The new Java thread cannot acquire the loader lock -> Deadlock
 *
 * Inspired by: https://github.com/apache/opendal/issues/6869
 * See: https://github.com/jni-rs/jni-rs/issues/701
 */
public class DeadlockRepro {
    private static native void spawnNativeThreads(int count);

    static {
        System.loadLibrary("mylib");
    }

    static final AtomicLong THREAD_COUNTER = new AtomicLong();
    static final AtomicLong NATIVE_BATCH_COUNTER = new AtomicLong();

    public static void main(String[] args) {
        int nativeSpawnerThreads = Integer.getInteger("nativeSpawners", 4);
        int javaSpawnerThreads = Integer.getInteger("javaSpawners", 4);
        int nativeThreadsPerBatch = Integer.getInteger("nativeThreads", 10);

        System.out.println("Starting deadlock reproducer for jni-rs issue #701");
        System.out.println("Native spawner threads: " + nativeSpawnerThreads);
        System.out.println("Java spawner threads: " + javaSpawnerThreads);
        System.out.println("Native threads per batch: " + nativeThreadsPerBatch);
        System.out.println();
        System.out.println("If the program hangs, the deadlock has been reproduced.");
        System.out.println("Look for safepoint timeout warnings in the JVM logs.");
        System.out.println();

        // Start threads that continuously spawn native threads
        // These threads attach to JVM and then terminate, triggering TLS destructors
        startNativeSpawners(nativeSpawnerThreads, nativeThreadsPerBatch);

        // Start threads that continuously spawn Java threads
        // Creating Java threads requires the loader lock
        startJavaSpawners(javaSpawnerThreads);

        // Main loop: trigger GC continuously to force safepoints
        while (true) {
            System.err.printf("Still not blocked - java threads: %d - native batches: %d%n",
                    THREAD_COUNTER.get(), NATIVE_BATCH_COUNTER.get());
            System.gc();
        }
    }

    private static void startNativeSpawners(int count, int threadsPerBatch) {
        for (int i = 0; i < count; i++) {
            new Thread(() -> {
                while (true) {
                    spawnNativeThreads(threadsPerBatch);
                    NATIVE_BATCH_COUNTER.incrementAndGet();
                }
            }, "Native-Spawner-" + i).start();
        }
    }

    private static void startJavaSpawners(int count) {
        for (int i = 0; i < count; i++) {
            new Thread(() -> {
                while (true) {
                    new Thread(() -> {
                        THREAD_COUNTER.incrementAndGet();
                    }).start();
                }
            }, "Java-Spawner-" + i).start();
        }
    }
}
