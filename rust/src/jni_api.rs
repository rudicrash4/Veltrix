//! JNI surface of id.veltrix.app.core.NativeCore. Handles are registry ids, never pointers.
use crate::{hid, proto, queue::Queue, util};
use jni::objects::{JByteArray, JClass, JIntArray, JObjectArray, JString};
use jni::sys::{jboolean, jbyteArray, jfloat, jfloatArray, jint, jintArray, jlong, jobjectArray, jstring};
use jni::JNIEnv;
use sha2::{Digest, Sha256};
use std::collections::HashMap;
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::ptr::null_mut;
use std::sync::atomic::{AtomicI64, Ordering};
use std::sync::{Arc, LazyLock, Mutex};
use std::time::Duration;

enum Obj {
    Decoder(Mutex<proto::Decoder>),
    Queue(Queue),
    Hash(Mutex<Sha256>),
}

static OBJECTS: LazyLock<Mutex<HashMap<i64, Arc<Obj>>>> = LazyLock::new(Default::default);
static NEXT: AtomicI64 = AtomicI64::new(1);

fn put(o: Obj) -> jlong {
    let id = NEXT.fetch_add(1, Ordering::Relaxed);
    OBJECTS.lock().unwrap().insert(id, Arc::new(o));
    id
}
fn get(h: jlong) -> Result<Arc<Obj>, String> {
    OBJECTS.lock().unwrap().get(&h).cloned().ok_or_else(|| "closed handle".into())
}
fn remove(h: jlong) -> Option<Arc<Obj>> {
    OBJECTS.lock().unwrap().remove(&h)
}

/// Turns errors and panics into Java exceptions.
fn guard<'l, T>(env: &mut JNIEnv<'l>, fallback: T, f: impl FnOnce(&mut JNIEnv<'l>) -> Result<T, String>) -> T {
    match catch_unwind(AssertUnwindSafe(|| f(env))) {
        Ok(Ok(v)) => v,
        Ok(Err(m)) => {
            if !env.exception_check().unwrap_or(true) {
                let _ = env.throw_new("java/lang/IllegalArgumentException", m);
            }
            fallback
        }
        Err(_) => {
            let _ = env.throw_new("java/lang/IllegalStateException", "native failure");
            fallback
        }
    }
}

fn s<E: ToString>(e: E) -> String {
    e.to_string()
}
fn bytes(env: &mut JNIEnv, a: &JByteArray) -> Result<Vec<u8>, String> {
    env.convert_byte_array(a).map_err(s)
}
fn out(env: &mut JNIEnv, b: &[u8]) -> Result<jbyteArray, String> {
    Ok(env.byte_array_from_slice(b).map_err(s)?.into_raw())
}
fn range(len: usize, offset: jint, n: jint) -> Result<std::ops::Range<usize>, String> {
    let (o, n) = (usize::try_from(offset).map_err(s)?, usize::try_from(n).map_err(s)?);
    if o.checked_add(n).is_none_or(|end| end > len) {
        return Err("range out of bounds".into());
    }
    Ok(o..o + n)
}

macro_rules! export {
    ($name:ident, $env:ident, $fallback:expr, ($($a:ident: $t:ty),*) -> $ret:ty $body:block) => {
        #[no_mangle]
        pub extern "system" fn $name<'l>(mut env: JNIEnv<'l>, _c: JClass<'l>, $($a: $t),*) -> $ret {
            guard(&mut env, $fallback, |$env| $body)
        }
    };
}

export!(Java_id_veltrix_app_core_NativeCore_hidDescriptor, env, null_mut(), () -> jbyteArray {
    out(env, hid::DESCRIPTOR)
});

export!(Java_id_veltrix_app_core_NativeCore_keyboardReport, env, null_mut(), (modifiers: jint, usages: JIntArray<'l>) -> jbyteArray {
    let n = env.get_array_length(&usages).map_err(s)?.clamp(0, 6) as usize;
    let mut raw = [0i32; 6];
    env.get_int_array_region(&usages, 0, &mut raw[..n]).map_err(s)?;
    let keys: Vec<u8> = raw[..n].iter().map(|v| *v as u8).collect();
    out(env, &hid::keyboard(modifiers as u8, &keys))
});

export!(Java_id_veltrix_app_core_NativeCore_mouseReport, env, null_mut(), (buttons: jint, dx: jint, dy: jint, wheel: jint, pan: jint) -> jbyteArray {
    out(env, &hid::mouse(buttons as u8, dx, dy, wheel, pan))
});

export!(Java_id_veltrix_app_core_NativeCore_consumerReport, env, null_mut(), (usage: jint) -> jbyteArray {
    out(env, &hid::consumer(usage.clamp(0, 0xFFFF) as u16))
});

export!(Java_id_veltrix_app_core_NativeCore_textToHid, env, null_mut(), (text: JString<'l>) -> jintArray {
    let t: String = env.get_string(&text).map_err(s)?.into();
    let codes: Vec<i32> = t.chars().map(|c| hid::char_to_hid(c).map_or(-1, i32::from)).collect();
    let a = env.new_int_array(codes.len() as i32).map_err(s)?;
    env.set_int_array_region(&a, 0, &codes).map_err(s)?;
    Ok(a.into_raw())
});

