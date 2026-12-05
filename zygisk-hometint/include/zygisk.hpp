#pragma once

#include <jni.h>
#include <sys/types.h>

#define ZYGISK_API_VERSION 4

namespace zygisk {

struct Api;
class AppSpecializeArgs;
class ServerSpecializeArgs;

class ModuleBase {
public:
    virtual void onLoad([[maybe_unused]] Api *api, [[maybe_unused]] JNIEnv *env) {}
    virtual void preAppSpecialize([[maybe_unused]] AppSpecializeArgs *args) {}
    virtual void postAppSpecialize([[maybe_unused]] const AppSpecializeArgs *args) {}
    virtual void preServerSpecialize([[maybe_unused]] ServerSpecializeArgs *args) {}
    virtual void postServerSpecialize([[maybe_unused]] const ServerSpecializeArgs *args) {}
};

class AppSpecializeArgs {
public:
    jint &uid;
    jint &gid;
    jintArray &gids;
    jint &runtime_flags;
    jobjectArray &rlimits;
    jint &mount_external;
    jstring &se_info;
    jstring &nice_name;
    jstring &instruction_set;
    jstring &app_data_dir;

    jintArray *const fds_to_ignore;
    jboolean *const is_child_zygote;
    jboolean *const is_top_app;
    jobjectArray *const pkg_data_info_list;
    jobjectArray *const whitelisted_data_info_list;
    jboolean *const mount_data_dirs;
    jboolean *const mount_storage_dirs;

    AppSpecializeArgs() = delete;
};

class ServerSpecializeArgs {
public:
    jint &uid;
    jint &gid;
    jintArray &gids;
    jint &runtime_flags;
    jlong &permitted_capabilities;
    jlong &effective_capabilities;

    ServerSpecializeArgs() = delete;
};

enum Option : int {
    FORCE_DENYLIST_UNMOUNT = 0,
    DLCLOSE_MODULE_LIBRARY = 1
};

enum StateFlag : uint32_t {
    PROCESS_GRANTED_ROOT = (1u << 0),
    PROCESS_ON_DENYLIST = (1u << 1),
};

namespace internal {
struct api_table {
    void *impl;
    bool (*registerModule)(api_table *, long *);
    void (*hookJniNativeMethods)(JNIEnv *, const char *, JNINativeMethod *, int);
    void (*pltHookRegister)(dev_t, ino_t, const char *, void *, void **);
    bool (*exemptFd)(int);
    bool (*pltHookCommit)();
    int (*connectCompanion)(void *);
    void (*setOption)(void *, Option);
    int (*getModuleDir)(void *);
    uint32_t (*getFlags)(void *);
};
template <class T>
inline void entry_tpl(api_table *, JNIEnv *);
} // namespace internal

struct Api {
    void hookJniNativeMethods(JNIEnv *env, const char *className, JNINativeMethod *methods, int numMethods) {
        tbl->hookJniNativeMethods(env, className, methods, numMethods);
    }
    void pltHookRegister(dev_t dev, ino_t inode, const char *symbol, void *newFunc, void **oldFunc) {
        tbl->pltHookRegister(dev, inode, symbol, newFunc, oldFunc);
    }
    bool exemptFd(int fd) { return tbl->exemptFd(fd); }
    bool pltHookCommit() { return tbl->pltHookCommit(); }
    int connectCompanion() { return tbl->connectCompanion(tbl->impl); }
    void setOption(Option opt) { tbl->setOption(tbl->impl, opt); }
    int getModuleDir() { return tbl->getModuleDir(tbl->impl); }
    uint32_t getFlags() { return tbl->getFlags(tbl->impl); }

private:
    internal::api_table *tbl;
    template <class T>
    friend void internal::entry_tpl(internal::api_table *, JNIEnv *);
};

namespace internal {
template <class T>
struct module_abi_v4 {
    long api_version = ZYGISK_API_VERSION;
    T *impl = nullptr;
    void (*preAppSpecialize)(T *, AppSpecializeArgs *) = nullptr;
    void (*postAppSpecialize)(T *, const AppSpecializeArgs *) = nullptr;
    void (*preServerSpecialize)(T *, ServerSpecializeArgs *) = nullptr;
    void (*postServerSpecialize)(T *, const ServerSpecializeArgs *) = nullptr;
};

inline Api g_api{};
template <class T>
inline module_abi_v4<T> g_abi{};
template <class T>
inline T g_module{};

template <class T>
inline void entry_tpl(api_table *tbl, JNIEnv *env) {
    g_api.tbl = tbl;
    g_abi<T>.impl = &g_module<T>;
    g_abi<T>.preAppSpecialize = [](T *m, AppSpecializeArgs *a) { m->preAppSpecialize(a); };
    g_abi<T>.postAppSpecialize = [](T *m, const AppSpecializeArgs *a) { m->postAppSpecialize(a); };
    g_abi<T>.preServerSpecialize = [](T *m, ServerSpecializeArgs *a) { m->preServerSpecialize(a); };
    g_abi<T>.postServerSpecialize = [](T *m, const ServerSpecializeArgs *a) { m->postServerSpecialize(a); };
    if (tbl->registerModule(tbl, &g_abi<T>.api_version)) {
        g_module<T>.onLoad(&g_api, env);
    }
}
} // namespace internal

} // namespace zygisk

#define REGISTER_ZYGISK_MODULE(clazz)                                                               \
    extern "C" [[gnu::visibility("default")]]                                                       \
    void zygisk_module_entry(zygisk::internal::api_table *tbl, JNIEnv *env) {                       \
        zygisk::internal::entry_tpl<clazz>(tbl, env);                                               \
    }
