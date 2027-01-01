# Links the Rust library, the shim and the locked C++ libraries into libnuke_zygisk.so. Run by tools/build_native.py, which
# also names RUST_DEBUG_LIBRARY, the same without the signature check, GUARD_LIBRARY (native/guard) and RISK_LIBRARY (native/risk).
cmake_minimum_required(VERSION 3.28)
project(nuke_zygisk LANGUAGES C CXX ASM)

foreach (name DEPS_DIR RUST_LIBRARY)
    if (NOT DEFINED ${name})
        message(FATAL_ERROR "${name} is not set; use tools/build_native.py")
    endif ()
endforeach ()

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
# The map keeps the build machine's paths, which Dobby logs, out of the library.
add_compile_options(-ffunction-sections -fdata-sections "-ffile-prefix-map=${DEPS_DIR}=deps")

foreach (option LSPLANT_BUILD_SHARED DEX_BUILDER_BUILD_SHARED DOBBY_DEBUG DOBBY_BUILD_EXAMPLE DOBBY_BUILD_TEST
        DOBBY_GENERATE_SHARED Plugin.SymbolResolver)
    set(${option} OFF CACHE BOOL "" FORCE)
endforeach ()
set(cxx_DIR "${CMAKE_CURRENT_SOURCE_DIR}/cxx")
add_subdirectory("${DEPS_DIR}/lsplant/lsplant/src/main/jni" lsplant EXCLUDE_FROM_ALL)
add_subdirectory("${DEPS_DIR}/dobby" dobby EXCLUDE_FROM_ALL)
# It includes android/log.h inside of a function, which newer NDKs do not allow.
set_source_files_properties("${DEPS_DIR}/dobby/external/logging/logging.c" DIRECTORY "${DEPS_DIR}/dobby"
        PROPERTIES COMPILE_OPTIONS "-include;android/log.h")

# xDL's own build makes a shared library.
file(GLOB xdl_sources CONFIGURE_DEPENDS "${DEPS_DIR}/xdl/xdl/src/main/cpp/*.c")
add_library(xdl STATIC ${xdl_sources})
target_include_directories(xdl PUBLIC "${DEPS_DIR}/xdl/xdl/src/main/cpp/include")

add_library(shim OBJECT lsplant_shim.cpp)
target_compile_options(shim PRIVATE -Wall -Wextra -Werror -fvisibility=hidden)
target_link_libraries(shim PRIVATE lsplant_static dobby xdl)

set(link_options -Wl,--no-undefined -Wl,--gc-sections -Wl,-s -Wl,-z,max-page-size=16384)

function (add_zygisk target rust_library)
    add_library(${target} SHARED $<TARGET_OBJECTS:shim>)
    target_link_libraries(${target} PRIVATE "${rust_library}" lsplant_static dobby xdl log dl z)
    target_link_options(${target} PRIVATE -Wl,-u,zygisk_module_entry ${link_options}
            "-Wl,--version-script=${CMAKE_CURRENT_SOURCE_DIR}/exports.map")
endfunction ()

add_zygisk(nuke_zygisk "${RUST_LIBRARY}")
if (DEFINED RUST_DEBUG_LIBRARY)
    add_zygisk(nuke_zygisk_debug "${RUST_DEBUG_LIBRARY}")
    set_target_properties(nuke_zygisk_debug PROPERTIES OUTPUT_NAME nuke_zygisk LIBRARY_OUTPUT_DIRECTORY debug)
endif ()

# A library that is Rust only and exports one function. Rust's prebuilt alloc names two functions for unwinding, which never
# happens; without these the linker would add libunwind, larger than the rest.
function (add_rust target rust_library entry)
    file(WRITE "${CMAKE_CURRENT_BINARY_DIR}/${target}.c"
            "void rust_eh_personality(void) { __builtin_trap(); }\nvoid _Unwind_Resume(void) { __builtin_trap(); }\n")
    file(WRITE "${CMAKE_CURRENT_BINARY_DIR}/${target}.map" "{ global: ${entry}; local: *; };")
    add_library(${target} SHARED "${CMAKE_CURRENT_BINARY_DIR}/${target}.c")
    target_link_libraries(${target} PRIVATE "${rust_library}" ${ARGN})
    target_link_options(${target} PRIVATE -Wl,-u,${entry} ${link_options}
            "-Wl,--version-script=${CMAKE_CURRENT_BINARY_DIR}/${target}.map")
endfunction ()

if (DEFINED GUARD_LIBRARY)
    add_rust(nuke_guard "${GUARD_LIBRARY}" Java_me_dartcv_nuke_loader_SignatureGuard_verify z)
endif ()
if (DEFINED RISK_LIBRARY)
    add_rust(nuke_risk "${RISK_LIBRARY}" Java_me_dartcv_nuke_assembly_DeviceCheck_scan)
endif ()
