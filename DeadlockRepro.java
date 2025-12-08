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
 * See: https://github.com/jni-rs/jni-rs/issues/701
 */
public class DeadlockRepro {
    // Native method that spawns threads which attach to JVM then terminate
    private static native void spawnNativeThreads(int count);

    static {
        System.loadLibrary("mylib");
    }

    public static void main(String[] args) throws Exception {
        int iterations = Integer.getInteger("iterations", 1000);
        int nativeThreadsPerIteration = Integer.getInteger("nativeThreads", 10);
        int javaThreadsPerIteration = Integer.getInteger("javaThreads", 5);

        System.out.println("Starting deadlock reproducer for jni-rs issue #701");
        System.out.println("Iterations: " + iterations);
        System.out.println("Native threads per iteration: " + nativeThreadsPerIteration);
        System.out.println("Java threads per iteration: " + javaThreadsPerIteration);
        System.out.println();
        System.out.println("If the program hangs, the deadlock has been reproduced.");
        System.out.println("Look for safepoint timeout warnings in the JVM logs.");
        System.out.println();

        // Start a thread that continuously triggers GC to force safepoints.
        // Safepoints are critical to reproducing the deadlock - the detaching
        // thread gets stuck waiting for a safepoint while holding the Loader Lock.
        Thread gcThread = new Thread(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                System.gc();
                try {
                    Thread.sleep(1);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }, "GC-Trigger-Thread");
        gcThread.setDaemon(true);
        gcThread.start();

        for (int i = 0; i < iterations; i++) {
            // Spawn native threads that will attach to JVM and then terminate.
            // When they terminate, TLS destructor calls DetachCurrentThread.
            spawnNativeThreads(nativeThreadsPerIteration);

            // Concurrently spawn Java threads to trigger the race condition.
            // Creating Java threads requires acquiring locks that can conflict
            // with the Loader Lock held during TLS destruction.
            for (int j = 0; j < javaThreadsPerIteration; j++) {
                new Thread(() -> {
                    // Minimal work - just need thread creation to occur
                    try {
                        Thread.sleep(1);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }).start();
            }

            if (i % 100 == 0) {
                System.out.println("Iteration " + i + " completed");
            }
        }

        // If we get here, the deadlock didn't occur in this run
        System.out.println();
        System.out.println("Completed " + iterations + " iterations without deadlock.");
        System.out.println("The deadlock is timing-dependent. Try running again or increasing iterations.");
    }
}
