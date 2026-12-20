//! Real Rust cdylib implementing the stable Rasta Rust FFI ABI v1.
//!
//! Every exported function has the C signature:
//! `int32_t fn(const RastaValue *args, uint32_t argc, RastaValue *out)`.
//! Status 0 is Ok, 1 is Err (out carries the payload), 2 is panic (out carries
//! a message). Text inputs are borrowed for the call; returned text is owned
//! by the caller until `rasta_ffi_release`. Handles are caller-owned until
//! `rasta_ffi_drop_handle` (exposed as `.release()` in Rasta).

use std::collections::HashMap;
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::ptr::slice_from_raw_parts_mut;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Mutex, OnceLock};

const TAG_UNIT: u32 = 0;
const TAG_INT: u32 = 1;
const TAG_FLOAT: u32 = 2;
const TAG_BOOL: u32 = 3;
const TAG_TEXT: u32 = 4;
const TAG_HANDLE: u32 = 5;

const FLAG_BORROWED: u32 = 1;
const FLAG_OWNED: u32 = 2;

const STATUS_OK: i32 = 0;
const STATUS_ERR: i32 = 1;
const STATUS_PANIC: i32 = 2;

#[repr(C)]
#[derive(Clone, Copy)]
pub struct RastaValue {
    pub tag: u32,
    pub flags: u32,
    pub payload: u64,
    pub length: u64,
}

impl RastaValue {
    fn zero() -> Self {
        RastaValue {
            tag: TAG_UNIT,
            flags: 0,
            payload: 0,
            length: 0,
        }
    }

    fn int(value: i64) -> Self {
        RastaValue {
            tag: TAG_INT,
            flags: 0,
            payload: value as u64,
            length: 0,
        }
    }

    fn float(value: f64) -> Self {
        RastaValue {
            tag: TAG_FLOAT,
            flags: 0,
            payload: value.to_bits(),
            length: 0,
        }
    }

    fn bool(value: bool) -> Self {
        RastaValue {
            tag: TAG_BOOL,
            flags: 0,
            payload: u64::from(value),
            length: 0,
        }
    }

    fn text(text: String) -> Self {
        let boxed: Box<[u8]> = text.into_bytes().into_boxed_slice();
        let length = boxed.len() as u64;
        let pointer = Box::into_raw(boxed) as *mut u8 as u64;
        RastaValue {
            tag: TAG_TEXT,
            flags: FLAG_OWNED,
            payload: pointer,
            length,
        }
    }

    fn handle(id: u64) -> Self {
        RastaValue {
            tag: TAG_HANDLE,
            flags: 0,
            payload: id,
            length: 0,
        }
    }
}

enum Output {
    Unit,
    Int(i64),
    Float(f64),
    Bool(bool),
    Text(String),
    Handle(u64),
}

impl Output {
    fn into_value(self) -> RastaValue {
        match self {
            Output::Unit => RastaValue::zero(),
            Output::Int(value) => RastaValue::int(value),
            Output::Float(value) => RastaValue::float(value),
            Output::Bool(value) => RastaValue::bool(value),
            Output::Text(value) => RastaValue::text(value),
            Output::Handle(id) => RastaValue::handle(id),
        }
    }
}

fn write_out(out: *mut RastaValue, value: RastaValue) {
    if !out.is_null() {
        // SAFETY: caller provides a writable out slot for the duration of the call.
        unsafe {
            out.write(value);
        }
    }
}

fn ffi_call<F>(out: *mut RastaValue, body: F) -> i32
where
    F: FnOnce() -> Result<Output, String>,
{
    match catch_unwind(AssertUnwindSafe(body)) {
        Ok(Ok(value)) => {
            write_out(out, value.into_value());
            STATUS_OK
        }
        Ok(Err(message)) => {
            write_out(out, RastaValue::text(message));
            STATUS_ERR
        }
        Err(payload) => {
            write_out(out, RastaValue::text(panic_text(payload)));
            STATUS_PANIC
        }
    }
}

fn panic_text(payload: Box<dyn std::any::Any + Send>) -> String {
    if let Some(message) = payload.downcast_ref::<&str>() {
        (*message).to_string()
    } else if let Some(message) = payload.downcast_ref::<String>() {
        message.clone()
    } else {
        "rust panic".to_string()
    }
}

