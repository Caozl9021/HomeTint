#pragma once

#include <atomic>
#include <cstdint>
#include <mutex>
#include <string>
#include <unordered_map>
#include <vector>

namespace hometint {

struct IconRule {
    // 'M': mono/Monet override, 'O': suppress mono (Original), 'C': color override,
    // 'B': suppress mono + color override, 'X': mono/Monet + color override
    char mode = '-';
    std::string mono_file;
    std::string color_file;
    std::string monet_fg_file;
    std::string monet_comp_file;
};

class RulesStore {
public:
    static constexpr const char *BASE_DIR = "/data/user_de/0/com.miui.home/files/hometint";
    static constexpr const char *RULES_PATH = "/data/user_de/0/com.miui.home/files/hometint/rules.txt";
    static constexpr const char *FILES_DIR = "/data/user_de/0/com.miui.home/files/hometint/files";
    static constexpr const char *STATUS_PATH = "/data/user_de/0/com.miui.home/files/hometint/status.txt";
    static constexpr const char *LOG_PATH = "/data/user_de/0/com.miui.home/files/hometint/hook.log";

    // Reloads rules.txt if file mtime changed (throttled to at most once per ~500ms).
    void maybe_reload();

    bool find_rule(const std::string &pkg, const std::string &act, IconRule *out);
    bool load_png(const std::string &filename, std::vector<uint8_t> *out);
    bool debug_enabled() const { return debug_.load(std::memory_order_relaxed); }
    bool has_rules() const { return has_rules_.load(std::memory_order_relaxed); }
    std::string monet_bg_file();

    void write_status(int pid, const char *version, const char *hooks, const char *err);
    void log_line(const char *fmt, ...) __attribute__((format(printf, 2, 3)));

private:
    std::mutex mu_;
    long long last_check_ns_ = 0;
    long long last_mtime_ns_ = -1;
    std::atomic<bool> debug_{false};
    std::atomic<bool> has_rules_{false};
    std::string monet_bg_file_;
    std::unordered_map<std::string, IconRule> rules_;
    std::unordered_map<std::string, std::vector<uint8_t>> png_cache_;
};

RulesStore &rules_store();

} // namespace hometint
