// The only C++ of this project: LSPlant with Dobby and xDL behind a C interface, for src/jni.rs.

#include <jni.h>

#include <algorithm>
#include <cstdio>
#include <cstdlib>
#include <string>
#include <string_view>

#include "dobby.h"
#include "lsplant.hpp"
#include "xdl.h"

namespace {

void *art = nullptr;

// What LSPlant asked for and did not get; it only reports that it failed.
char notes[900];
size_t notes_length = 0;

void note(const char *what, std::string_view name) {
    const size_t left = sizeof(notes) - notes_length;
    const int length = std::snprintf(notes + notes_length, left, "%s%.*s ", what, static_cast<int>(name.size()), name.data());
    if (length > 0) notes_length = std::min(notes_length + length, sizeof(notes) - 1);
}

void *hook(void *target, void *replacement) {
    dobby_dummy_func_t backup = nullptr;
    if (int status = DobbyHook(target, reinterpret_cast<dobby_dummy_func_t>(replacement), &backup); status != 0) {
        char text[16];
        std::snprintf(text, sizeof(text), "%d", status);
        note("refused:", text);
        return nullptr;
    }
    return reinterpret_cast<void *>(backup);
}

void *resolve(std::string_view name) {
    const std::string symbol(name);
    void *address = xdl_sym(art, symbol.c_str(), nullptr);
    if (address == nullptr) address = xdl_dsym(art, symbol.c_str(), nullptr);
    if (address == nullptr) note("missing:", name);
    return address;
}

}  // namespace

extern "C" {

// Unwind tables in Rust's prebuilt alloc name it. Nothing in this library unwinds, so it never runs.
void rust_eh_personality() { std::abort(); }

// libc++abi only names the type of an uncaught exception with it. The real one is 100 KB.
char *__cxa_demangle(const char *, char *, size_t *, int *status) {
    if (status != nullptr) *status = -1;
    return nullptr;
}

bool nuke_lsplant_init(JNIEnv *env, char *reason, size_t size) {
    art = xdl_open("libart.so", XDL_DEFAULT);
    if (art == nullptr) {
        std::snprintf(reason, size, "libart.so cannot be opened");
        return false;
    }
    const lsplant::InitInfo info{
        .inline_hooker = hook,
        .inline_unhooker = [](void *target) { return DobbyDestroy(target) == 0; },
        .art_symbol_resolver = resolve,
        // Asked only after the exact name was not found. xDL cannot search for a prefix.
        .art_symbol_prefix_resolver = [](std::string_view prefix) -> void * {
            note("prefix:", prefix);
            return nullptr;
        },
        .executable_memory_allocator = nullptr,
        .executable_memory_recycler = nullptr,
    };
    bool ready = lsplant::Init(env, info);
    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        note("exception", "");
        ready = false;
    }
    if (!ready) std::snprintf(reason, size, "LSPlant: %s", notes);
    return ready;
}

jobject nuke_lsplant_hook(JNIEnv *env, jclass, jobject target, jobject bridge, jobject callback) {
    return lsplant::Hook(env, target, bridge, callback);
}

jboolean nuke_lsplant_deoptimize(JNIEnv *env, jclass, jobject target) {
    return lsplant::Deoptimize(env, target) ? JNI_TRUE : JNI_FALSE;
}

}  // extern "C"
