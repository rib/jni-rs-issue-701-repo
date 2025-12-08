#![deny(improper_ctypes_definitions)]

use jni::objects::JClass;
use jni::sys::jint;
use jni::JNIEnv;
use std::sync::Arc;
use std::thread;

/// Spawns multiple native threads that attach to the JVM and then terminate.
/// When each thread terminates, the TLS destructor calls DetachCurrentThread.
/// On Windows, this can cause a deadlock when combined with concurrent Java
/// thread creation due to the Loader Lock + JVM safepoint interaction.
///
/// See: https://github.com/jni-rs/jni-rs/issues/701
#[no_mangle]
pub extern "system" fn Java_DeadlockRepro_spawnNativeThreads(
    env: JNIEnv,
    _class: JClass,
    count: jint,
) {
    // Get the JavaVM so we can attach threads to it
    let jvm = env.get_java_vm().expect("Failed to get JavaVM");
    // Wrap in Arc so we can share across threads (JavaVM is Send+Sync but not Clone)
    let jvm = Arc::new(jvm);

    for _ in 0..count {
        let jvm_clone = Arc::clone(&jvm);
        thread::spawn(move || {
            // Attach to JVM - this returns an AttachGuard that will call
            // DetachCurrentThread when dropped (i.e., when thread terminates)
            let _guard = jvm_clone
                .attach_current_thread()
                .expect("Failed to attach thread");

            // Minimal work - the important part is the attach/detach cycle.
            // When this thread terminates, the AttachGuard is dropped,
            // which calls DetachCurrentThread.
            //
            // On Windows, this happens in the TLS destructor while
            // holding the Loader Lock. If a JVM safepoint occurs and
            // another thread is creating a Java thread, deadlock can occur.
        });
    }
}
