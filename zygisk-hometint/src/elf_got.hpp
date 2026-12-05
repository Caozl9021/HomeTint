#pragma once

#include <cstddef>
#include <cstdint>
#include <string_view>

namespace hometint {

struct GotHookSpec {
    const char *symbol;
    void *replacement;
    void **original_out;
};

struct ElfImage {
    uintptr_t bias = 0;
    const void *phdr = nullptr;
    size_t phnum = 0;
};

// Finds the loaded shared object whose path ends with `suffix` (e.g. "/libresources_frb.so").
bool find_loaded_elf(std::string_view suffix, ElfImage *out);

// Patches `.rela.plt` / `.got.plt` entries for `specs[0..count)` in `img`.
// Returns the number of entries successfully hooked.
size_t patch_elf_got_plt(const ElfImage &img, const GotHookSpec *specs, size_t count);

// Resolves a dynamic symbol from any currently loaded ELF whose path ends with `suffix`.
void *find_elf_export(std::string_view suffix, const char *symbol);

} // namespace hometint
