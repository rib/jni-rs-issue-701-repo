# jni-rs Issue #701 Deadlock Reproducer

Minimal reproducer for [jni-rs issue #701](https://github.com/jni-rs/jni-rs/issues/701): Deadlock due to `DetachCurrentThread` on Windows.

Inspired by [apache/opendal#6869](https://github.com/apache/opendal/issues/6869).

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
make run-custom NATIVE_SPAWNERS=8 JAVA_SPAWNERS=8 NATIVE_THREADS=20
```

Or directly:
```bash
java -Djava.library.path=mylib/target/debug \
     -DnativeSpawners=8 \
     -DjavaSpawners=8 \
     -DnativeThreads=20 \
     DeadlockRepro
```

## Configuration

| Parameter | Default | Description |
|-----------|---------|-------------|
| `nativeSpawners` | 4 | Number of threads continuously spawning native threads |
| `javaSpawners` | 4 | Number of threads continuously spawning Java threads |
| `nativeThreads` | 10 | Native threads spawned per batch |

## JVM Diagnostic Flags

- `-XX:+UnlockDiagnosticVMOptions`: Required to use diagnostic flags
- `-XX:+SafepointTimeout`: Enable safepoint timeout detection
- `-XX:SafepointTimeoutDelay=5000`: Timeout after 5 seconds (default is 60s)
- `-Xlog:safepoint=debug`: Log safepoint activity for debugging

## Expected Behavior

- **If deadlock occurs**: The program will hang and stop printing status messages. JVM logs will show safepoint timeout warnings.
- **If no deadlock**: The program continues printing status messages indefinitely.

The deadlock is timing-dependent. The program runs until the deadlock occurs or you terminate it.

## How It Works

1. Multiple "native spawner" threads continuously call `spawnNativeThreads()`
2. The Rust code spawns native threads that attach to the JVM and immediately terminate
3. On termination, the TLS destructor calls `DetachCurrentThread` while holding the Windows Loader Lock
4. Simultaneously, "Java spawner" threads continuously create new Java threads
5. The main thread continuously calls `System.gc()` to force safepoints
6. Under the right timing conditions, a native thread gets stuck at a safepoint while holding the Loader Lock, and a new Java thread blocks trying to acquire it → deadlock
