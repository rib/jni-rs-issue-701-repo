#![deny(improper_ctypes_definitions)]

use jni::errors::ThrowRuntimeExAndDefault;
use jni::objects::JClass;
use jni::sys::jint;
use jni::EnvUnowned;
use jni::vm::JavaVM;
use std::thread;

/// Spawns multiple native threads that attach to the JVM permanently and then terminate.
/// When each thread terminates, the TLS destructor calls DetachCurrentThread.
/// On Windows, this can cause a deadlock when combined with concurrent Java
/// thread creation due to the Loader Lock + JVM safepoint interaction.
///
/// See: https://github.com/jni-rs/jni-rs/issues/701
#[no_mangle]
pub extern "system" fn Java_DeadlockRepro_spawnNativeThreads<'local>(
    mut unowned_env: EnvUnowned<'local>,
    _class: JClass<'local>,
    count: jint,
) {
    unowned_env.with_env_no_catch(|_env| -> jni::errors::Result<()> {
        let mut handles = vec![];
        for _ in 0..count {
            let handle = thread::spawn(move || {
                // Attach permanently - the thread stays attached until it terminates. Unlike
                // attach_current_thread_for_scope() which detaches after the closure runs, this
                // registers a TLS destructor that will call DetachCurrentThread when the thread exits.
                let vm = JavaVM::singleton().unwrap();
                //vm.attach_current_thread_for_scope(|env| -> jni::errors::Result<()> {
                vm.attach_current_thread(|_env| -> jni::errors::Result<()> {
                    // Do nothing
                    Ok(())
                }).expect("Failed to attach thread");

                // Thread terminates immediately after attaching.
                // On Windows, the TLS destructor runs while holding the Loader Lock.
                // If a JVM safepoint occurs and another thread is creating a Java
                // thread, deadlock can occur.
            });
            handles.push(handle);
        }

        for handle in handles {
            match handle.join() {
                Ok(_) => {  }
                Err(e) => {
                    eprintln!("Thread panicked: {:?}", e);
                }
            }
        }

        Ok(())
    }).resolve::<ThrowRuntimeExAndDefault>()
}
