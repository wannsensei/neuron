mod math;
mod rag;
mod redactor;
mod stream;

use jni::objects::{JClass, JFloatArray, JString};
use jni::sys::{jboolean, jfloat, jint, jstring};
use jni::JNIEnv;
use std::panic::{catch_unwind, AssertUnwindSafe};

const VERSION_STR: &str = "neuron_core 0.2.0 (rust)";

fn to_jstring(env: &mut JNIEnv, value: &str) -> jstring {
    env.new_string(value)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_example_integrations_rust_NeuronRustBridge_nativeVersion(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    catch_unwind(AssertUnwindSafe(|| to_jstring(&mut env, VERSION_STR)))
        .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_example_integrations_rust_NeuronRustBridge_nativeCosineSimilarity(
    env: JNIEnv,
    _class: JClass,
    a: JFloatArray,
    b: JFloatArray,
) -> jfloat {
    catch_unwind(AssertUnwindSafe(|| {
        let len_a = match env.get_array_length(&a) {
            Ok(n) if n > 0 => n as usize,
            _ => return 0.0,
        };
        let len_b = match env.get_array_length(&b) {
            Ok(n) if n > 0 => n as usize,
            _ => return 0.0,
        };
        if len_a != len_b {
            return 0.0;
        }
        let mut buf_a = vec![0.0_f32; len_a];
        let mut buf_b = vec![0.0_f32; len_b];
        if env.get_float_array_region(&a, 0, &mut buf_a).is_err()
            || env.get_float_array_region(&b, 0, &mut buf_b).is_err()
        {
            return 0.0;
        }
        math::cosine_similarity(&buf_a, &buf_b)
    }))
    .unwrap_or(0.0)
}

#[no_mangle]
pub extern "system" fn Java_com_example_integrations_rust_NeuronRustBridge_nativeChunkTextJson(
    mut env: JNIEnv,
    _class: JClass,
    text: JString,
    chunk_size: jint,
    overlap: jint,
) -> jstring {
    catch_unwind(AssertUnwindSafe(|| {
        let input: String = match env.get_string(&text) {
            Ok(s) => s.into(),
            Err(_) => return std::ptr::null_mut(),
        };
        let chunks = rag::chunk_text(&input, chunk_size, overlap);
        let json = rag::encode_json_string_array(&chunks);
        to_jstring(&mut env, &json)
    }))
    .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_example_integrations_rust_NeuronRustBridge_nativeRedactSecrets(
    mut env: JNIEnv,
    _class: JClass,
    input: JString,
    packed_known_secrets: JString,
) -> jstring {
    catch_unwind(AssertUnwindSafe(|| {
        let raw_input: String = match env.get_string(&input) {
            Ok(s) => s.into(),
            Err(_) => return std::ptr::null_mut(),
        };
        let packed: String = env
            .get_string(&packed_known_secrets)
            .map(|s| s.into())
            .unwrap_or_default();
        let known: Vec<&str> = packed.split('\u{0000}').filter(|s| !s.is_empty()).collect();
        let out = redactor::redact_secrets(&raw_input, &known);
        to_jstring(&mut env, &out)
    }))
    .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_example_integrations_rust_NeuronRustBridge_nativeEvaluateArithmetic(
    mut env: JNIEnv,
    _class: JClass,
    expression: JString,
) -> jstring {
    catch_unwind(AssertUnwindSafe(|| {
        let expr: String = match env.get_string(&expression) {
            Ok(s) => s.into(),
            Err(_) => return std::ptr::null_mut(),
        };
        let res_str = match math::eval_arithmetic(&expr) {
            Ok(v) => format!("OK:{v}"),
            Err(e) => format!("ERR:{e}"),
        };
        to_jstring(&mut env, &res_str)
    }))
    .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_example_integrations_rust_NeuronRustBridge_nativeCleanDocxXml(
    mut env: JNIEnv,
    _class: JClass,
    xml: JString,
) -> jstring {
    catch_unwind(AssertUnwindSafe(|| {
        let raw_xml: String = match env.get_string(&xml) {
            Ok(s) => s.into(),
            Err(_) => return std::ptr::null_mut(),
        };
        let cleaned = rag::clean_docx_xml(&raw_xml);
        to_jstring(&mut env, &cleaned)
    }))
    .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_example_integrations_rust_NeuronRustBridge_nativeEstimateTokens(
    mut env: JNIEnv,
    _class: JClass,
    text: JString,
) -> jint {
    catch_unwind(AssertUnwindSafe(|| {
        let input: String = match env.get_string(&text) {
            Ok(s) => s.into(),
            Err(_) => return -1,
        };
        stream::estimate_tokens(&input)
    }))
    .unwrap_or(-1)
}

#[no_mangle]
pub extern "system" fn Java_com_example_integrations_rust_NeuronRustBridge_nativeSplitThinkChunk(
    mut env: JNIEnv,
    _class: JClass,
    in_think: jboolean,
    carry: JString,
    chunk: JString,
) -> jstring {
    catch_unwind(AssertUnwindSafe(|| {
        let carry_str: String = env
            .get_string(&carry)
            .map(|s| s.into())
            .unwrap_or_default();
        let chunk_str: String = match env.get_string(&chunk) {
            Ok(s) => s.into(),
            Err(_) => return std::ptr::null_mut(),
        };
        let split = stream::split_think_chunk(in_think != 0, &carry_str, &chunk_str);
        let json = stream::encode_split_json(&split);
        to_jstring(&mut env, &json)
    }))
    .unwrap_or(std::ptr::null_mut())
}