// SAFETY: args/argc follow the ABI contract and are valid for this call.
unsafe fn args_slice<'a>(args: *const RastaValue, argc: u32) -> &'a [RastaValue] {
    if args.is_null() || argc == 0 {
        &[]
    } else {
        std::slice::from_raw_parts(args, argc as usize)
    }
}

fn read_i64(value: Option<&RastaValue>, name: &str) -> Result<i64, String> {
    let value = value.ok_or_else(|| format!("missing argument {name}"))?;
    if value.tag != TAG_INT {
        return Err(format!("{name} wants Int"));
    }
    Ok(value.payload as i64)
}

fn read_text_arg(value: Option<&RastaValue>, name: &str) -> Result<String, String> {
    let value = value.ok_or_else(|| format!("missing argument {name}"))?;
    if value.tag != TAG_TEXT {
        return Err(format!("{name} wants Text"));
    }
    if value.payload == 0 || value.length == 0 {
        return Ok(String::new());
    }
    if value.length > usize::MAX as u64 {
        return Err(format!("{name} text is too large"));
    }
    // SAFETY: borrowed input text is valid for the duration of this call.
    let bytes = unsafe {
        std::slice::from_raw_parts(value.payload as *const u8, value.length as usize)
    };
    std::str::from_utf8(bytes)
        .map(|text| text.to_string())
        .map_err(|_| format!("{name} is not valid UTF-8"))
}

fn read_handle_arg(value: Option<&RastaValue>, name: &str) -> Result<u64, String> {
    let value = value.ok_or_else(|| format!("missing argument {name}"))?;
    if value.tag != TAG_HANDLE || value.payload == 0 {
        return Err(format!("{name} wants RustHandle"));
    }
    Ok(value.payload)
}

static COUNTERS: OnceLock<Mutex<HashMap<u64, i64>>> = OnceLock::new();
static NEXT_HANDLE: AtomicU64 = AtomicU64::new(1);

fn counters() -> &'static Mutex<HashMap<u64, i64>> {
    COUNTERS.get_or_init(|| Mutex::new(HashMap::new()))
}

#[no_mangle]
pub extern "C" fn rasta_ffi_abi_version() -> u32 {
    1
}

#[no_mangle]
pub extern "C" fn rasta_ffi_release(value: *mut RastaValue) -> i32 {
    if value.is_null() {
        return STATUS_OK;
    }
    // SAFETY: value is the out slot produced by this library.
    unsafe {
        let out = &mut *value;
        if out.tag == TAG_TEXT && (out.flags & FLAG_OWNED) != 0 && out.payload != 0 {
            let pointer = out.payload as *mut u8;
            let length = out.length as usize;
            if length > 0 {
                let slice = slice_from_raw_parts_mut(pointer, length);
                drop(Box::from_raw(slice));
            }
            out.tag = TAG_UNIT;
            out.flags = 0;
            out.payload = 0;
            out.length = 0;
        }
    }
    STATUS_OK
}

#[no_mangle]
pub extern "C" fn rasta_ffi_drop_handle(handle: u64) -> i32 {
    let removed = counters()
        .lock()
        .map(|mut table| table.remove(&handle).is_some())
        .unwrap_or(false);
    if removed || handle == 0 {
        STATUS_OK
    } else {
        STATUS_ERR
    }
}

#[no_mangle]
pub extern "C" fn rasta_add(args: *const RastaValue, argc: u32, out: *mut RastaValue) -> i32 {
    ffi_call(out, || {
        // SAFETY: args/argc follow the ABI contract.
        let values = unsafe { args_slice(args, argc) };
        let left = read_i64(values.get(0), "left")?;
        let right = read_i64(values.get(1), "right")?;
        Ok(Output::Int(left.wrapping_add(right)))
    })
}

#[no_mangle]
pub extern "C" fn rasta_mix(args: *const RastaValue, argc: u32, out: *mut RastaValue) -> i32 {
    ffi_call(out, || {
        // SAFETY: args/argc follow the ABI contract.
        let values = unsafe { args_slice(args, argc) };
        let number = read_i64(values.get(0), "number")?;
        let ratio = match values.get(1) {
            Some(value) if value.tag == TAG_FLOAT => f64::from_bits(value.payload),
            _ => return Err("ratio wants Float".to_string()),
        };
        let flag = match values.get(2) {
            Some(value) if value.tag == TAG_BOOL => value.payload != 0,
            _ => return Err("flag wants Bool".to_string()),
        };
        if flag {
            Ok(Output::Float(number as f64 + ratio))
        } else {
            Ok(Output::Int(number))
        }
    })
}

