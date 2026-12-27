//! The native side of `io.github.rafaelvons.riff.data.Core`.
//!
//! JSON travels as UTF-8 bytes. Every answer is `{"ok": …}` or `{"error": "…"}`: nothing here
//! throws, and a panic becomes an error too, because it may not cross into Java.

mod calls;

use calls::{Args, Host};
use jni::objects::{GlobalRef, JByteArray, JByteBuffer, JClass, JFloatArray, JObject, JString, JValue};
use jni::sys::{jboolean, jbyteArray, jfloat, jint, jlong};
use jni::{JNIEnv, JavaVM};
use serde_json::{json, Value};
use sigil_core::equalizer::{Equalizer, Settings};
use sigil_core::http::{Http, Request, Response};
use sigil_core::library::Library;
use sigil_core::models::{Source, Track};
use sigil_core::{Error, Result};
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::sync::{Mutex, PoisonError};

/// The app's `Core.Host`, usable from any thread.
struct JavaHost {
    vm: JavaVM,
    host: GlobalRef,
}

fn java(e: jni::errors::Error) -> Error {
    Error(e.to_string())
}

impl JavaHost {
    fn with_env<T>(&self, f: impl FnOnce(&mut JNIEnv) -> jni::errors::Result<T>) -> Result<T> {
        let mut env = self.vm.attach_current_thread().map_err(java)?;
        // The frame frees the Java objects made here even when this thread stays attached.
        let result = env.with_local_frame(16, |env| f(env));
        if result.is_err() {
            let _ = env.exception_clear();
        }
        result.map_err(java)
    }

    /// Calls a method that takes and returns JSON bytes.
    fn ask(&self, method: &str, request: &Value) -> Result<Value> {
        let answer = self.with_env(|env| {
            let bytes = env.byte_array_from_slice(request.to_string().as_bytes())?;
            let answer = env.call_method(&self.host, method, "([B)[B", &[JValue::Object(&bytes)])?.l()?;
            env.convert_byte_array(JByteArray::from(answer))
        })?;
        let mut answer: Value = serde_json::from_slice(&answer).map_err(|e| Error(e.to_string()))?;
        match answer["error"].as_str() {
            Some(message) => Err(Error::new(message)),
            None => Ok(answer["ok"].take()),
        }
    }
}

impl Http for JavaHost {
    fn send(&self, request: &Request) -> Result<Response> {
        let answer = self.ask("http", &json!(request))?;
        serde_json::from_value(answer).map_err(|e| Error(e.to_string()))
    }
}

impl Host for JavaHost {
    fn search(&self, query: &str, source: Source) -> Result<Vec<Track>> {
        let answer = self.ask("search", &json!({ "query": query, "source": source }))?;
        serde_json::from_value(answer).map_err(|e| Error(e.to_string()))
    }

    fn progress(&self, done: usize, total: usize) {
        let _ = self.with_env(|env| {
            env.call_method(&self.host, "progress", "(II)V", &[(done as jint).into(), (total as jint).into()]).map(drop)
        });
    }
}

/// Reads the arguments, runs `f` and packs its answer.
fn answer<'l>(
    env: &mut JNIEnv<'l>,
    name: &JString,
    args: &JByteArray,
    f: impl FnOnce(&mut JNIEnv<'l>, &str, Args) -> Result<String>,
) -> jbyteArray {
    let result = catch_unwind(AssertUnwindSafe(|| {
        let name: String = env.get_string(name).map_err(java)?.into();
        let args = env.convert_byte_array(args).map_err(java)?;
        let args = serde_json::from_slice(&args).map_err(|e| Error(format!("Bad arguments for {name}: {e}")))?;
        f(env, &name, args)
    }));
    let packed = match result {
        Ok(Ok(json)) => format!("{{\"ok\":{json}}}"),
        Ok(Err(e)) => json!({ "error": e.0 }).to_string(),
        Err(_) => json!({ "error": "Something went wrong inside Sigil." }).to_string(),
    };
    // Null only when Java is out of memory, which it then reports itself.
    env.byte_array_from_slice(packed.as_bytes()).map_or(std::ptr::null_mut(), |a| a.into_raw())
}

#[no_mangle]
pub extern "system" fn Java_io_github_rafaelvons_riff_data_Core_call<'l>(
    mut env: JNIEnv<'l>, _: JClass<'l>, name: JString<'l>, args: JByteArray<'l>, host: JObject<'l>,
) -> jbyteArray {
    answer(&mut env, &name, &args, |env, name, args| {
        let host = if host.is_null() {
            None
        } else {
            Some(JavaHost {
                vm: env.get_java_vm().map_err(java)?,
                host: env.new_global_ref(&host).map_err(java)?,
            })
        };
        calls::call(name, args, host.as_ref().map(|h| h as &dyn Host))
    })
}

