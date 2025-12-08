# Makefile for jni-rs issue #701 deadlock reproducer

.PHONY: all lib java run run-debug clean

# Default target: build everything
all: lib java

# Build the Rust native library
lib:
	cd mylib && cargo build

# Compile Java code
java: DeadlockRepro.class

DeadlockRepro.class: DeadlockRepro.java
	javac DeadlockRepro.java

# Run the reproducer (basic)
run: all
	java -Djava.library.path=mylib/target/debug DeadlockRepro

# Run with diagnostic JVM flags for Windows (use this to debug the deadlock)
# Note: On Windows cmd.exe, use ^ for line continuation instead of \
run-debug: all
	java -Djava.library.path=mylib/target/debug \
		-XX:+UnlockDiagnosticVMOptions \
		-XX:+SafepointTimeout \
		-XX:SafepointTimeoutDelay=5000 \
		-Xlog:safepoint=debug \
		DeadlockRepro

# Run with custom parameters
# Example: make run-custom NATIVE_SPAWNERS=8 JAVA_SPAWNERS=8 NATIVE_THREADS=20
run-custom: all
	java -Djava.library.path=mylib/target/debug \
		-DnativeSpawners=$(NATIVE_SPAWNERS) \
		-DjavaSpawners=$(JAVA_SPAWNERS) \
		-DnativeThreads=$(NATIVE_THREADS) \
		-XX:+UnlockDiagnosticVMOptions \
		-XX:+SafepointTimeout \
		-XX:SafepointTimeoutDelay=5000 \
		-Xlog:safepoint=debug \
		DeadlockRepro

# Clean build artifacts
clean:
	rm -f *.class
	cd mylib && cargo clean