#[no_mangle]
pub extern "C" fn rasta_greet(args: *const RastaValue, argc: u32, out: *mut RastaValue) -> i32 {
    ffi_call(out, || {
        // SAFETY: args/argc follow the ABI contract.
        let values = unsafe { args_slice(args, argc) };
        let name = read_text_arg(values.get(0), "name")?;
        Ok(Output::Text(format!("One love, {name}")))
    })
}

#[no_mangle]
pub extern "C" fn rasta_checked_divide(
    args: *const RastaValue,
    argc: u32,
    out: *mut RastaValue,
) -> i32 {
    ffi_call(out, || {
        // SAFETY: args/argc follow the ABI contract.
        let values = unsafe { args_slice(args, argc) };
        let left = read_i64(values.get(0), "left")?;
        let right = read_i64(values.get(1), "right")?;
        if right == 0 {
            return Err("divide by zero".to_string());
        }
        Ok(Output::Int(left / right))
    })
}

#[no_mangle]
pub extern "C" fn rasta_panic_if_zero(
    args: *const RastaValue,
    argc: u32,
    out: *mut RastaValue,
) -> i32 {
    ffi_call(out, || {
        // SAFETY: args/argc follow the ABI contract.
        let values = unsafe { args_slice(args, argc) };
        let value = read_i64(values.get(0), "value")?;
        if value == 0 {
            panic!("zero is not allowed");
        }
        Ok(Output::Int(value))
    })
}

#[no_mangle]
pub extern "C" fn rasta_counter_new(
    args: *const RastaValue,
    argc: u32,
    out: *mut RastaValue,
) -> i32 {
    ffi_call(out, || {
        // SAFETY: args/argc follow the ABI contract.
        let values = unsafe { args_slice(args, argc) };
        let initial = read_i64(values.get(0), "initial")?;
        let id = NEXT_HANDLE.fetch_add(1, Ordering::Relaxed);
        counters()
            .lock()
            .map_err(|_| "counter registry is poisoned".to_string())?
            .insert(id, initial);
        Ok(Output::Handle(id))
    })
}

#[no_mangle]
pub extern "C" fn rasta_counter_add(
    args: *const RastaValue,
    argc: u32,
    out: *mut RastaValue,
) -> i32 {
    ffi_call(out, || {
        // SAFETY: args/argc follow the ABI contract.
        let values = unsafe { args_slice(args, argc) };
        let handle = read_handle_arg(values.get(0), "counter")?;
        let delta = read_i64(values.get(1), "delta")?;
        let mut table = counters()
            .lock()
            .map_err(|_| "counter registry is poisoned".to_string())?;
        let value = table
            .get_mut(&handle)
            .ok_or_else(|| "unknown or released counter handle".to_string())?;
        *value = value.wrapping_add(delta);
        Ok(Output::Int(*value))
    })
}

#[no_mangle]
pub extern "C" fn rasta_counter_value(
    args: *const RastaValue,
    argc: u32,
    out: *mut RastaValue,
) -> i32 {
    ffi_call(out, || {
        // SAFETY: args/argc follow the ABI contract.
        let values = unsafe { args_slice(args, argc) };
        let handle = read_handle_arg(values.get(0), "counter")?;
        let table = counters()
            .lock()
            .map_err(|_| "counter registry is poisoned".to_string())?;
        let value = table
            .get(&handle)
            .ok_or_else(|| "unknown or released counter handle".to_string())?;
        Ok(Output::Int(*value))
    })
}

// Keep FLAG_BORROWED visible in the shared header/spec; callers set it on inputs.
const _: u32 = FLAG_BORROWED;

#[no_mangle]
pub extern "C" fn rasta_noop(args: *const RastaValue, argc: u32, out: *mut RastaValue) -> i32 {
    ffi_call(out, || {
        // SAFETY: args/argc follow the ABI contract.
        let _ = unsafe { args_slice(args, argc) };
        Ok(Output::Unit)
    })
}

#[no_mangle]
pub extern "C" fn rasta_not(args: *const RastaValue, argc: u32, out: *mut RastaValue) -> i32 {
    ffi_call(out, || {
        // SAFETY: args/argc follow the ABI contract.
        let values = unsafe { args_slice(args, argc) };
        let flag = match values.get(0) {
            Some(value) if value.tag == TAG_BOOL => value.payload != 0,
            _ => return Err("not wants Bool".to_string()),
        };
        Ok(Output::Bool(!flag))
    })
}
