#include "elf_got.hpp"
#include "rules_store.hpp"
#include "rust_abi.hpp"
#include "zygisk.hpp"
#include "zygisk_next_api.h"

#include <android/log.h>
#include <atomic>
#include <cerrno>
#include <cstdarg>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <dlfcn.h>
#include <fcntl.h>
#include <mutex>
#include <string>
#include <sys/stat.h>
#include <thread>
#include <unistd.h>
#include <unordered_map>
#include <unordered_set>
#include <utility>
#include <vector>

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "HomeTintZN", __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "HomeTintZN", __VA_ARGS__)

namespace hometint {
namespace {

constexpr const char *TARGET_PROCESS = "com.miui.home";
constexpr const char *MODULE_VERSION = "0.2.1";
constexpr const char *HOT_CORE_PATH = "/data/user_de/0/com.miui.home/files/hometint_core/libhometint_core.so";
constexpr uint32_t VIRTUAL_MONO_BASE = 0x7FEE0000u;
constexpr uint32_t ATTR_DRAWABLE_RES = 0x01010199u;

using RustAllocFn = void *(*)(size_t size, size_t align);
static RustAllocFn g_rust_alloc = nullptr;
static std::atomic<const void *> g_rstring_vtable{nullptr};

// Original function pointers from libresources_frb.so's .got.plt
static RResultBox (*orig_Resources_generate_from_pkg_name)(RString *, uint64_t, void *, void *) = nullptr;
static void (*orig_Resources_drop)(void *) = nullptr;

static RResultBox (*orig_PackageManager_get_activity_info)(RString *, RString *, uint64_t) = nullptr;
static void (*orig_ActivityInfo_drop)(void *) = nullptr;
static uint32_t (*orig_ActivityInfo_get_icon)(void *) = nullptr;
static RResultBox (*orig_PackageManager_get_application_info)(void *, uint64_t, uint64_t, uint64_t) = nullptr;
static void (*orig_ApplicationInfo_drop)(void *) = nullptr;
static uint32_t (*orig_ApplicationInfo_get_iconRes)(void *) = nullptr;

static RResultBox (*orig_Resources_get_xml)(void *, uint32_t) = nullptr;
static RResultBox (*orig_XmlBlock_get_xml_parser)(void *, uint32_t) = nullptr;

static RResultI32 (*orig_AXMLParser_next)(void *) = nullptr;
static RResultI32 (*orig_AXMLParser_next_tag)(void *) = nullptr;
static RResultI32 (*orig_AXMLParser_next_token)(void *) = nullptr;
static RResultI32 (*orig_AXMLParser_get_event_type)(void *) = nullptr;
static RResultI32 (*orig_AXMLParser_get_depth)(void *) = nullptr;
static RResultOptRString (*orig_AXMLParser_get_name)(void *) = nullptr;
static RResultI32 (*orig_AXMLParser_get_attribute_count)(void *) = nullptr;
static RResultOptRString (*orig_AXMLParser_get_attribute_name)(void *, int32_t) = nullptr;
static RResultOptRString (*orig_AXMLParser_get_attribute_name_space)(void *, int32_t) = nullptr;
static RResultI32 (*orig_AXMLParser_get_attribute_name_resource)(void *, int32_t) = nullptr;
static RResultI32 (*orig_AXMLParser_get_attribute_resource_value)(void *, int32_t, int32_t) = nullptr;
static RResultI32 (*orig_AXMLParser_get_attribute_resource_value_with_namespace)(void *, StrSlice *, StrSlice *, int32_t) = nullptr;
static void (*orig_AXMLParser_drop)(void *) = nullptr;

static RResultBox (*orig_Resources_get_drawable_for_density)(void *, uint32_t, uint32_t, void *) = nullptr;
static RResultBox (*orig_Resources_load_drawable)(void *, uint32_t) = nullptr;
static RResultBox (*orig_Resources_new_theme)(void *) = nullptr;
static void (*orig_Theme_drop)(void *) = nullptr;
static RResultBox (*orig_Resources_obtain_attributes)(void *, void *, uint64_t, uint64_t) = nullptr;
static RResultBox (*orig_Theme_obtain_styled_attributes)(void *, void *, uint64_t, uint64_t) = nullptr;
static RResultBox (*orig_Theme_obtain_styled_attributes_with_default_style)(void *, void *, uint64_t, uint64_t, uint32_t, uint32_t) = nullptr;
static RResultBool (*orig_TypedArray_has_value)(void *, int32_t) = nullptr;
static RResultBool (*orig_TypedArray_has_value_or_empty)(void *, int32_t) = nullptr;
static RResultI32 (*orig_TypedArray_get_index_count)(void *) = nullptr;
static RResultI32 (*orig_TypedArray_get_index)(void *, int32_t) = nullptr;
static RResultI32 (*orig_TypedArray_get_type)(void *, int32_t) = nullptr;
static RResultI32 (*orig_TypedArray_get_resource_id)(void *, int32_t, int32_t) = nullptr;
static RResultBox (*orig_TypedArray_get_drawable_for_density)(void *, int32_t, int32_t) = nullptr;
static void (*orig_TypedArray_drop)(void *) = nullptr;
static StrSlice (*orig_Drawable_get_type)(void *) = nullptr;
static OptRString (*orig_Drawable_get_res_path)(void *) = nullptr;
static const SliceU8 *(*orig_Drawable_get_data)(void *) = nullptr;
static uint8_t (*orig_Drawable_is_empty)(void *) = nullptr;
static uint8_t (*orig_Drawable_is_color_drawable)(void *) = nullptr;
static void (*orig_Drawable_drop)(void *) = nullptr;

// libc filesystem hooks on libhyper_os_flutter.so / libresources_frb.so to bypass /data/system/theme/icons
static int (*orig_open)(const char *, int, ...) = nullptr;
static int (*orig_open64)(const char *, int, ...) = nullptr;
static int (*orig_openat)(int, const char *, int, ...) = nullptr;
static int (*orig_openat64)(int, const char *, int, ...) = nullptr;
static FILE *(*orig_fopen)(const char *, const char *) = nullptr;
static int (*orig_stat)(const char *, struct stat *) = nullptr;
static int (*orig_stat64)(const char *, struct stat64 *) = nullptr;
static int (*orig_lstat)(const char *, struct stat *) = nullptr;
static int (*orig_access)(const char *, int) = nullptr;
static int (*orig_faccessat)(int, const char *, int, int) = nullptr;

struct ActMeta {
    std::string pkg;
    std::string act;
};

struct VirtualMono {
    std::string pkg;
    std::string file;
    uint32_t fallback_res_id = 0;
};

struct TypedArrayMeta {
    bool is_vmono = false;
    bool in_foreground = false;
    bool in_background = false;
    std::string pkg;
    std::string mono_file;
    std::string fg_override_file;
    std::string bg_override_file;
    uint32_t virtual_id = 0;
    uint32_t fallback_res_id = 0;
    void *res_arc = nullptr;
};

struct ReplacedDrawable {
    std::vector<uint8_t> bytes;
    SliceU8 slice{};
};

struct XmlCtx {
    std::string pkg;
    std::string act;
    uint32_t res_id = 0;
    IconRule rule;
};

struct ParserState {
    XmlCtx ctx;
    bool seen_adaptive = false;
    bool seen_monochrome = false;
    bool in_monochrome = false;
    bool in_foreground = false;
    bool in_background = false;
    int synth_stage = 0; // 0: normal, 1: synth <monochrome>, 2: synth </monochrome>, 3: held </adaptive-icon>
    int32_t current_event = -1;
    uint32_t virtual_mono_id = 0;
};

static std::mutex g_state_mu;
// ArcInner<RwLock<ResourcesImpl>>* -> package name
static std::unordered_map<void *, std::string> g_res_to_pkg;
// ActivityInfo* -> (pkg, act)
static std::unordered_map<void *, ActMeta> g_act_info_map;
// ApplicationInfo* -> pkg
static std::unordered_map<void *, std::string> g_app_info_map;
// (pkg + '#' + resId) -> act
static std::unordered_map<std::string, std::string> g_pkg_res_to_act;
// XmlBlock* -> XmlCtx
static std::unordered_map<void *, XmlCtx> g_xml_ctx;
// AXMLParser* -> ParserState
static std::unordered_map<void *, ParserState> g_parser_state;
// virtual resId -> VirtualMono
static std::unordered_map<uint32_t, VirtualMono> g_virtual_mono;
static uint32_t g_next_virtual_id = VIRTUAL_MONO_BASE + 1;
// (pkg + '#' + layerResId) -> png filename (background monet plate, foreground monet/color, etc.)
static std::unordered_map<std::string, std::string> g_res_png_override;
// set of (pkg + '#' + xmlResId) confirmed to be <adaptive-icon> XMLs
static std::unordered_set<std::string> g_adaptive_xml_res;
// ArcInner<DrawableInner>* -> ReplacedDrawable
static std::unordered_map<void *, ReplacedDrawable> g_replaced_drawables;
// TypedArray* -> TypedArrayMeta
static std::unordered_map<void *, TypedArrayMeta> g_ta_meta;
// Theme* -> ArcInner<RwLock<ResourcesImpl>>*
static std::unordered_map<void *, void *> g_theme_to_res_arc;
// pkg -> last known real non-vmono drawable resId (preferred fallback for Resources_load_drawable)
static std::unordered_map<std::string, uint32_t> g_pkg_last_drawable_res;

std::string res_key(const std::string &pkg, uint32_t res_id) {
    char buf[32];
    std::snprintf(buf, sizeof(buf), "#%08x", res_id);
    return pkg + buf;
}

std::string lookup_pkg_from_res(void *res) {
    if (!res) return {};
    void *arc = *reinterpret_cast<void **>(res);
    std::lock_guard<std::mutex> lock(g_state_mu);
    auto it = g_res_to_pkg.find(arc);
    return it == g_res_to_pkg.end() ? std::string() : it->second;
}

void record_last_drawable_res(const std::string &pkg, uint32_t res_id);

RString make_rstring(const char *s, size_t len) {
    RString out{};
    const void *vt = g_rstring_vtable.load(std::memory_order_acquire);
    if (!vt) return out;
    void *mem = g_rust_alloc ? g_rust_alloc(len, 1) : std::malloc(len);
    if (!mem) return out;
    std::memcpy(mem, s, len);
    out.ptr = static_cast<char *>(mem);
    out.len = len;
    out.cap = len;
    out.vtable = vt;
    return out;
}

RResultOptRString make_ok_opt_str(const char *s) {
    RResultOptRString res{};
    res.tag = 0;
    size_t len = std::strlen(s);
    if (g_rstring_vtable.load(std::memory_order_acquire)) {
        res.opt_tag = 0;
        res.str = make_rstring(s, len);
    } else {
        res.opt_tag = 1;
    }
    return res;
}

void maybe_capture_vtable(const RResultOptRString &r) {
    if (r.tag == 0 && r.opt_tag == 0 && r.str.vtable && !g_rstring_vtable.load(std::memory_order_relaxed)) {
        g_rstring_vtable.store(r.str.vtable, std::memory_order_release);
    }
}

uint32_t allocate_virtual_mono_locked(const std::string &pkg, const std::string &file, uint32_t fallback_res_id) {
    uint32_t id = g_next_virtual_id++;
    if (g_next_virtual_id >= 0x7FEF0000u) g_next_virtual_id = VIRTUAL_MONO_BASE + 1;
    g_virtual_mono[id] = VirtualMono{pkg, file, fallback_res_id};
    return id;
}

void attach_replaced_drawable(void *drawable, std::vector<uint8_t> bytes) {
    if (!drawable || bytes.empty()) return;
    void *arc = *reinterpret_cast<void **>(drawable);
    if (!arc) return;
    std::lock_guard<std::mutex> lock(g_state_mu);
    auto &entry = g_replaced_drawables[arc];
    entry.bytes = std::move(bytes);
    entry.slice.ptr = entry.bytes.data();
    entry.slice.len = entry.bytes.size();
}

// ---- Hooked functions -------------------------------------------------------------------------

RResultBox hook_Resources_generate_from_pkg_name(RString *pkg, uint64_t flag, void *cfg, void *metrics) {
    std::string pkg_name;
    if (pkg && pkg->ptr && pkg->len > 0 && pkg->len < 256) {
        pkg_name.assign(pkg->ptr, pkg->len);
    }
    RResultBox res = orig_Resources_generate_from_pkg_name(pkg, flag, cfg, metrics);
    if (res.tag == 0 && res.value && !pkg_name.empty()) {
        void *arc = *reinterpret_cast<void **>(res.value);
        {
            std::lock_guard<std::mutex> lock(g_state_mu);
            g_res_to_pkg[arc] = pkg_name;
        }
        if (rules_store().debug_enabled()) {
            IconRule rule;
            if (rules_store().find_rule(pkg_name, "", &rule)) {
                LOGI("gen_res pkg=%s arc=%p rule=%c", pkg_name.c_str(), arc, rule.mode);
            }
        }
    }
    return res;
}

void hook_Resources_drop(void *res) {
    if (res) {
        void *arc = *reinterpret_cast<void **>(res);
        if (arc && *reinterpret_cast<uint64_t *>(arc) <= 1) {
            std::lock_guard<std::mutex> lock(g_state_mu);
            g_res_to_pkg.erase(arc);
        }
    }
    orig_Resources_drop(res);
}

RResultBox hook_Resources_new_theme(void *res) {
    void *res_arc = res ? *reinterpret_cast<void **>(res) : nullptr;
    RResultBox out = orig_Resources_new_theme(res);
    if (out.tag == 0 && out.value && res_arc) {
        std::lock_guard<std::mutex> lock(g_state_mu);
        g_theme_to_res_arc[out.value] = res_arc;
    }
    return out;
}

void hook_Theme_drop(void *theme) {
    if (theme) {
        std::lock_guard<std::mutex> lock(g_state_mu);
        g_theme_to_res_arc.erase(theme);
    }
    orig_Theme_drop(theme);
}

RResultBox hook_PackageManager_get_activity_info(RString *pkg, RString *cls, uint64_t flags) {
    std::string pkg_s, cls_s;
    if (pkg && pkg->ptr && pkg->len < 256) pkg_s.assign(pkg->ptr, pkg->len);
    if (cls && cls->ptr && cls->len < 512) cls_s.assign(cls->ptr, cls->len);
    RResultBox res = orig_PackageManager_get_activity_info(pkg, cls, flags);
    if (res.tag == 0 && res.value && !pkg_s.empty()) {
        std::lock_guard<std::mutex> lock(g_state_mu);
        g_act_info_map[res.value] = ActMeta{std::move(pkg_s), std::move(cls_s)};
    }
    return res;
}

RResultBox hook_PackageManager_get_application_info(void *a0, uint64_t a1, uint64_t a2, uint64_t a3) {
    std::string pkg_s;
    RString *pkg = reinterpret_cast<RString *>(a0);
    if (pkg && pkg->ptr && pkg->len > 0 && pkg->len < 256) {
        pkg_s.assign(pkg->ptr, pkg->len);
    }
    RResultBox res = orig_PackageManager_get_application_info(a0, a1, a2, a3);
    if (res.tag == 0 && res.value && !pkg_s.empty()) {
        std::lock_guard<std::mutex> lock(g_state_mu);
        g_app_info_map[res.value] = std::move(pkg_s);
    }
    return res;
}

void hook_ApplicationInfo_drop(void *info) {
    if (info) {
        std::lock_guard<std::mutex> lock(g_state_mu);
        g_app_info_map.erase(info);
    }
    orig_ApplicationInfo_drop(info);
}

uint32_t hook_ApplicationInfo_get_iconRes(void *info) {
    uint32_t res_id = orig_ApplicationInfo_get_iconRes(info);
    if (res_id != 0 && info) {
        std::lock_guard<std::mutex> lock(g_state_mu);
        auto it = g_app_info_map.find(info);
        if (it != g_app_info_map.end()) {
            std::string key = res_key(it->second, res_id);
            if (g_pkg_res_to_act.find(key) == g_pkg_res_to_act.end()) {
                g_pkg_res_to_act[key] = "";
            }
        }
    }
    return res_id;
}

static std::atomic<int> g_block_theme_logs{0};

bool should_block_theme_path(const char *path) {
    if (!path) return false;
    if (std::strcmp(path, "/data/system/theme/icons") == 0 ||
        std::strncmp(path, "/data/system/theme_magic/customized_icons", 41) == 0 ||
        std::strncmp(path, "/data/system/theme/ai_icon", 26) == 0 ||
        std::strncmp(path, "/product/media/theme/miui_mod_icons", 35) == 0) {
        if (rules_store().has_rules()) {
            if (rules_store().debug_enabled() && g_block_theme_logs.fetch_add(1, std::memory_order_relaxed) < 10) {
                LOGI("block_theme_path %s", path);
            }
            return true;
        }
    }
    return false;
}

int hook_open(const char *path, int flags, ...) {
    mode_t mode = 0;
    if ((flags & O_CREAT) || (flags & O_TMPFILE) == O_TMPFILE) {
        va_list ap;
        va_start(ap, flags);
        mode = static_cast<mode_t>(va_arg(ap, int));
        va_end(ap);
    }
    if (should_block_theme_path(path)) {
        errno = ENOENT;
        return -1;
    }
    return orig_open ? orig_open(path, flags, mode) : -1;
}

int hook_open64(const char *path, int flags, ...) {
    mode_t mode = 0;
    if ((flags & O_CREAT) || (flags & O_TMPFILE) == O_TMPFILE) {
        va_list ap;
        va_start(ap, flags);
        mode = static_cast<mode_t>(va_arg(ap, int));
        va_end(ap);
    }
    if (should_block_theme_path(path)) {
        errno = ENOENT;
        return -1;
    }
    return orig_open64 ? orig_open64(path, flags, mode) : -1;
}

int hook_openat(int dirfd, const char *path, int flags, ...) {
    mode_t mode = 0;
    if ((flags & O_CREAT) || (flags & O_TMPFILE) == O_TMPFILE) {
        va_list ap;
        va_start(ap, flags);
        mode = static_cast<mode_t>(va_arg(ap, int));
        va_end(ap);
    }
    if (should_block_theme_path(path)) {
        errno = ENOENT;
        return -1;
    }
    return orig_openat ? orig_openat(dirfd, path, flags, mode) : -1;
}

int hook_openat64(int dirfd, const char *path, int flags, ...) {
    mode_t mode = 0;
    if ((flags & O_CREAT) || (flags & O_TMPFILE) == O_TMPFILE) {
        va_list ap;
        va_start(ap, flags);
        mode = static_cast<mode_t>(va_arg(ap, int));
        va_end(ap);
    }
    if (should_block_theme_path(path)) {
        errno = ENOENT;
        return -1;
    }
    return orig_openat64 ? orig_openat64(dirfd, path, flags, mode) : -1;
}

FILE *hook_fopen(const char *path, const char *mode) {
    if (should_block_theme_path(path)) {
        errno = ENOENT;
        return nullptr;
    }
    return orig_fopen ? orig_fopen(path, mode) : nullptr;
}

int hook_stat(const char *path, struct stat *buf) {
    if (should_block_theme_path(path)) {
        errno = ENOENT;
        return -1;
    }
    return orig_stat ? orig_stat(path, buf) : -1;
}

int hook_stat64(const char *path, struct stat64 *buf) {
    if (should_block_theme_path(path)) {
        errno = ENOENT;
        return -1;
    }
    return orig_stat64 ? orig_stat64(path, buf) : -1;
}

int hook_lstat(const char *path, struct stat *buf) {
    if (should_block_theme_path(path)) {
        errno = ENOENT;
        return -1;
    }
    return orig_lstat ? orig_lstat(path, buf) : -1;
}

int hook_access(const char *path, int mode) {
    if (should_block_theme_path(path)) {
        errno = ENOENT;
        return -1;
    }
    return orig_access ? orig_access(path, mode) : -1;
}

int hook_faccessat(int dirfd, const char *path, int mode, int flags) {
    if (should_block_theme_path(path)) {
        errno = ENOENT;
        return -1;
    }
    return orig_faccessat ? orig_faccessat(dirfd, path, mode, flags) : -1;
}

void hook_ActivityInfo_drop(void *info) {
    if (info) {
        std::lock_guard<std::mutex> lock(g_state_mu);
        g_act_info_map.erase(info);
    }
    orig_ActivityInfo_drop(info);
}

uint32_t hook_ActivityInfo_get_icon(void *info) {
    uint32_t res_id = orig_ActivityInfo_get_icon(info);
    if (res_id != 0 && info) {
        std::lock_guard<std::mutex> lock(g_state_mu);
        auto it = g_act_info_map.find(info);
        if (it != g_act_info_map.end()) {
            g_pkg_res_to_act[res_key(it->second.pkg, res_id)] = it->second.act;
        }
    }
    return res_id;
}

RResultBox hook_Resources_get_xml(void *res, uint32_t res_id) {
    RResultBox out = orig_Resources_get_xml(res, res_id);
    if (out.tag == 0 && out.value) {
        std::string pkg = lookup_pkg_from_res(res);
        if (!pkg.empty()) {
            std::string act;
            {
                std::lock_guard<std::mutex> lock(g_state_mu);
                auto it = g_pkg_res_to_act.find(res_key(pkg, res_id));
                if (it != g_pkg_res_to_act.end()) act = it->second;
            }
            IconRule rule;
            bool matched = rules_store().find_rule(pkg, act, &rule);
            if (rules_store().debug_enabled()) {
                LOGI("get_xml pkg=%s act=%s res=0x%08x match=%d mode=%c",
                     pkg.c_str(), act.c_str(), res_id, matched ? 1 : 0, matched ? rule.mode : '-');
            }
            if (matched) {
                std::lock_guard<std::mutex> lock(g_state_mu);
                g_xml_ctx[out.value] = XmlCtx{std::move(pkg), std::move(act), res_id, std::move(rule)};
            }
        }
    }
    return out;
}

RResultBox hook_XmlBlock_get_xml_parser(void *xml_block, uint32_t flags) {
    RResultBox out = orig_XmlBlock_get_xml_parser(xml_block, flags);
    if (out.tag == 0 && out.value && xml_block) {
        std::lock_guard<std::mutex> lock(g_state_mu);
        auto it = g_xml_ctx.find(xml_block);
        if (it != g_xml_ctx.end()) {
            ParserState st;
            st.ctx = it->second;
            g_parser_state[out.value] = std::move(st);
        }
    }
    return out;
}

void hook_AXMLParser_drop(void *parser) {
    if (parser) {
        std::lock_guard<std::mutex> lock(g_state_mu);
        g_parser_state.erase(parser);
    }
    orig_AXMLParser_drop(parser);
}

std::string read_real_tag_name(void *parser) {
    RResultOptRString name = orig_AXMLParser_get_name(parser);
    maybe_capture_vtable(name);
    if (name.tag == 0 && name.opt_tag == 0 && name.str.ptr && name.str.len > 0) {
        return std::string(name.str.ptr, name.str.len);
    }
    return {};
}

RResultI32 advance_parser_event(void *parser, RResultI32 (*orig_step)(void *)) {
    {
        std::lock_guard<std::mutex> lock(g_state_mu);
        auto it = g_parser_state.find(parser);
        if (it != g_parser_state.end()) {
            if (it->second.synth_stage == 1) {
                it->second.synth_stage = 2;
                it->second.current_event = XML_END_TAG;
                RResultI32 r{};
                r.tag = 0;
                r.value = XML_END_TAG;
                return r;
            }
            if (it->second.synth_stage == 2) {
                it->second.synth_stage = 3;
                it->second.current_event = XML_END_TAG;
                RResultI32 r{};
                r.tag = 0;
                r.value = XML_END_TAG;
                return r;
            }
        }
    }

    while (true) {
        RResultI32 ev = orig_step(parser);
        if (ev.tag != 0) return ev;

        bool has_state = false;
        XmlCtx ctx;
        {
            std::lock_guard<std::mutex> lock(g_state_mu);
            auto it = g_parser_state.find(parser);
            if (it == g_parser_state.end()) return ev;
            has_state = true;
            ctx = it->second.ctx;
            it->second.current_event = ev.value;
        }
        if (!has_state) return ev;

        if (ev.value == XML_START_TAG) {
            std::string tag = read_real_tag_name(parser);
            bool suppress_node = false;
            {
                std::lock_guard<std::mutex> lock(g_state_mu);
                auto it = g_parser_state.find(parser);
                if (it != g_parser_state.end()) {
                    if (tag == "adaptive-icon") {
                        it->second.seen_adaptive = true;
                        if (!ctx.pkg.empty() && ctx.res_id != 0) {
                            g_adaptive_xml_res.insert(res_key(ctx.pkg, ctx.res_id));
                        }
                    } else if (tag == "background") {
                        it->second.in_background = true;
                    } else if (tag == "foreground") {
                        it->second.in_foreground = true;
                    } else if (tag == "monochrome") {
                        it->second.seen_monochrome = true;
                        if (ctx.rule.mode == 'O' || ctx.rule.mode == 'B') {
                            suppress_node = true;
                        } else {
                            it->second.in_monochrome = true;
                            if (it->second.virtual_mono_id == 0 && !ctx.rule.mono_file.empty()) {
                                it->second.virtual_mono_id = allocate_virtual_mono_locked(ctx.pkg, ctx.rule.mono_file, ctx.res_id);
                            }
                        }
                    }
                }
            }
            if (suppress_node) {
                // Skip until matching </monochrome>
                while (true) {
                    RResultI32 inner = orig_step(parser);
                    if (inner.tag != 0 || inner.value == XML_END_DOCUMENT) return inner;
                    if (inner.value == XML_END_TAG && read_real_tag_name(parser) == "monochrome") break;
                }
                continue;
            }
        } else if (ev.value == XML_END_TAG) {
            std::string tag = read_real_tag_name(parser);
            std::lock_guard<std::mutex> lock(g_state_mu);
            auto it = g_parser_state.find(parser);
            if (it != g_parser_state.end()) {
                if (tag == "background") {
                    it->second.in_background = false;
                } else if (tag == "foreground") {
                    it->second.in_foreground = false;
                } else if (tag == "monochrome") {
                    it->second.in_monochrome = false;
                } else if (tag == "adaptive-icon" && it->second.seen_adaptive && !it->second.seen_monochrome &&
                           (ctx.rule.mode == 'M' || ctx.rule.mode == 'X') && !ctx.rule.mono_file.empty() &&
                           it->second.synth_stage == 0) {
                    it->second.seen_monochrome = true;
                    it->second.synth_stage = 1;
                    it->second.current_event = XML_START_TAG;
                    if (it->second.virtual_mono_id == 0) {
                        it->second.virtual_mono_id = allocate_virtual_mono_locked(ctx.pkg, ctx.rule.mono_file, ctx.res_id);
                    }
                    if (rules_store().debug_enabled()) {
                        rules_store().log_line("inject <monochrome> for %s (res=0x%08x -> 0x%08x)",
                                               ctx.pkg.c_str(), ctx.res_id, it->second.virtual_mono_id);
                    }
                    RResultI32 r{};
                    r.tag = 0;
                    r.value = XML_START_TAG;
                    return r;
                }
            }
        }
        return ev;
    }
}

RResultI32 hook_AXMLParser_next(void *parser) { return advance_parser_event(parser, orig_AXMLParser_next); }
RResultI32 hook_AXMLParser_next_tag(void *parser) { return advance_parser_event(parser, orig_AXMLParser_next_tag); }
RResultI32 hook_AXMLParser_next_token(void *parser) { return advance_parser_event(parser, orig_AXMLParser_next_token); }

RResultI32 hook_AXMLParser_get_event_type(void *parser) {
    {
        std::lock_guard<std::mutex> lock(g_state_mu);
        auto it = g_parser_state.find(parser);
        if (it != g_parser_state.end() && (it->second.synth_stage == 1 || it->second.synth_stage == 2)) {
            RResultI32 r{};
            r.tag = 0;
            r.value = it->second.current_event;
            return r;
        }
    }
    return orig_AXMLParser_get_event_type(parser);
}

RResultI32 hook_AXMLParser_get_depth(void *parser) {
    int stage = 0;
    {
        std::lock_guard<std::mutex> lock(g_state_mu);
        auto it = g_parser_state.find(parser);
        if (it != g_parser_state.end()) stage = it->second.synth_stage;
    }
    RResultI32 out = orig_AXMLParser_get_depth(parser);
    if (out.tag == 0 && (stage == 1 || stage == 2)) {
        out.value += 1;
    }
    return out;
}

RResultOptRString hook_AXMLParser_get_name(void *parser) {
    int stage = 0;
    {
        std::lock_guard<std::mutex> lock(g_state_mu);
        auto it = g_parser_state.find(parser);
        if (it != g_parser_state.end()) stage = it->second.synth_stage;
    }
    if (stage == 1 || stage == 2) return make_ok_opt_str("monochrome");
    if (stage == 3) return make_ok_opt_str("adaptive-icon");
    RResultOptRString out = orig_AXMLParser_get_name(parser);
    maybe_capture_vtable(out);
    return out;
}

RResultI32 hook_AXMLParser_get_attribute_count(void *parser) {
    {
        std::lock_guard<std::mutex> lock(g_state_mu);
        auto it = g_parser_state.find(parser);
        if (it != g_parser_state.end() && it->second.synth_stage == 1) {
            RResultI32 r{};
            r.tag = 0;
            r.value = 1;
            return r;
        }
    }
    return orig_AXMLParser_get_attribute_count(parser);
}

RResultOptRString hook_AXMLParser_get_attribute_name(void *parser, int32_t idx) {
    {
        std::lock_guard<std::mutex> lock(g_state_mu);
        auto it = g_parser_state.find(parser);
        if (it != g_parser_state.end() && it->second.synth_stage == 1 && idx == 0) {
            return make_ok_opt_str("drawable");
        }
    }
    RResultOptRString out = orig_AXMLParser_get_attribute_name(parser, idx);
    maybe_capture_vtable(out);
    return out;
}

RResultOptRString hook_AXMLParser_get_attribute_name_space(void *parser, int32_t idx) {
    {
        std::lock_guard<std::mutex> lock(g_state_mu);
        auto it = g_parser_state.find(parser);
        if (it != g_parser_state.end() && it->second.synth_stage == 1 && idx == 0) {
            return make_ok_opt_str("http://schemas.android.com/apk/res/android");
        }
    }
    RResultOptRString out = orig_AXMLParser_get_attribute_name_space(parser, idx);
    maybe_capture_vtable(out);
    return out;
}

RResultI32 hook_AXMLParser_get_attribute_name_resource(void *parser, int32_t idx) {
    {
        std::lock_guard<std::mutex> lock(g_state_mu);
        auto it = g_parser_state.find(parser);
        if (it != g_parser_state.end() && it->second.synth_stage == 1 && idx == 0) {
            RResultI32 r{};
            r.tag = 0;
            r.value = static_cast<int32_t>(ATTR_DRAWABLE_RES);
            return r;
        }
    }
    return orig_AXMLParser_get_attribute_name_resource(parser, idx);
}

/** Determines the replacement PNG file for an adaptive-icon <foreground> or <background> layer. */
std::string layer_override_for_rule(const IconRule &rule, bool is_fg, bool is_bg, const std::string &monet_bg) {
    if (is_fg) {
        if ((rule.mode == 'X' || rule.mode == 'C' || rule.mode == 'B') && !rule.color_file.empty()) {
            return rule.color_file;
        }
        if (rule.mode == 'M' && !rule.monet_fg_file.empty()) {
            return rule.monet_fg_file;
        }
    } else if (is_bg) {
        if ((rule.mode == 'M' || rule.mode == 'X') && !rule.monet_fg_file.empty() && !monet_bg.empty()) {
            return monet_bg;
        }
    }
    return {};
}

RResultI32 hook_AXMLParser_get_attribute_resource_value(void *parser, int32_t idx, int32_t def_val) {
    uint32_t vmono = 0;
    bool synth = false;
    bool in_fg = false;
    bool in_bg = false;
    std::string any_pkg, pkg;
    IconRule rule;
    {
        std::lock_guard<std::mutex> lock(g_state_mu);
        auto it = g_parser_state.find(parser);
        if (it != g_parser_state.end()) {
            any_pkg = it->second.ctx.pkg;
            if (it->second.synth_stage == 1 && idx == 0) {
                synth = true;
                vmono = it->second.virtual_mono_id;
            } else if (it->second.in_monochrome && it->second.virtual_mono_id != 0) {
                RResultOptRString aname = orig_AXMLParser_get_attribute_name(parser, idx);
                if (aname.tag == 0 && aname.opt_tag == 0 && aname.str.ptr &&
                    std::string_view(aname.str.ptr, aname.str.len) == "drawable") {
                    vmono = it->second.virtual_mono_id;
                }
            } else if (it->second.in_foreground || it->second.in_background) {
                in_fg = it->second.in_foreground;
                in_bg = it->second.in_background;
                pkg = it->second.ctx.pkg;
                rule = it->second.ctx.rule;
            }
        }
    }
    if (synth || vmono != 0) {
        RResultI32 r{};
        r.tag = 0;
        r.value = static_cast<int32_t>(vmono);
        return r;
    }
    RResultI32 out = orig_AXMLParser_get_attribute_resource_value(parser, idx, def_val);
    if (out.tag == 0 && out.value != 0 && !any_pkg.empty()) {
        uint32_t rid = static_cast<uint32_t>(out.value);
        record_last_drawable_res(any_pkg, rid);
        if (in_fg || in_bg) {
            std::string ov = layer_override_for_rule(rule, in_fg, in_bg, rules_store().monet_bg_file());
            if (!ov.empty()) {
                std::lock_guard<std::mutex> lock(g_state_mu);
                g_res_png_override[res_key(pkg, rid)] = std::move(ov);
            }
        }
    }
    return out;
}

RResultI32 hook_AXMLParser_get_attribute_resource_value_with_namespace(void *parser, StrSlice *ns, StrSlice *attr, int32_t def_val) {
    bool is_drawable = attr && attr->ptr && std::string_view(attr->ptr, attr->len) == "drawable";
    if (is_drawable) {
        uint32_t vmono = 0;
        bool in_fg = false;
        bool in_bg = false;
        std::string pkg;
        IconRule rule;
        {
            std::lock_guard<std::mutex> lock(g_state_mu);
            auto it = g_parser_state.find(parser);
            if (it != g_parser_state.end()) {
                if ((it->second.synth_stage == 1 || it->second.in_monochrome) && it->second.virtual_mono_id != 0) {
                    vmono = it->second.virtual_mono_id;
                } else if (it->second.in_foreground || it->second.in_background) {
                    in_fg = it->second.in_foreground;
                    in_bg = it->second.in_background;
                    pkg = it->second.ctx.pkg;
                    rule = it->second.ctx.rule;
                }
            }
        }
        if (vmono != 0) {
            RResultI32 r{};
            r.tag = 0;
            r.value = static_cast<int32_t>(vmono);
            return r;
        }
        RResultI32 out = orig_AXMLParser_get_attribute_resource_value_with_namespace(parser, ns, attr, def_val);
        if (out.tag == 0 && out.value != 0 && (in_fg || in_bg) && !pkg.empty()) {
            uint32_t rid = static_cast<uint32_t>(out.value);
            record_last_drawable_res(pkg, rid);
            std::string ov = layer_override_for_rule(rule, in_fg, in_bg, rules_store().monet_bg_file());
            if (!ov.empty()) {
                std::lock_guard<std::mutex> lock(g_state_mu);
                g_res_png_override[res_key(pkg, rid)] = std::move(ov);
            }
        }
        return out;
    }
    return orig_AXMLParser_get_attribute_resource_value_with_namespace(parser, ns, attr, def_val);
}

// ---- Drawable loading & byte substitution -----------------------------------------------------

RResultBox load_vmono_drawable_with_fallback(void *res, const std::string &pkg, const std::string &file,
                                             uint32_t primary_res_id, uint32_t fallback_res_id,
                                             const char *caller_tag);

void maybe_replace_drawable(void *res, uint32_t res_id, RResultBox *out) {
    if (!out) return;

    // 1. Check virtual monochrome resId
    VirtualMono vm;
    bool is_vmono = false;
    {
        std::lock_guard<std::mutex> lock(g_state_mu);
        auto it = g_virtual_mono.find(res_id);
        if (it != g_virtual_mono.end()) {
            vm = it->second;
            is_vmono = true;
        }
    }
    if (is_vmono && out->tag == 0 && out->value) {
        std::vector<uint8_t> png;
        if (rules_store().load_png(vm.file, &png)) {
            if (rules_store().debug_enabled()) {
                LOGI("replace vmono pkg=%s res=0x%08x file=%s bytes=%zu",
                     vm.pkg.c_str(), res_id, vm.file.c_str(), png.size());
            }
            attach_replaced_drawable(out->value, std::move(png));
        }
        return;
    }

    // 2. Check layer override (bg/fg) or non-adaptive top-level icon override
    std::string pkg = lookup_pkg_from_res(res);
    if (pkg.empty()) return;

    std::string override_file;
    std::string act;
    bool allow_top_level = false;
    {
        std::lock_guard<std::mutex> lock(g_state_mu);
        std::string key = res_key(pkg, res_id);
        auto ov_it = g_res_png_override.find(key);
        if (ov_it != g_res_png_override.end()) {
            override_file = ov_it->second;
        } else if (g_adaptive_xml_res.find(key) == g_adaptive_xml_res.end()) {
            allow_top_level = true;
            auto act_it = g_pkg_res_to_act.find(key);
            if (act_it != g_pkg_res_to_act.end()) act = act_it->second;
        }
    }
    if (override_file.empty() && allow_top_level) {
        IconRule rule;
        if (rules_store().find_rule(pkg, act, &rule)) {
            if ((rule.mode == 'C' || rule.mode == 'B') && !rule.color_file.empty()) {
                override_file = rule.color_file;
            } else if ((rule.mode == 'M' || rule.mode == 'X') && !rule.monet_comp_file.empty()) {
                override_file = rule.monet_comp_file;
            }
        }
    }
    if (!override_file.empty()) {
        if (out->tag != 0 || !out->value) {
            *out = load_vmono_drawable_with_fallback(res, pkg, override_file, res_id, res_id, "layer_fb");
            return;
        }
        std::vector<uint8_t> png;
        if (rules_store().load_png(override_file, &png)) {
            if (rules_store().debug_enabled()) {
                LOGI("replace drawable pkg=%s res=0x%08x file=%s bytes=%zu",
                     pkg.c_str(), res_id, override_file.c_str(), png.size());
            }
            attach_replaced_drawable(out->value, std::move(png));
        }
    }
}

uint32_t lookup_last_drawable_res(const std::string &pkg) {
    if (pkg.empty()) return 0;
    std::lock_guard<std::mutex> lock(g_state_mu);
    auto it = g_pkg_last_drawable_res.find(pkg);
    return it != g_pkg_last_drawable_res.end() ? it->second : 0;
}

void record_last_drawable_res(const std::string &pkg, uint32_t res_id) {
    if (pkg.empty() || res_id == 0 || (res_id >= VIRTUAL_MONO_BASE && res_id < 0x7FEF0000u)) return;
    std::lock_guard<std::mutex> lock(g_state_mu);
    g_pkg_last_drawable_res[pkg] = res_id;
}

/**
 * Loads a dummy real drawable via orig_Resources_load_drawable (trying a known non-XML
 * drawable id for pkg first, then fallback_res_id) and attaches the replacement PNG bytes.
 */
RResultBox load_vmono_drawable_with_fallback(void *res, const std::string &pkg, const std::string &file,
                                             uint32_t primary_res_id, uint32_t fallback_res_id,
                                             const char *caller_tag) {
    uint32_t real_id = lookup_last_drawable_res(pkg);
    uint32_t first_id = (real_id != 0) ? real_id : primary_res_id;
    if (first_id == 0) first_id = fallback_res_id;

    RResultBox out = orig_Resources_load_drawable(res, first_id);
    uint32_t used_id = first_id;
    if ((out.tag != 0 || !out.value) && fallback_res_id != 0 && fallback_res_id != first_id) {
        out = orig_Resources_load_drawable(res, fallback_res_id);
        used_id = fallback_res_id;
    }

    if (out.tag == 0 && out.value) {
        std::vector<uint8_t> png;
        if (rules_store().load_png(file, &png)) {
            if (rules_store().debug_enabled()) {
                LOGI("vmono %s ok pkg=%s used=0x%08x file=%s bytes=%zu",
                     caller_tag, pkg.c_str(), used_id, file.c_str(), png.size());
            }
            attach_replaced_drawable(out.value, std::move(png));
        }
    } else if (rules_store().debug_enabled()) {
        LOGE("vmono %s fallback failed pkg=%s first=0x%08x fb=0x%08x tag=%u",
             caller_tag, pkg.c_str(), first_id, fallback_res_id, static_cast<unsigned>(out.tag));
    }
    return out;
}

RResultBox hook_Resources_get_drawable_for_density(void *res, uint32_t res_id, uint32_t density, void *theme) {
    VirtualMono vm;
    bool is_vmono = false;
    {
        std::lock_guard<std::mutex> lock(g_state_mu);
        auto it = g_virtual_mono.find(res_id);
        if (it != g_virtual_mono.end()) {
            vm = it->second;
            is_vmono = true;
        }
    }
    if (is_vmono) {
        return load_vmono_drawable_with_fallback(res, vm.pkg, vm.file, vm.fallback_res_id,
                                                 vm.fallback_res_id, "get_drawable_for_density");
    }
    RResultBox out = orig_Resources_get_drawable_for_density(res, res_id, density, theme);
    if (out.tag == 0 && out.value) {
        record_last_drawable_res(lookup_pkg_from_res(res), res_id);
    }
    maybe_replace_drawable(res, res_id, &out);
    return out;
}

RResultBox hook_Resources_load_drawable(void *res, uint32_t res_id) {
    VirtualMono vm;
    bool is_vmono = false;
    {
        std::lock_guard<std::mutex> lock(g_state_mu);
        auto it = g_virtual_mono.find(res_id);
        if (it != g_virtual_mono.end()) {
            vm = it->second;
            is_vmono = true;
        }
    }
    if (is_vmono) {
        return load_vmono_drawable_with_fallback(res, vm.pkg, vm.file, vm.fallback_res_id,
                                                 vm.fallback_res_id, "load_drawable");
    }
    RResultBox out = orig_Resources_load_drawable(res, res_id);
    if (out.tag == 0 && out.value) {
        record_last_drawable_res(lookup_pkg_from_res(res), res_id);
    }
    maybe_replace_drawable(res, res_id, &out);
    return out;
}

/**
 * Builds TypedArrayMeta for an active tracked AXMLParser and resolves its live
 * ArcInner<RwLock<ResourcesImpl>>* from either a Resources* handle or Theme*.
 */
bool prepare_obtain_attributes_meta(void *parser, void *direct_res, void *theme, TypedArrayMeta *meta) {
    if (!parser || !meta) return false;
    void *res_arc = direct_res ? *reinterpret_cast<void **>(direct_res) : nullptr;

    std::lock_guard<std::mutex> lock(g_state_mu);
    auto it = g_parser_state.find(parser);
    if (it == g_parser_state.end()) return false;

    if (!res_arc && theme) {
        auto tit = g_theme_to_res_arc.find(theme);
        if (tit != g_theme_to_res_arc.end()) res_arc = tit->second;
    }

    const ParserState &st = it->second;
    if ((st.synth_stage == 1 || st.in_monochrome) && st.virtual_mono_id != 0) {
        meta->is_vmono = true;
        meta->pkg = st.ctx.pkg;
        meta->mono_file = st.ctx.rule.mono_file;
        meta->virtual_id = st.virtual_mono_id;
        meta->fallback_res_id = st.ctx.res_id;
        meta->res_arc = res_arc;
    } else if (!st.ctx.pkg.empty()) {
        meta->pkg = st.ctx.pkg;
        meta->fallback_res_id = st.ctx.res_id;
        meta->res_arc = res_arc;
        if (st.in_foreground) {
            meta->in_foreground = true;
            meta->fg_override_file = layer_override_for_rule(st.ctx.rule, true, false, "");
        } else if (st.in_background) {
            meta->in_background = true;
            meta->bg_override_file = layer_override_for_rule(st.ctx.rule, false, true, rules_store().monet_bg_file());
        }
    }
    return true;
}

void finalize_obtain_attributes(const char *tag, void *parser, bool tracked, TypedArrayMeta meta, const RResultBox &out) {
    (void)tag;
    (void)parser;
    if (!tracked) return;
    if (out.tag == 0 && out.value && (!meta.pkg.empty() || meta.is_vmono)) {
        if (!meta.res_arc) {
            // TypedArray stores its cloned ArcInner<RwLock<ResourcesImpl>>* at +0x30.
            meta.res_arc = *reinterpret_cast<void **>(reinterpret_cast<uint8_t *>(out.value) + 0x30);
        }
        std::lock_guard<std::mutex> lock(g_state_mu);
        g_ta_meta[out.value] = std::move(meta);
    } else if (rules_store().debug_enabled() && meta.is_vmono) {
        LOGE("%s failed for vmono pkg=%s tag=%u",
             tag, meta.pkg.c_str(), static_cast<unsigned>(out.tag));
    }
}

RResultBox hook_Resources_obtain_attributes(void *res, void *parser, uint64_t a2, uint64_t a3) {
    TypedArrayMeta meta;
    bool tracked = prepare_obtain_attributes_meta(parser, res, nullptr, &meta);
    RResultBox out = orig_Resources_obtain_attributes(res, parser, a2, a3);
    finalize_obtain_attributes("Resources_obtain_attributes", parser, tracked, std::move(meta), out);
    return out;
}

RResultBox hook_Theme_obtain_styled_attributes(void *theme, void *parser, uint64_t a2, uint64_t a3) {
    TypedArrayMeta meta;
    bool tracked = prepare_obtain_attributes_meta(parser, nullptr, theme, &meta);
    RResultBox out = orig_Theme_obtain_styled_attributes(theme, parser, a2, a3);
    finalize_obtain_attributes("Theme_obtain_styled_attributes", parser, tracked, std::move(meta), out);
    return out;
}

RResultBox hook_Theme_obtain_styled_attributes_with_default_style(void *theme, void *parser, uint64_t a2,
                                                                  uint64_t a3, uint32_t def_attr, uint32_t def_res) {
    TypedArrayMeta meta;
    bool tracked = prepare_obtain_attributes_meta(parser, nullptr, theme, &meta);
    RResultBox out = orig_Theme_obtain_styled_attributes_with_default_style(theme, parser, a2, a3, def_attr, def_res);
    finalize_obtain_attributes("Theme_obtain_styled_attributes_def", parser, tracked, std::move(meta), out);
    return out;
}

bool is_vmono_ta(void *ta) {
    std::lock_guard<std::mutex> lock(g_state_mu);
    auto it = g_ta_meta.find(ta);
    return it != g_ta_meta.end() && it->second.is_vmono;
}

RResultBool hook_TypedArray_has_value(void *ta, int32_t index) {
    if (index == 0 && is_vmono_ta(ta)) {
        RResultBool r{};
        r.tag = 0;
        r.value = 1;
        return r;
    }
    return orig_TypedArray_has_value(ta, index);
}

RResultBool hook_TypedArray_has_value_or_empty(void *ta, int32_t index) {
    if (index == 0 && is_vmono_ta(ta)) {
        RResultBool r{};
        r.tag = 0;
        r.value = 1;
        return r;
    }
    return orig_TypedArray_has_value_or_empty(ta, index);
}

RResultI32 hook_TypedArray_get_index_count(void *ta) {
    if (is_vmono_ta(ta)) {
        RResultI32 r{};
        r.tag = 0;
        r.value = 1;
        return r;
    }
    return orig_TypedArray_get_index_count(ta);
}

RResultI32 hook_TypedArray_get_index(void *ta, int32_t at) {
    if (at == 0 && is_vmono_ta(ta)) {
        RResultI32 r{};
        r.tag = 0;
        r.value = 0;
        return r;
    }
    return orig_TypedArray_get_index(ta, at);
}

RResultI32 hook_TypedArray_get_type(void *ta, int32_t index) {
    if (index == 0 && is_vmono_ta(ta)) {
        RResultI32 r{};
        r.tag = 0;
        r.value = 1; // TypedValue.TYPE_REFERENCE
        return r;
    }
    return orig_TypedArray_get_type(ta, index);
}

RResultI32 hook_TypedArray_get_resource_id(void *ta, int32_t index, int32_t def_val) {
    TypedArrayMeta meta;
    bool has_meta = false;
    {
        std::lock_guard<std::mutex> lock(g_state_mu);
        auto it = g_ta_meta.find(ta);
        if (it != g_ta_meta.end()) {
            meta = it->second;
            has_meta = true;
        }
    }
    if (has_meta && meta.is_vmono && index == 0 && meta.virtual_id != 0) {
        RResultI32 r{};
        r.tag = 0;
        r.value = static_cast<int32_t>(meta.virtual_id);
        return r;
    }
    RResultI32 out = orig_TypedArray_get_resource_id(ta, index, def_val);
    if (has_meta && out.tag == 0 && out.value != 0 && index == 0 && !meta.pkg.empty()) {
        uint32_t rid = static_cast<uint32_t>(out.value);
        record_last_drawable_res(meta.pkg, rid);
        const std::string &ov = meta.in_foreground ? meta.fg_override_file
                                                   : (meta.in_background ? meta.bg_override_file : std::string());
        if (!ov.empty()) {
            std::lock_guard<std::mutex> lock(g_state_mu);
            g_res_png_override[res_key(meta.pkg, rid)] = ov;
        }
    }
    return out;
}

RResultBox hook_TypedArray_get_drawable_for_density(void *ta, int32_t index, int32_t density) {
    TypedArrayMeta meta;
    bool has_meta = false;
    {
        std::lock_guard<std::mutex> lock(g_state_mu);
        auto it = g_ta_meta.find(ta);
        if (it != g_ta_meta.end()) {
            meta = it->second;
            has_meta = true;
        }
    }

    if (has_meta && meta.is_vmono) {
        if (index == 0) {
            void *res_arc = meta.res_arc;
            return load_vmono_drawable_with_fallback(&res_arc, meta.pkg, meta.mono_file,
                                                     meta.fallback_res_id, meta.fallback_res_id,
                                                     "TypedArray_get_drawable_for_density");
        }
        if (rules_store().debug_enabled()) {
            LOGE("vmono TypedArray_get_drawable_for_density unexpected index=%d pkg=%s", index, meta.pkg.c_str());
        }
    }

    RResultBox out = orig_TypedArray_get_drawable_for_density(ta, index, density);
    if (has_meta && out.tag == 0 && out.value && index == 0 && !meta.pkg.empty()) {
        if (orig_TypedArray_get_resource_id) {
            RResultI32 rid = orig_TypedArray_get_resource_id(ta, index, 0);
            if (rid.tag == 0 && rid.value != 0) {
                record_last_drawable_res(meta.pkg, static_cast<uint32_t>(rid.value));
            }
        }
        const std::string &ov = meta.in_foreground ? meta.fg_override_file
                                                   : (meta.in_background ? meta.bg_override_file : std::string());
        if (!ov.empty()) {
            std::vector<uint8_t> png;
            if (rules_store().load_png(ov, &png)) {
                attach_replaced_drawable(out.value, std::move(png));
            }
        }
    }
    return out;
}

void hook_TypedArray_drop(void *ta) {
    if (ta) {
        std::lock_guard<std::mutex> lock(g_state_mu);
        g_ta_meta.erase(ta);
    }
    orig_TypedArray_drop(ta);
}

StrSlice hook_Drawable_get_type(void *drawable) {
    if (drawable) {
        void *arc = *reinterpret_cast<void **>(drawable);
        std::lock_guard<std::mutex> lock(g_state_mu);
        if (g_replaced_drawables.find(arc) != g_replaced_drawables.end()) {
            return StrSlice{"picture", 7};
        }
    }
    return orig_Drawable_get_type(drawable);
}

OptRString hook_Drawable_get_res_path(void *drawable) {
    if (drawable) {
        void *arc = *reinterpret_cast<void **>(drawable);
        std::lock_guard<std::mutex> lock(g_state_mu);
        if (g_replaced_drawables.find(arc) != g_replaced_drawables.end()) {
            OptRString r{};
            r.opt_tag = 1; // None: ensures replaced PNG isn't treated as XML by resPath
            return r;
        }
    }
    return orig_Drawable_get_res_path(drawable);
}

const SliceU8 *hook_Drawable_get_data(void *drawable) {
    if (drawable) {
        void *arc = *reinterpret_cast<void **>(drawable);
        std::lock_guard<std::mutex> lock(g_state_mu);
        auto it = g_replaced_drawables.find(arc);
        if (it != g_replaced_drawables.end()) {
            return &it->second.slice;
        }
    }
    return orig_Drawable_get_data(drawable);
}

uint8_t hook_Drawable_is_empty(void *drawable) {
    if (drawable) {
        void *arc = *reinterpret_cast<void **>(drawable);
        std::lock_guard<std::mutex> lock(g_state_mu);
        if (g_replaced_drawables.find(arc) != g_replaced_drawables.end()) return 0;
    }
    return orig_Drawable_is_empty(drawable);
}

uint8_t hook_Drawable_is_color_drawable(void *drawable) {
    if (drawable) {
        void *arc = *reinterpret_cast<void **>(drawable);
        std::lock_guard<std::mutex> lock(g_state_mu);
        if (g_replaced_drawables.find(arc) != g_replaced_drawables.end()) return 0;
    }
    return orig_Drawable_is_color_drawable(drawable);
}

void hook_Drawable_drop(void *drawable) {
    if (drawable) {
        void *arc = *reinterpret_cast<void **>(drawable);
        if (arc && *reinterpret_cast<uint64_t *>(arc) <= 1) {
            std::lock_guard<std::mutex> lock(g_state_mu);
            g_replaced_drawables.erase(arc);
        }
    }
    orig_Drawable_drop(drawable);
}

static const ZygiskNextAPI *g_zn_api = nullptr;
static std::atomic<bool> g_hooks_installed{false};
static bool g_frb_hooked = false;
static bool g_launcher_hooked = false;
static bool g_flutter_hooked = false;
static std::atomic<int> g_dlopen_log_count{0};
static std::mutex g_hook_init_mu;

static void *(*orig___loader_dlopen)(const char *filename, int flags, const void *caller_addr) = nullptr;
static void *(*orig___loader_android_dlopen_ext)(const char *filename, int flags, const void *extinfo,
                                                 const void *caller_addr) = nullptr;

bool try_install_frb_hooks(const char *trigger) {
    if (g_hooks_installed.load(std::memory_order_acquire)) return true;

    std::lock_guard<std::mutex> lock(g_hook_init_mu);
    if (g_hooks_installed.load(std::memory_order_acquire)) return true;

    ElfImage frb{};
    ElfImage launcher{};
    ElfImage flutter{};
    bool has_frb = find_loaded_elf("/libresources_frb.so", &frb) && frb.phdr != nullptr;
    bool has_launcher = find_loaded_elf("/libapp_launcher.so", &launcher) && launcher.phdr != nullptr;
    bool has_flutter = find_loaded_elf("/libhyper_os_flutter.so", &flutter) && flutter.phdr != nullptr;
    if (!has_frb && !has_launcher && !has_flutter) {
        return false;
    }

    rules_store().maybe_reload();

    if (!g_rust_alloc) {
        g_rust_alloc = reinterpret_cast<RustAllocFn>(
            find_elf_export("/libstd.dylib.so", "_RNvCs1MC5dvy6A6L_7___rustc12___rust_alloc"));
    }

    const GotHookSpec specs[] = {
        {"Resources_generate_from_pkg_name", reinterpret_cast<void *>(hook_Resources_generate_from_pkg_name),
         reinterpret_cast<void **>(&orig_Resources_generate_from_pkg_name)},
        {"Resources_drop", reinterpret_cast<void *>(hook_Resources_drop),
         reinterpret_cast<void **>(&orig_Resources_drop)},
        {"PackageManager_get_activity_info", reinterpret_cast<void *>(hook_PackageManager_get_activity_info),
         reinterpret_cast<void **>(&orig_PackageManager_get_activity_info)},
        {"ActivityInfo_drop", reinterpret_cast<void *>(hook_ActivityInfo_drop),
         reinterpret_cast<void **>(&orig_ActivityInfo_drop)},
        {"ActivityInfo_get_icon", reinterpret_cast<void *>(hook_ActivityInfo_get_icon),
         reinterpret_cast<void **>(&orig_ActivityInfo_get_icon)},
        {"PackageManager_get_application_info", reinterpret_cast<void *>(hook_PackageManager_get_application_info),
         reinterpret_cast<void **>(&orig_PackageManager_get_application_info)},
        {"ApplicationInfo_drop", reinterpret_cast<void *>(hook_ApplicationInfo_drop),
         reinterpret_cast<void **>(&orig_ApplicationInfo_drop)},
        {"ApplicationInfo_get_iconRes", reinterpret_cast<void *>(hook_ApplicationInfo_get_iconRes),
         reinterpret_cast<void **>(&orig_ApplicationInfo_get_iconRes)},
        {"Resources_get_xml", reinterpret_cast<void *>(hook_Resources_get_xml),
         reinterpret_cast<void **>(&orig_Resources_get_xml)},
        {"XmlBlock_get_xml_parser", reinterpret_cast<void *>(hook_XmlBlock_get_xml_parser),
         reinterpret_cast<void **>(&orig_XmlBlock_get_xml_parser)},
        {"AXMLParser_drop", reinterpret_cast<void *>(hook_AXMLParser_drop),
         reinterpret_cast<void **>(&orig_AXMLParser_drop)},
        {"AXMLParser_next", reinterpret_cast<void *>(hook_AXMLParser_next),
         reinterpret_cast<void **>(&orig_AXMLParser_next)},
        {"AXMLParser_next_tag", reinterpret_cast<void *>(hook_AXMLParser_next_tag),
         reinterpret_cast<void **>(&orig_AXMLParser_next_tag)},
        {"AXMLParser_next_token", reinterpret_cast<void *>(hook_AXMLParser_next_token),
         reinterpret_cast<void **>(&orig_AXMLParser_next_token)},
        {"AXMLParser_get_event_type", reinterpret_cast<void *>(hook_AXMLParser_get_event_type),
         reinterpret_cast<void **>(&orig_AXMLParser_get_event_type)},
        {"AXMLParser_get_depth", reinterpret_cast<void *>(hook_AXMLParser_get_depth),
         reinterpret_cast<void **>(&orig_AXMLParser_get_depth)},
        {"AXMLParser_get_name", reinterpret_cast<void *>(hook_AXMLParser_get_name),
         reinterpret_cast<void **>(&orig_AXMLParser_get_name)},
        {"AXMLParser_get_attribute_count", reinterpret_cast<void *>(hook_AXMLParser_get_attribute_count),
         reinterpret_cast<void **>(&orig_AXMLParser_get_attribute_count)},
        {"AXMLParser_get_attribute_name", reinterpret_cast<void *>(hook_AXMLParser_get_attribute_name),
         reinterpret_cast<void **>(&orig_AXMLParser_get_attribute_name)},
        {"AXMLParser_get_attribute_name_space", reinterpret_cast<void *>(hook_AXMLParser_get_attribute_name_space),
         reinterpret_cast<void **>(&orig_AXMLParser_get_attribute_name_space)},
        {"AXMLParser_get_attribute_name_resource", reinterpret_cast<void *>(hook_AXMLParser_get_attribute_name_resource),
         reinterpret_cast<void **>(&orig_AXMLParser_get_attribute_name_resource)},
        {"AXMLParser_get_attribute_resource_value", reinterpret_cast<void *>(hook_AXMLParser_get_attribute_resource_value),
         reinterpret_cast<void **>(&orig_AXMLParser_get_attribute_resource_value)},
        {"AXMLParser_get_attribute_resource_value_with_namespace", reinterpret_cast<void *>(hook_AXMLParser_get_attribute_resource_value_with_namespace),
         reinterpret_cast<void **>(&orig_AXMLParser_get_attribute_resource_value_with_namespace)},
        {"Resources_get_drawable_for_density", reinterpret_cast<void *>(hook_Resources_get_drawable_for_density),
         reinterpret_cast<void **>(&orig_Resources_get_drawable_for_density)},
        {"Resources_load_drawable", reinterpret_cast<void *>(hook_Resources_load_drawable),
         reinterpret_cast<void **>(&orig_Resources_load_drawable)},
        {"Resources_new_theme", reinterpret_cast<void *>(hook_Resources_new_theme),
         reinterpret_cast<void **>(&orig_Resources_new_theme)},
        {"Theme_drop", reinterpret_cast<void *>(hook_Theme_drop),
         reinterpret_cast<void **>(&orig_Theme_drop)},
        {"Resources_obtain_attributes", reinterpret_cast<void *>(hook_Resources_obtain_attributes),
         reinterpret_cast<void **>(&orig_Resources_obtain_attributes)},
        {"Theme_obtain_styled_attributes", reinterpret_cast<void *>(hook_Theme_obtain_styled_attributes),
         reinterpret_cast<void **>(&orig_Theme_obtain_styled_attributes)},
        {"Theme_obtain_styled_attributes_with_default_style", reinterpret_cast<void *>(hook_Theme_obtain_styled_attributes_with_default_style),
         reinterpret_cast<void **>(&orig_Theme_obtain_styled_attributes_with_default_style)},
        {"TypedArray_has_value", reinterpret_cast<void *>(hook_TypedArray_has_value),
         reinterpret_cast<void **>(&orig_TypedArray_has_value)},
        {"TypedArray_has_value_or_empty", reinterpret_cast<void *>(hook_TypedArray_has_value_or_empty),
         reinterpret_cast<void **>(&orig_TypedArray_has_value_or_empty)},
        {"TypedArray_get_index_count", reinterpret_cast<void *>(hook_TypedArray_get_index_count),
         reinterpret_cast<void **>(&orig_TypedArray_get_index_count)},
        {"TypedArray_get_index", reinterpret_cast<void *>(hook_TypedArray_get_index),
         reinterpret_cast<void **>(&orig_TypedArray_get_index)},
        {"TypedArray_get_type", reinterpret_cast<void *>(hook_TypedArray_get_type),
         reinterpret_cast<void **>(&orig_TypedArray_get_type)},
        {"TypedArray_get_resource_id", reinterpret_cast<void *>(hook_TypedArray_get_resource_id),
         reinterpret_cast<void **>(&orig_TypedArray_get_resource_id)},
        {"TypedArray_get_drawable_for_density", reinterpret_cast<void *>(hook_TypedArray_get_drawable_for_density),
         reinterpret_cast<void **>(&orig_TypedArray_get_drawable_for_density)},
        {"TypedArray_drop", reinterpret_cast<void *>(hook_TypedArray_drop),
         reinterpret_cast<void **>(&orig_TypedArray_drop)},
        {"Drawable_get_type", reinterpret_cast<void *>(hook_Drawable_get_type),
         reinterpret_cast<void **>(&orig_Drawable_get_type)},
        {"Drawable_get_res_path", reinterpret_cast<void *>(hook_Drawable_get_res_path),
         reinterpret_cast<void **>(&orig_Drawable_get_res_path)},
        {"Drawable_get_data", reinterpret_cast<void *>(hook_Drawable_get_data),
         reinterpret_cast<void **>(&orig_Drawable_get_data)},
        {"Drawable_is_empty", reinterpret_cast<void *>(hook_Drawable_is_empty),
         reinterpret_cast<void **>(&orig_Drawable_is_empty)},
        {"Drawable_is_color_drawable", reinterpret_cast<void *>(hook_Drawable_is_color_drawable),
         reinterpret_cast<void **>(&orig_Drawable_is_color_drawable)},
        {"Drawable_drop", reinterpret_cast<void *>(hook_Drawable_drop),
         reinterpret_cast<void **>(&orig_Drawable_drop)},
    };

    const GotHookSpec fs_specs[] = {
        {"open", reinterpret_cast<void *>(hook_open), reinterpret_cast<void **>(&orig_open)},
        {"open64", reinterpret_cast<void *>(hook_open64), reinterpret_cast<void **>(&orig_open64)},
        {"openat", reinterpret_cast<void *>(hook_openat), reinterpret_cast<void **>(&orig_openat)},
        {"openat64", reinterpret_cast<void *>(hook_openat64), reinterpret_cast<void **>(&orig_openat64)},
        {"fopen", reinterpret_cast<void *>(hook_fopen), reinterpret_cast<void **>(&orig_fopen)},
        {"stat", reinterpret_cast<void *>(hook_stat), reinterpret_cast<void **>(&orig_stat)},
        {"stat64", reinterpret_cast<void *>(hook_stat64), reinterpret_cast<void **>(&orig_stat64)},
        {"lstat", reinterpret_cast<void *>(hook_lstat), reinterpret_cast<void **>(&orig_lstat)},
        {"access", reinterpret_cast<void *>(hook_access), reinterpret_cast<void **>(&orig_access)},
        {"faccessat", reinterpret_cast<void *>(hook_faccessat), reinterpret_cast<void **>(&orig_faccessat)},
    };
    size_t fs_total = sizeof(fs_specs) / sizeof(fs_specs[0]);

    size_t total = sizeof(specs) / sizeof(specs[0]);
    size_t hooked_frb = 0;
    size_t hooked_launcher = 0;
    size_t hooked_flutter = 0;
    if (has_flutter && !g_flutter_hooked) {
        hooked_flutter = patch_elf_got_plt(flutter, fs_specs, fs_total);
        if (hooked_flutter > 0) g_flutter_hooked = true;
    }
    if (has_frb && !g_frb_hooked) {
        hooked_frb = patch_elf_got_plt(frb, specs, total);
        patch_elf_got_plt(frb, fs_specs, fs_total);
        if (hooked_frb > 0) g_frb_hooked = true;
    }
    if (has_launcher && !g_launcher_hooked) {
        hooked_launcher = patch_elf_got_plt(launcher, specs, total);
        patch_elf_got_plt(launcher, fs_specs, fs_total);
        if (hooked_launcher > 0) g_launcher_hooked = true;
    }
    if (!g_frb_hooked && !g_launcher_hooked && !g_flutter_hooked) return false;

    if (g_frb_hooked && g_launcher_hooked && g_flutter_hooked) {
        g_hooks_installed.store(true, std::memory_order_release);
    }
    rules_store().write_status(getpid(), MODULE_VERSION, g_frb_hooked ? "ok" : "waiting", "");
    rules_store().log_line("trigger=%s pid=%d frb=%zu/%zu(%d) launcher=%zu/%zu(%d) flutter=%zu(%d)",
                           trigger, getpid(), hooked_frb, total, g_frb_hooked ? 1 : 0,
                           hooked_launcher, total, g_launcher_hooked ? 1 : 0,
                           hooked_flutter, g_flutter_hooked ? 1 : 0);
    LOGI("trigger=%s pid=%d frb=%zu/%zu(%d) launcher=%zu/%zu(%d) flutter=%zu(%d)",
         trigger, getpid(), hooked_frb, total, g_frb_hooked ? 1 : 0,
         hooked_launcher, total, g_launcher_hooked ? 1 : 0,
         hooked_flutter, g_flutter_hooked ? 1 : 0);
    return g_hooks_installed.load(std::memory_order_acquire);
}

void maybe_hook_after_dlopen(const char *caller, const char *filename, void *handle) {
    if (!handle || g_hooks_installed.load(std::memory_order_acquire)) return;
    int cnt = g_dlopen_log_count.fetch_add(1, std::memory_order_relaxed);
    if (cnt < 30) {
        LOGI("%s(%s) -> %p", caller, filename ? filename : "(null)", handle);
    }
    if (!filename ||
        std::strstr(filename, "resources_frb") ||
        std::strstr(filename, "app_launcher") ||
        std::strstr(filename, "hyper_os_flutter") ||
        std::strstr(filename, "base.apk") ||
        std::strstr(filename, "MiuiHome")) {
        try_install_frb_hooks(caller);
    }
}

void *hook___loader_dlopen(const char *filename, int flags, const void *caller_addr) {
    void *handle = orig___loader_dlopen ? orig___loader_dlopen(filename, flags, caller_addr) : nullptr;
    maybe_hook_after_dlopen("__loader_dlopen", filename, handle);
    return handle;
}

void *hook___loader_android_dlopen_ext(const char *filename, int flags, const void *extinfo,
                                      const void *caller_addr) {
    void *handle = orig___loader_android_dlopen_ext
        ? orig___loader_android_dlopen_ext(filename, flags, extinfo, caller_addr)
        : nullptr;
    maybe_hook_after_dlopen("__loader_android_dlopen_ext", filename, handle);
    return handle;
}

void install_dlopen_hooks() {
    void *libdl_base = nullptr;
    if (g_zn_api && g_zn_api->newSymbolResolver && g_zn_api->getBaseAddress && g_zn_api->freeSymbolResolver) {
        ZnSymbolResolver *res = g_zn_api->newSymbolResolver("libdl.so", nullptr);
        if (res) {
            libdl_base = g_zn_api->getBaseAddress(res);
            g_zn_api->freeSymbolResolver(res);
        }
    }

    int r1 = ZN_FAILED;
    int r2 = ZN_FAILED;
    if (g_zn_api && g_zn_api->pltHook && libdl_base) {
        r1 = g_zn_api->pltHook(libdl_base, "__loader_dlopen",
                               reinterpret_cast<void *>(hook___loader_dlopen),
                               reinterpret_cast<void **>(&orig___loader_dlopen));
        r2 = g_zn_api->pltHook(libdl_base, "__loader_android_dlopen_ext",
                               reinterpret_cast<void *>(hook___loader_android_dlopen_ext),
                               reinterpret_cast<void **>(&orig___loader_android_dlopen_ext));
    }

    if (r1 != ZN_SUCCESS || r2 != ZN_SUCCESS) {
        ElfImage libdl_img{};
        if (find_loaded_elf("/libdl.so", &libdl_img)) {
            const GotHookSpec dl_specs[] = {
                {"__loader_dlopen", reinterpret_cast<void *>(hook___loader_dlopen),
                 reinterpret_cast<void **>(&orig___loader_dlopen)},
                {"__loader_android_dlopen_ext", reinterpret_cast<void *>(hook___loader_android_dlopen_ext),
                 reinterpret_cast<void **>(&orig___loader_android_dlopen_ext)},
            };
            size_t patched = patch_elf_got_plt(libdl_img, dl_specs, 2);
            LOGI("fallback patch_elf_got_plt(libdl.so) patched=%zu", patched);
        } else {
            LOGE("libdl.so not found in dl_iterate_phdr");
        }
    } else {
        LOGI("zn pltHook(libdl.so) ok: dlopen=%d ext=%d base=%p", r1, r2, libdl_base);
    }
}

void on_hyos_app_specialized(const struct ZnHyosAppSpecializeArgs *args) {
    if (!args || !args->package_name) return;
    if (std::strcmp(args->package_name, TARGET_PROCESS) != 0) return;

#ifndef HOMETINT_CORE_ONLY
    if (access(HOT_CORE_PATH, R_OK) == 0) {
        void *handle = dlopen(HOT_CORE_PATH, RTLD_NOW);
        if (handle) {
            using CoreFn = void (*)(const struct ZygiskNextAPI *, const struct ZnHyosAppSpecializeArgs *);
            auto fn = reinterpret_cast<CoreFn>(dlsym(handle, "hometint_core_enter"));
            if (fn) {
                LOGI("loaded hot core %s", HOT_CORE_PATH);
                fn(g_zn_api, args);
                return;
            }
            LOGE("hot core missing hometint_core_enter");
            rules_store().log_line("hot core missing hometint_core_enter");
        } else {
            const char *err = dlerror();
            LOGE("dlopen(%s) failed: %s", HOT_CORE_PATH, err ? err : "unknown");
            rules_store().log_line("dlopen(%s) failed: %s", HOT_CORE_PATH, err ? err : "unknown");
        }
    }
#endif

    LOGI("onAppSpecialized pid=%d pkg=%s proc=%s se=%s",
         getpid(),
         args->package_name,
         args->process_name ? args->process_name : "",
         args->se_info ? args->se_info : "");

    rules_store().write_status(getpid(), MODULE_VERSION, "waiting", "waiting for libresources_frb.so");
    if (try_install_frb_hooks("onAppSpecialized")) {
        return;
    }
    install_dlopen_hooks();
}

#ifndef HOMETINT_CORE_ONLY
const struct ZygiskNextHyosModule g_hyos_module = {
    .target_api_version = ZYGISK_NEXT_HYOS_API_VERSION,
    .onAppSpecialized = on_hyos_app_specialized,
};

void on_zn_module_loaded(void *, const struct ZygiskNextAPI *api) {
    g_zn_api = api;
    LOGI("onModuleLoaded pid=%d api=%p", getpid(), api);
    if (!api || !api->getRuntime) {
        LOGE("ZygiskNextAPI::getRuntime missing");
        return;
    }
    const struct ZygiskNextRuntime *runtime = api->getRuntime();
    if (!runtime) {
        LOGI("getRuntime() returned nullptr in pid=%d", getpid());
        return;
    }
    LOGI("runtime type=%d api_version=%d", static_cast<int>(runtime->type), runtime->api_version);
    if (runtime->type != ZN_RUNTIME_HYOS || runtime->api_version < ZYGISK_NEXT_HYOS_API_VERSION) {
        LOGE("unsupported runtime type=%d version=%d", static_cast<int>(runtime->type), runtime->api_version);
        return;
    }
    int rc = runtime->registerModule(&g_hyos_module);
    LOGI("registerModule(HYOS) rc=%d", rc);
}

void install_hooks_worker() {
    for (int i = 0; i < 1500; ++i) {
        if (try_install_frb_hooks("zygisk_worker")) return;
        usleep(10000);
    }
    rules_store().write_status(getpid(), MODULE_VERSION, "error", "libresources_frb.so not loaded");
    rules_store().log_line("libresources_frb.so not loaded within timeout");
}
#endif

} // namespace

#ifndef HOMETINT_CORE_ONLY
class HomeTintModule : public zygisk::ModuleBase {
public:
    void onLoad(zygisk::Api *api, JNIEnv *env) override {
        api_ = api;
        env_ = env;
    }

