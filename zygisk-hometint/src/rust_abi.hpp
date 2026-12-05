#pragma once

#include <cstddef>
#include <cstdint>

namespace hometint {

// Matches abi_stable::std_types::RString (verified from libhyper_os_resources_public.so).
struct RString {
    char *ptr;
    size_t len;
    size_t cap;
    const void *vtable;
};

// Matches abi_stable::std_types::RResult<Box<T>, RString> (40 bytes, returned via x8 sret).
struct RResultBox {
    uint8_t tag;      // 0 = Ok, 1 = Err
    uint8_t pad[7];
    void *value;      // Valid when tag == 0
    uint8_t extra[24];
};

// Matches abi_stable::std_types::RResult<i32, RString> (40 bytes, returned via x8 sret).
struct RResultI32 {
    uint8_t tag;      // 0 = Ok, 1 = Err
    uint8_t pad[3];
    int32_t value;    // Valid when tag == 0
    uint8_t extra[32];
};

// Matches abi_stable::std_types::RResult<bool, RString> (40 bytes, returned via x8 sret).
struct RResultBool {
    uint8_t tag;      // 0 = Ok, 1 = Err
    uint8_t value;    // 0/1 when tag == 0 (offset 1)
    uint8_t extra[38];
};

// Matches abi_stable::std_types::ROption<RString> (40 bytes, returned via x8 sret).
struct OptRString {
    uint8_t opt_tag;  // 0 = Some, 1 = None
    uint8_t pad[7];
    RString str;
};

// Matches abi_stable::std_types::RResult<ROption<RString>, RString> (48 bytes, returned via x8 sret).
struct RResultOptRString {
    uint8_t tag;      // 0 = Ok, 1 = Err
    uint8_t pad[7];
    uint8_t opt_tag;  // 0 = Some, 1 = None (when tag == 0)
    uint8_t pad2[7];
    RString str;      // Valid when tag == 0 && opt_tag == 0
};

struct SliceU8 {
    const uint8_t *ptr;
    size_t len;
};

struct StrSlice {
    const char *ptr;
    size_t len;
};

// AXMLParser event types (Android XmlPullParser).
constexpr int32_t XML_START_DOCUMENT = 0;
constexpr int32_t XML_END_DOCUMENT = 1;
constexpr int32_t XML_START_TAG = 2;
constexpr int32_t XML_END_TAG = 3;
constexpr int32_t XML_TEXT = 4;

} // namespace hometint
