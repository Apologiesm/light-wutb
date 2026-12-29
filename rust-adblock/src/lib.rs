use adblock::lists::{FilterSet, ParseOptions};
use adblock::request::Request;
use adblock::Engine;
use jni::objects::{JObject, JString};
use jni::sys::jboolean;
use jni::JNIEnv;
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::sync::{Mutex, MutexGuard};

/// `adblock::Engine` is `!Send`/`!Sync` (it holds single-threaded `Rc` internals),
/// but every access here is serialized behind a `Mutex`, so handing the engine
/// between JNI calls one at a time is sound.
struct SendEngine(Engine);
unsafe impl Send for SendEngine {}

static ENGINE: Mutex<Option<SendEngine>> = Mutex::new(None);

fn lock_engine() -> MutexGuard<'static, Option<SendEngine>> {
    match ENGINE.lock() {
        Ok(guard) => guard,
        // Recover the inner value if a previous call panicked while holding the lock.
        Err(poisoned) => poisoned.into_inner(),
    }
}

fn build_engine(rules_text: &str) -> Engine {
    let mut filter_set = FilterSet::new(false);
    filter_set.add_filter_list(rules_text, ParseOptions::default());
    Engine::from_filter_set(filter_set, true)
}

fn init_engine(mut env: JNIEnv, rules_jstr: JString) -> jboolean {
    let rules = match env.get_string(&rules_jstr) {
        Ok(s) => s.to_string_lossy().into_owned(),
        Err(_) => return 0,
    };

    let engine = build_engine(&rules);
    *lock_engine() = Some(SendEngine(engine));
    1
}

fn should_block(
    mut env: JNIEnv,
    url_jstr: JString,
    source_url_jstr: JString,
    request_type_jstr: JString,
) -> jboolean {
    let url = match env.get_string(&url_jstr) {
        Ok(s) => s.to_string_lossy().into_owned(),
        Err(_) => return 0,
    };
    let source_url = match env.get_string(&source_url_jstr) {
        Ok(s) => s.to_string_lossy().into_owned(),
        Err(_) => return 0,
    };
    let req_type = match env.get_string(&request_type_jstr) {
        Ok(s) => s.to_string_lossy().into_owned(),
        Err(_) => "other".to_string(),
    };

    let request = match Request::new(&url, &source_url, &req_type) {
        Ok(r) => r,
        Err(_) => return 0,
    };

    let guard = lock_engine();
    let engine = match guard.as_ref() {
        Some(e) => &e.0,
        None => return 0,
    };

    if engine.check_network_request(&request).matched {
        1
    } else {
        0
    }
}

// JNI signature: AdBlockBridge (Kotlin object) external fun nativeInit(rules: String): Boolean
// -> Java_com_lightwutb_app_AdBlockBridge_nativeInit(JNIEnv*, jobject this, jstring rules)
#[no_mangle]
pub extern "system" fn Java_com_lightwutb_app_AdBlockBridge_nativeInit(
    env: JNIEnv,
    _this: JObject,
    rules_jstr: JString,
) -> jboolean {
    // Never let a Rust panic unwind across the JNI boundary into the JVM.
    catch_unwind(AssertUnwindSafe(move || init_engine(env, rules_jstr))).unwrap_or(0)
}

// JNI signature: external fun nativeShouldBlock(url: String, sourceUrl: String, requestType: String): Boolean
// -> Java_com_lightwutb_app_AdBlockBridge_nativeShouldBlock(JNIEnv*, jobject this, jstring, jstring, jstring)
#[no_mangle]
pub extern "system" fn Java_com_lightwutb_app_AdBlockBridge_nativeShouldBlock(
    env: JNIEnv,
    _this: JObject,
    url_jstr: JString,
    source_url_jstr: JString,
    request_type_jstr: JString,
) -> jboolean {
    catch_unwind(AssertUnwindSafe(move || {
        should_block(env, url_jstr, source_url_jstr, request_type_jstr)
    }))
    .unwrap_or(0)
}
