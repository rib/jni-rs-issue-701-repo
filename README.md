# jni-rs Issue #701 Deadlock Reproducer

Minimal reproducer for [jni-rs issue #701](https://github.com/jni-rs/jni-rs/issues/701): Deadlock due to `DetachCurrentThread` on Windows.

## The Problem

On Windows, a deadlock can occur when:

1. A native thread attached to the JVM terminates
2. Windows kernel invokes the TLS (thread-local storage) destructor while holding the **Loader Lock**
3. jni-rs's `InternalAttachGuard` calls `DetachCurrentThread`, triggering a Native→VM state transition
4. Concurrently, another thread creates a new Java thread
5. The detaching thread gets trapped at a JVM safepoint while still holding the loader lock
6. The new Java thread cannot proceed because it needs the loader lock (blocked by the safepoint-trapped thread)
7. **Deadlock**: The JVM waits for all threads to reach safepoint, but one thread holds a lock another needs

## Prerequisites

- Rust toolchain (cargo)
- Java JDK (javac, java)
- Make (or run commands manually)

## Building

```bash
make all
```

Or manually:
```bash
cd mylib && cargo build
cd ..
javac DeadlockRepro.java
```

## Running

### Basic run:
```bash
make run
```

### With diagnostic JVM flags (recommended for debugging):
```bash
make run-debug
```

### Windows Command Prompt (with diagnostic flags):
```cmd
java -Djava.library.path=mylib/target/debug ^
     -XX:+UnlockDiagnosticVMOptions ^
     -XX:+SafepointTimeout ^
     -XX:SafepointTimeoutDelay=5000 ^
     -Xlog:safepoint=debug ^
     DeadlockRepro
```

### Custom parameters:
```bash
make run-custom ITERATIONS=5000 NATIVE_THREADS=20 JAVA_THREADS=10
```

Or directly:
```bash
java -Djava.library.path=mylib/target/debug \
     -Diterations=5000 \
     -DnativeThreads=20 \
     -DjavaThreads=10 \
     DeadlockRepro
```

## JVM Diagnostic Flags

- `-XX:+UnlockDiagnosticVMOptions`: Required to use diagnostic flags
- `-XX:+SafepointTimeout`: Enable safepoint timeout detection
- `-XX:SafepointTimeoutDelay=5000`: Timeout after 5 seconds (default is 60s)
- `-Xlog:safepoint=debug`: Log safepoint activity for debugging

## Expected Behavior

- **If deadlock occurs**: The program will hang. JVM logs will show safepoint timeout warnings.
- **If no deadlock**: The program completes and prints "Completed N iterations without deadlock."

The deadlock is timing-dependent and may require multiple runs to reproduce.

## How It Works

1. `DeadlockRepro.java` calls native method `spawnNativeThreads(count)`
2. The Rust code spawns `count` native threads
3. Each native thread attaches to the JVM via `attach_current_thread()`
4. The thread does minimal work and then terminates
5. On termination, the TLS destructor calls `DetachCurrentThread`
6. Meanwhile, Java code spawns new Java threads
7. Under the right timing conditions, this triggers the deadlock
