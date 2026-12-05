#include "rules_store.hpp"

#include <android/log.h>
#include <cerrno>
#include <cstdarg>
#include <cstdio>
#include <cstring>
#include <fcntl.h>
#include <sys/stat.h>
#include <time.h>
#include <unistd.h>

namespace hometint {

namespace {

long long monotonic_ns() {
    struct timespec ts{};
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return static_cast<long long>(ts.tv_sec) * 1000000000LL + ts.tv_nsec;
}

bool safe_filename(const std::string &name) {
    if (name.empty() || name.size() > 96) return false;
    for (char c : name) {
        bool ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '.';
        if (!ok) return false;
    }
    return name.find("..") == std::string::npos;
}

} // namespace

RulesStore &rules_store() {
    static RulesStore inst;
    return inst;
}

void RulesStore::maybe_reload() {
    std::lock_guard<std::mutex> lock(mu_);
    long long now = monotonic_ns();
    if (now - last_check_ns_ < 500000000LL) return;
    last_check_ns_ = now;

    struct stat st{};
    if (stat(RULES_PATH, &st) != 0) return;
    long long mtime_ns = static_cast<long long>(st.st_mtim.tv_sec) * 1000000000LL + st.st_mtim.tv_nsec;
    if (mtime_ns == last_mtime_ns_) return;

    FILE *fp = std::fopen(RULES_PATH, "re");
    if (!fp) return;

    std::unordered_map<std::string, IconRule> next;
    bool next_debug = false;
    std::string next_monet_bg;
    char line[1024];
    while (std::fgets(line, sizeof(line), fp)) {
        size_t n = std::strlen(line);
        while (n > 0 && (line[n - 1] == '\n' || line[n - 1] == '\r')) line[--n] = '\0';
        if (n == 0) continue;
        if (line[0] == '#') {
            if (std::strncmp(line, "#debug=", 7) == 0) {
                next_debug = (line[7] == '1');
            } else if (std::strncmp(line, "#monet_bg=", 10) == 0) {
                next_monet_bg.assign(line + 10);
            }
            continue;
        }
        // Format: target|mode|monoFile|colorFile[|monetFgFile[|monetCompFile]]
        std::string s(line, n);
        size_t p1 = s.find('|');
        size_t p2 = p1 == std::string::npos ? std::string::npos : s.find('|', p1 + 1);
        size_t p3 = p2 == std::string::npos ? std::string::npos : s.find('|', p2 + 1);
        if (p1 == std::string::npos || p2 == std::string::npos || p3 == std::string::npos) continue;
        std::string target = s.substr(0, p1);
        if (p2 <= p1 + 1) continue;
        char mode = s[p1 + 1];
        std::string mono = s.substr(p2 + 1, p3 - (p2 + 1));
        size_t p4 = s.find('|', p3 + 1);
        std::string color = (p4 == std::string::npos) ? s.substr(p3 + 1) : s.substr(p3 + 1, p4 - (p3 + 1));
        std::string monet_fg, monet_comp;
        if (p4 != std::string::npos) {
            size_t p5 = s.find('|', p4 + 1);
            if (p5 == std::string::npos) {
                monet_fg = s.substr(p4 + 1);
            } else {
                monet_fg = s.substr(p4 + 1, p5 - (p4 + 1));
                monet_comp = s.substr(p5 + 1);
            }
        }
        next[std::move(target)] = IconRule{mode, std::move(mono), std::move(color),
                                           std::move(monet_fg), std::move(monet_comp)};
    }
    std::fclose(fp);

    has_rules_.store(!next.empty(), std::memory_order_relaxed);
    rules_ = std::move(next);
    monet_bg_file_ = std::move(next_monet_bg);
    debug_.store(next_debug, std::memory_order_relaxed);
    last_mtime_ns_ = mtime_ns;
    // Clear cached PNGs lazily if config changed so unused icons don't accumulate.
    if (png_cache_.size() > 512) png_cache_.clear();
}

std::string RulesStore::monet_bg_file() {
    std::lock_guard<std::mutex> lock(mu_);
    return monet_bg_file_;
}

bool RulesStore::find_rule(const std::string &pkg, const std::string &act, IconRule *out) {
    maybe_reload();
    std::lock_guard<std::mutex> lock(mu_);
    if (!act.empty()) {
        auto it = rules_.find(pkg + "/" + act);
        if (it != rules_.end()) {
            *out = it->second;
            return true;
        }
    }
    auto it = rules_.find(pkg);
    if (it != rules_.end()) {
        *out = it->second;
        return true;
    }
    return false;
}

bool RulesStore::load_png(const std::string &filename, std::vector<uint8_t> *out) {
    if (!safe_filename(filename)) return false;
    {
        std::lock_guard<std::mutex> lock(mu_);
        auto it = png_cache_.find(filename);
        if (it != png_cache_.end()) {
            *out = it->second;
            return true;
        }
    }
    std::string path = std::string(FILES_DIR) + "/" + filename;
    int fd = open(path.c_str(), O_RDONLY | O_CLOEXEC);
    if (fd < 0) return false;
    struct stat st{};
    if (fstat(fd, &st) != 0 || st.st_size <= 0 || st.st_size > (4 << 20)) {
        close(fd);
        return false;
    }
    std::vector<uint8_t> buf(static_cast<size_t>(st.st_size));
    size_t off = 0;
    while (off < buf.size()) {
        ssize_t r = read(fd, buf.data() + off, buf.size() - off);
        if (r <= 0) break;
        off += static_cast<size_t>(r);
    }
    close(fd);
    if (off != buf.size()) return false;

    std::lock_guard<std::mutex> lock(mu_);
    png_cache_[filename] = buf;
    *out = std::move(buf);
    return true;
}

void RulesStore::write_status(int pid, const char *version, const char *hooks, const char *err) {
    if (mkdir(BASE_DIR, 0755) != 0 && errno != EEXIST) {
        __android_log_print(ANDROID_LOG_ERROR, "HomeTintZN", "mkdir(%s) failed: %s", BASE_DIR, std::strerror(errno));
    }
    std::string tmp = std::string(STATUS_PATH) + ".tmp";
    FILE *fp = std::fopen(tmp.c_str(), "we");
    if (!fp) {
        __android_log_print(ANDROID_LOG_ERROR, "HomeTintZN", "fopen(%s) failed: %s", tmp.c_str(), std::strerror(errno));
        return;
    }
    std::fprintf(fp, "pid=%d\nversion=%s\nhooks=%s\n", pid, version ? version : "", hooks ? hooks : "");
    if (err && err[0]) std::fprintf(fp, "error=%s\n", err);
    std::fclose(fp);
    if (std::rename(tmp.c_str(), STATUS_PATH) != 0) {
        __android_log_print(ANDROID_LOG_ERROR, "HomeTintZN", "rename(%s) failed: %s", STATUS_PATH, std::strerror(errno));
    }
}

void RulesStore::log_line(const char *fmt, ...) {
    if (mkdir(BASE_DIR, 0755) != 0 && errno != EEXIST) {
        __android_log_print(ANDROID_LOG_ERROR, "HomeTintZN", "mkdir(%s) failed: %s", BASE_DIR, std::strerror(errno));
    }
    FILE *fp = std::fopen(LOG_PATH, "ae");
    if (!fp) {
        __android_log_print(ANDROID_LOG_ERROR, "HomeTintZN", "fopen(%s) failed: %s", LOG_PATH, std::strerror(errno));
        return;
    }
    struct timespec ts{};
    clock_gettime(CLOCK_REALTIME, &ts);
    std::fprintf(fp, "[%lld.%03ld] ", static_cast<long long>(ts.tv_sec), ts.tv_nsec / 1000000L);
    va_list ap;
    va_start(ap, fmt);
    std::vfprintf(fp, fmt, ap);
    va_end(ap);
    std::fputc('\n', fp);
    std::fclose(fp);
}

} // namespace hometint
