#include "elf_got.hpp"

#include <cstring>
#include <elf.h>
#include <link.h>
#include <sys/mman.h>
#include <unistd.h>

namespace hometint {

namespace {

bool ends_with(const char *s, std::string_view suffix) {
    if (!s) return false;
    std::string_view sv(s);
    if (sv.size() >= suffix.size() && sv.substr(sv.size() - suffix.size()) == suffix) {
        return true;
    }
    if (!suffix.empty() && suffix.front() == '/' && sv == suffix.substr(1)) {
        return true;
    }
    return false;
}

const ElfW(Dyn) *find_dynamic(const ElfImage &img) {
    const auto *ph = static_cast<const ElfW(Phdr) *>(img.phdr);
    for (size_t i = 0; i < img.phnum; ++i) {
        if (ph[i].p_type == PT_DYNAMIC) {
            return reinterpret_cast<const ElfW(Dyn) *>(img.bias + ph[i].p_vaddr);
        }
    }
    return nullptr;
}

bool make_writable_and_swap(uintptr_t slot_addr, void *new_fn, void **old_fn) {
    const size_t page_size = static_cast<size_t>(sysconf(_SC_PAGESIZE));
    const uintptr_t page = slot_addr & ~(page_size - 1);
    if (mprotect(reinterpret_cast<void *>(page), page_size, PROT_READ | PROT_WRITE) != 0) {
        return false;
    }
    auto *slot = reinterpret_cast<void **>(slot_addr);
    if (old_fn) *old_fn = *slot;
    *slot = new_fn;
    __builtin___clear_cache(reinterpret_cast<char *>(slot_addr), reinterpret_cast<char *>(slot_addr + sizeof(void *)));
    return true;
}

} // namespace

bool find_loaded_elf(std::string_view suffix, ElfImage *out) {
    struct Ctx {
        std::string_view suffix;
        ElfImage *out;
        bool found = false;
    } ctx{suffix, out, false};

    dl_iterate_phdr(
        [](struct dl_phdr_info *info, size_t, void *data) -> int {
            auto *c = static_cast<Ctx *>(data);
            if (ends_with(info->dlpi_name, c->suffix)) {
                c->out->bias = static_cast<uintptr_t>(info->dlpi_addr);
                c->out->phdr = info->dlpi_phdr;
                c->out->phnum = info->dlpi_phnum;
                c->found = true;
                return 1;
            }
            return 0;
        },
        &ctx);
    return ctx.found;
}

size_t patch_elf_got_plt(const ElfImage &img, const GotHookSpec *specs, size_t count) {
    const ElfW(Dyn) *dyn = find_dynamic(img);
    if (!dyn) return 0;

    const char *strtab = nullptr;
    const ElfW(Sym) *symtab = nullptr;
    const ElfW(Rela) *jmprel = nullptr;
    size_t pltrelsz = 0;
    const ElfW(Rela) *rela = nullptr;
    size_t relasz = 0;

    for (const ElfW(Dyn) *d = dyn; d->d_tag != DT_NULL; ++d) {
        switch (d->d_tag) {
            case DT_STRTAB: strtab = reinterpret_cast<const char *>(img.bias + d->d_un.d_ptr); break;
            case DT_SYMTAB: symtab = reinterpret_cast<const ElfW(Sym) *>(img.bias + d->d_un.d_ptr); break;
            case DT_JMPREL: jmprel = reinterpret_cast<const ElfW(Rela) *>(img.bias + d->d_un.d_ptr); break;
            case DT_PLTRELSZ: pltrelsz = d->d_un.d_val; break;
            case DT_RELA: rela = reinterpret_cast<const ElfW(Rela) *>(img.bias + d->d_un.d_ptr); break;
            case DT_RELASZ: relasz = d->d_un.d_val; break;
            default: break;
        }
    }
    if (!strtab || !symtab) return 0;

    size_t hooked = 0;
    auto scan = [&](const ElfW(Rela) *arr, size_t bytes) {
        if (!arr || bytes == 0) return;
        size_t n = bytes / sizeof(ElfW(Rela));
        for (size_t i = 0; i < n; ++i) {
            uint32_t rtype = ELF64_R_TYPE(arr[i].r_info);
            if (rtype != R_AARCH64_JUMP_SLOT && rtype != R_AARCH64_GLOB_DAT) continue;
            uint32_t sym_idx = ELF64_R_SYM(arr[i].r_info);
            const char *name = strtab + symtab[sym_idx].st_name;
            for (size_t s = 0; s < count; ++s) {
                if (std::strcmp(name, specs[s].symbol) == 0) {
                    uintptr_t slot_addr = img.bias + arr[i].r_offset;
                    void *prev = nullptr;
                    auto *slot = reinterpret_cast<void **>(slot_addr);
                    if (*slot == specs[s].replacement) {
                        ++hooked;
                        break;
                    }
                    if (make_writable_and_swap(slot_addr, specs[s].replacement, &prev)) {
                        if (specs[s].original_out && *specs[s].original_out == nullptr) {
                            *specs[s].original_out = prev;
                        }
                        ++hooked;
                    }
                    break;
                }
            }
        }
    };

    scan(jmprel, pltrelsz);
    scan(rela, relasz);
    return hooked;
}

void *find_elf_export(std::string_view suffix, const char *symbol) {
    ElfImage img;
    if (!find_loaded_elf(suffix, &img)) return nullptr;
    const ElfW(Dyn) *dyn = find_dynamic(img);
    if (!dyn) return nullptr;

    const char *strtab = nullptr;
    const ElfW(Sym) *symtab = nullptr;
    const uint32_t *gnu_hash = nullptr;
    const uint32_t *sysv_hash = nullptr;

    for (const ElfW(Dyn) *d = dyn; d->d_tag != DT_NULL; ++d) {
        switch (d->d_tag) {
            case DT_STRTAB: strtab = reinterpret_cast<const char *>(img.bias + d->d_un.d_ptr); break;
            case DT_SYMTAB: symtab = reinterpret_cast<const ElfW(Sym) *>(img.bias + d->d_un.d_ptr); break;
            case DT_GNU_HASH: gnu_hash = reinterpret_cast<const uint32_t *>(img.bias + d->d_un.d_ptr); break;
            case DT_HASH: sysv_hash = reinterpret_cast<const uint32_t *>(img.bias + d->d_un.d_ptr); break;
            default: break;
        }
    }
    if (!strtab || !symtab) return nullptr;

    size_t nsyms = 0;
    if (sysv_hash) {
        nsyms = sysv_hash[1];
    } else if (gnu_hash) {
        uint32_t nbuckets = gnu_hash[0];
        uint32_t symoffset = gnu_hash[1];
        uint32_t bloom_size = gnu_hash[2];
        const uint64_t *bloom = reinterpret_cast<const uint64_t *>(gnu_hash + 4);
        const uint32_t *buckets = reinterpret_cast<const uint32_t *>(bloom + bloom_size);
        const uint32_t *chains = buckets + nbuckets;
        uint32_t max_idx = symoffset;
        for (uint32_t i = 0; i < nbuckets; ++i) {
            if (buckets[i] > max_idx) max_idx = buckets[i];
        }
        if (max_idx >= symoffset) {
            uint32_t c = max_idx - symoffset;
            while ((chains[c] & 1u) == 0) ++c;
            nsyms = symoffset + c + 1;
        }
    }
    for (size_t i = 0; i < nsyms; ++i) {
        if (symtab[i].st_shndx == SHN_UNDEF) continue;
        if (std::strcmp(strtab + symtab[i].st_name, symbol) == 0) {
            return reinterpret_cast<void *>(img.bias + symtab[i].st_value);
        }
    }
    return nullptr;
}

} // namespace hometint
