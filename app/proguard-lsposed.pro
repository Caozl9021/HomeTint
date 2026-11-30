# The LSPosed edition's module (libxposed API 102, from the libxposed/api README).
-dontwarn io.github.libxposed.annotation.**
# Readable stack traces from the launcher process (names only; code is still shrunk and optimised).
-keepnames class moe.shiomi.hometint.hook.** { *; }
-keepnames class moe.shiomi.hometint.core.** { *; }
-adaptresourcefilecontents META-INF/xposed/java_init.list
-keep,allowoptimization,allowobfuscation public class * extends io.github.libxposed.api.XposedModule {
    public <init>();
}

# The hook reaches launcher internals by name only; nothing of ours is looked up reflectively.
-dontwarn de.robv.android.xposed.**
