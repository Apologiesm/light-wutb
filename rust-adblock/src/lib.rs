use adblock::lists::{FilterSet, ParseOptions};
use adblock::request::Request;
use adblock::Engine;
use jni::objects::{JClass, JString};
use jni::sys::jboolean;
use jni::JNIEnv;
use std::sync::Mutex;

/// `adblock::Engine` is `!Send`/`!Sync` (it holds single-threaded `Rc` internals),
/// but every access here is serialized behind a `Mutex`, so handing the engine
/// between JNI calls one at a time is sound.
struct SendEngine(Engine);
unsafe impl Send for SendEngine {}

static ENGINE: Mutex<Option<SendEngine>> = Mutex::new(None);

fn build_engine(rules_text: &str) -> Engine {
    let mut filter_set = FilterSet::new(false);
    filter_set.add_filter_list(rules_text, ParseOptions::default());
    Engine::from_filter_set(filter_set, true)
}

#[no_mangle]
pub extern "system" fn Java_com_lightwutb_app_AdBlockBridge_nativeInit(
    mut env: JNIEnv,
    _class: JClass,
    rules_jstr: JString,
) -> jboolean {
    let rules = match env.get_string(&rules_jstr) {
        Ok(s) => s.to_string_lossy().into_owned(),
        Err(_) => return 0,
    };

    let engine = SendEngine(build_engine(&rules));
    match ENGINE.lock() {
        Ok(mut guard) => {
            *guard = Some(engine);
            1
        }
        Err(_) => 0,
    }
}

#[no_mangle]
pub extern "system" fn Java_com_lightwutb_app_AdBlockBridge_nativeShouldBlock(
    mut env: JNIEnv,
    _class: JClass,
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

    let guard = match ENGINE.lock() {
        Ok(g) => g,
        Err(_) => return 0,
    };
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