/// Opens the library. It stays open for as long as the app runs.
#[no_mangle]
pub extern "system" fn Java_io_github_rafaelvons_riff_data_Core_libraryOpen<'l>(
    mut env: JNIEnv<'l>, _: JClass<'l>, file: JString<'l>,
) -> jlong {
    catch_unwind(AssertUnwindSafe(|| {
        let Ok(file) = env.get_string(&file) else { return 0 };
        Box::into_raw(Box::new(Mutex::new(Library::open(String::from(file))))) as jlong
    }))
    .unwrap_or(0)
}

/// # Safety
/// `library` must come from `libraryOpen`.
#[no_mangle]
pub unsafe extern "system" fn Java_io_github_rafaelvons_riff_data_Core_libraryCall<'l>(
    mut env: JNIEnv<'l>, _: JClass<'l>, library: jlong, name: JString<'l>, args: JByteArray<'l>,
) -> jbyteArray {
    answer(&mut env, &name, &args, |_, name, args| {
        // SAFETY: libraries are never freed, so any handle from libraryOpen stays valid.
        let library = unsafe { (library as *const Mutex<Library>).as_ref() }
            .ok_or_else(|| Error::new("The library isn't open."))?;
        calls::library(&mut library.lock().unwrap_or_else(PoisonError::into_inner), name, args)
    })
}

// ── equalizer: used by the audio thread alone, one handle per player ──

#[no_mangle]
pub extern "system" fn Java_io_github_rafaelvons_riff_data_Core_equalizerNew(_: JNIEnv, _: JClass) -> jlong {
    Box::into_raw(Box::new(Equalizer::new(44_100, 2))) as jlong
}

/// # Safety
/// `eq` must come from `equalizerNew` and not be freed yet. The same goes for the ones below.
#[no_mangle]
pub unsafe extern "system" fn Java_io_github_rafaelvons_riff_data_Core_equalizerFree(_: JNIEnv, _: JClass, eq: jlong) {
    if eq != 0 {
        drop(unsafe { Box::from_raw(eq as *mut Equalizer) });
    }
}

/// # Safety
/// See `equalizerFree`.
#[no_mangle]
pub unsafe extern "system" fn Java_io_github_rafaelvons_riff_data_Core_equalizerConfigure(
    _: JNIEnv, _: JClass, eq: jlong, sample_rate: jint, channels: jint,
) {
    let Some(eq) = (unsafe { (eq as *mut Equalizer).as_mut() }) else { return };
    if sample_rate > 0 && channels > 0 {
        eq.configure(sample_rate as u32, channels as usize);
    }
}

/// # Safety
/// See `equalizerFree`.
#[no_mangle]
pub unsafe extern "system" fn Java_io_github_rafaelvons_riff_data_Core_equalizerSet<'l>(
    env: JNIEnv<'l>, _: JClass<'l>, eq: jlong,
    enabled: jboolean, gains: JFloatArray<'l>, preamp_db: jfloat, normalize: jboolean,
) {
    let Some(eq) = (unsafe { (eq as *mut Equalizer).as_mut() }) else { return };
    let mut settings = Settings { enabled: enabled != 0, preamp_db, normalize: normalize != 0, ..Default::default() };
    if env.get_float_array_region(&gains, 0, &mut settings.gains).is_err() {
        let _ = env.exception_clear(); // not ten bands: leave them flat
    }
    eq.set(settings);
}

/// Changes the first `bytes` bytes of a direct buffer of 16-bit samples in place.
///
/// # Safety
/// See `equalizerFree`. Nothing else may use the buffer meanwhile.
#[no_mangle]
pub unsafe extern "system" fn Java_io_github_rafaelvons_riff_data_Core_equalizerProcess<'l>(
    env: JNIEnv<'l>, _: JClass<'l>, eq: jlong, buffer: JByteBuffer<'l>, bytes: jint,
) {
    let Some(eq) = (unsafe { (eq as *mut Equalizer).as_mut() }) else { return };
    let (Ok(start), Ok(size)) = (env.get_direct_buffer_address(&buffer), env.get_direct_buffer_capacity(&buffer)) else {
        return;
    };
    let samples = size.min(bytes.max(0) as usize) / 2;
    if start.cast::<i16>().is_aligned() {
        // SAFETY: inside the buffer, aligned, and any bits are a valid i16.
        eq.process(unsafe { std::slice::from_raw_parts_mut(start.cast(), samples) });
    }
}