    void preAppSpecialize(zygisk::AppSpecializeArgs *args) override {
        if (!args || !args->nice_name) {
            api_->setOption(zygisk::DLCLOSE_MODULE_LIBRARY);
            return;
        }
        const char *name = env_->GetStringUTFChars(args->nice_name, nullptr);
        bool match = (name != nullptr && std::strcmp(name, TARGET_PROCESS) == 0);
        if (name) env_->ReleaseStringUTFChars(args->nice_name, name);
        if (!match) {
            api_->setOption(zygisk::DLCLOSE_MODULE_LIBRARY);
            return;
        }
        is_target_ = true;
    }

    void postAppSpecialize(const zygisk::AppSpecializeArgs *) override {
        if (!is_target_) return;
        std::thread(install_hooks_worker).detach();
    }

private:
    zygisk::Api *api_ = nullptr;
    JNIEnv *env_ = nullptr;
    bool is_target_ = false;
};
#endif

} // namespace hometint

#ifdef HOMETINT_CORE_ONLY
extern "C" __attribute__((visibility("default"), used)) void hometint_core_enter(
    const struct ZygiskNextAPI *api, const struct ZnHyosAppSpecializeArgs *args) {
    hometint::g_zn_api = api;
    hometint::on_hyos_app_specialized(args);
}
#else
REGISTER_ZYGISK_MODULE(hometint::HomeTintModule)

extern "C" __attribute__((visibility("default"), used)) struct ZygiskNextModule zn_module = {
    .target_api_version = ZYGISK_NEXT_API_VERSION,
    .onModuleLoaded = hometint::on_zn_module_loaded,
};
#endif
