# jni-rs Issue #701 Deadlock Reproducer

Minimal reproducer for [jni-rs issue #701](https://github.com/jni-rs/jni-rs/issues/701): Deadlock due to `DetachCurrentThread` on Windows.

Inspired by [apache/opendal#6869](https://github.com/apache/opendal/issues/6869).

## The Problem

On Windows, a deadlock can occur when:

1. A native thread attached to the JVM terminates
2. Windows invokes the TLS destructor while holding the **Loader Lock**
3. jni-rs calls `DetachCurrentThread`, which may block at a JVM safepoint
4. A new Java thread needs the Loader Lock to initialize → **Deadlock**

## Prerequisites

- Rust toolchain
- Java JDK
- Make

## Usage

```bash
make run
```

If the program hangs, the deadlock has been reproduced.
