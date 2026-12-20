#ifndef RASTA_FFI_H
#define RASTA_FFI_H

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

#define RASTA_FFI_ABI_VERSION 1

#define RASTA_TAG_UNIT   0
#define RASTA_TAG_INT    1
#define RASTA_TAG_FLOAT  2
#define RASTA_TAG_BOOL   3
#define RASTA_TAG_TEXT   4
#define RASTA_TAG_HANDLE 5

#define RASTA_FLAG_BORROWED 1
#define RASTA_FLAG_OWNED    2

#define RASTA_STATUS_OK    0
#define RASTA_STATUS_ERR   1
#define RASTA_STATUS_PANIC 2

/* Explicit, stable 24-byte boundary value. */
typedef struct RastaValue {
    uint32_t tag;
    uint32_t flags;
    uint64_t payload; /* int bits, f64 bits, bool, handle id, or text pointer */
    uint64_t length;  /* UTF-8 byte length for TEXT */
} RastaValue;

typedef int32_t (*RastaFfiFunction)(
    const RastaValue *args,
    uint32_t argc,
    RastaValue *out
);

uint32_t rasta_ffi_abi_version(void);

/* Frees an owned text value returned in out (RASTA_FLAG_OWNED). */
int32_t rasta_ffi_release(RastaValue *value);

/* Explicitly drops an opaque handle returned by the library. */
int32_t rasta_ffi_drop_handle(uint64_t handle);

#ifdef __cplusplus
}
#endif

#endif