export!(Java_id_veltrix_app_core_NativeCore_encodeFrame, env, null_mut(), (kind: jint, seq: jint, payload: JByteArray<'l>) -> jbyteArray {
    let p = bytes(env, &payload)?;
    let f = proto::encode(u8::try_from(kind).map_err(s)?, seq as u32, &p)?;
    out(env, &f)
});

export!(Java_id_veltrix_app_core_NativeCore_decoderNew, _env, 0, (max: jint) -> jlong {
    Ok(put(Obj::Decoder(Mutex::new(proto::Decoder::new(max.max(0) as usize)))))
});

export!(Java_id_veltrix_app_core_NativeCore_decoderPush, env, null_mut(), (h: jlong, data: JByteArray<'l>, length: jint) -> jobjectArray {
    let all = bytes(env, &data)?;
    let r = range(all.len(), 0, length)?;
    let o = get(h)?;
    let Obj::Decoder(d) = &*o else { return Err("not a decoder".into()) };
    let frames = d.lock().unwrap().push(&all[r])?;
    let class = env.find_class("[B").map_err(s)?;
    let array: JObjectArray = env.new_object_array(frames.len() as i32, class, JByteArray::default()).map_err(s)?;
    for (i, f) in frames.iter().enumerate() {
        let item = env.byte_array_from_slice(f).map_err(s)?;
        env.set_object_array_element(&array, i as i32, &item).map_err(s)?;
        env.delete_local_ref(item).map_err(s)?;
    }
    Ok(array.into_raw())
});

export!(Java_id_veltrix_app_core_NativeCore_decoderFree, _env, (), (h: jlong) -> () {
    remove(h);
    Ok(())
});

export!(Java_id_veltrix_app_core_NativeCore_queueNew, _env, 0, (cap: jint) -> jlong {
    Ok(put(Obj::Queue(Queue::new(cap.max(1) as usize))))
});

export!(Java_id_veltrix_app_core_NativeCore_queuePush, env, 0, (h: jlong, priority: jint, frame: JByteArray<'l>) -> jboolean {
    let f = bytes(env, &frame)?;
    Ok(match get(h).ok().as_deref() {
        Some(Obj::Queue(q)) => q.push(priority.max(0) as usize, f) as jboolean,
        _ => 0,
    })
});

export!(Java_id_veltrix_app_core_NativeCore_queuePop, env, null_mut(), (h: jlong, timeout_ms: jint) -> jbyteArray {
    // The registry lock is released before blocking.
    let item = match get(h).ok().as_deref() {
        Some(Obj::Queue(q)) => q.pop(Duration::from_millis(timeout_ms.max(0) as u64)),
        _ => None,
    };
    match item {
        Some(f) => out(env, &f),
        None => Ok(null_mut()),
    }
});

export!(Java_id_veltrix_app_core_NativeCore_queueClose, _env, (), (h: jlong) -> () {
    if let Some(Obj::Queue(q)) = get(h).ok().as_deref() {
        q.close();
    }
    Ok(())
});

export!(Java_id_veltrix_app_core_NativeCore_queueFree, _env, (), (h: jlong) -> () {
    if let Some(Obj::Queue(q)) = remove(h).as_deref() {
        q.close();
    }
    Ok(())
});

export!(Java_id_veltrix_app_core_NativeCore_hashNew, _env, 0, () -> jlong {
    Ok(put(Obj::Hash(Mutex::new(Sha256::new()))))
});

export!(Java_id_veltrix_app_core_NativeCore_hashUpdate, env, (), (h: jlong, data: JByteArray<'l>, offset: jint, length: jint) -> () {
    let all = bytes(env, &data)?;
    let r = range(all.len(), offset, length)?;
    let o = get(h)?;
    let Obj::Hash(sha) = &*o else { return Err("not a hash".into()) };
    sha.lock().unwrap().update(&all[r]);
    Ok(())
});

export!(Java_id_veltrix_app_core_NativeCore_hashFinish, env, null_mut(), (h: jlong) -> jbyteArray {
    let o = remove(h).ok_or("closed handle")?;
    let Obj::Hash(sha) = &*o else { return Err("not a hash".into()) };
    let digest = sha.lock().unwrap().clone().finalize();
    out(env, &digest)
});

export!(Java_id_veltrix_app_core_NativeCore_hashFree, _env, (), (h: jlong) -> () {
    remove(h);
    Ok(())
});

export!(Java_id_veltrix_app_core_NativeCore_pairingCode, env, null_mut(), (t: JByteArray<'l>, c: JByteArray<'l>, sn: JByteArray<'l>, cn: JByteArray<'l>) -> jstring {
    let code = util::pairing_code(&bytes(env, &t)?, &bytes(env, &c)?, &bytes(env, &sn)?, &bytes(env, &cn)?);
    Ok(env.new_string(code).map_err(s)?.into_raw())
});

export!(Java_id_veltrix_app_core_NativeCore_mapPoint, env, null_mut(), (x: jfloat, y: jfloat, vw: jint, vh: jint, fw: jint, fh: jint) -> jfloatArray {
    let Some(p) = util::map_point(x, y, vw, vh, fw, fh) else { return Ok(null_mut()) };
    let a = env.new_float_array(2).map_err(s)?;
    env.set_float_array_region(&a, 0, &p).map_err(s)?;
    Ok(a.into_raw())
});
