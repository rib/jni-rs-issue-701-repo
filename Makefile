# Makefile for jni-rs issue #701 deadlock reproducer

.PHONY: all lib java run clean

# Default target: build everything
all: lib java

# Build the Rust native library
lib:
	cd mylib && cargo build

# Compile Java code
java: DeadlockRepro.class

DeadlockRepro.class: DeadlockRepro.java
	javac DeadlockRepro.java

# Run the reproducer with safepoint diagnostics
run: all
	java -Djava.library.path=mylib/target/debug -XX:+UnlockDiagnosticVMOptions -XX:+SafepointTimeout -XX:SafepointTimeoutDelay=5000 -Xlog:safepoint=debug:stdout DeadlockRepro

# Clean build artifacts
clean:
	rm -f *.class
	cd mylib && cargo clean
