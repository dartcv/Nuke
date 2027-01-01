# LSPlant asks for the package org.lsposed.libcxx, a prebuilt libc++ with the module `std`. The NDK brings the module's
# source, so this builds it against the NDK's own libc++ instead.
set(nuke_libcxx "${ANDROID_TOOLCHAIN_ROOT}/share/libc++/v1")
set(nuke_libcxx_headers "${ANDROID_TOOLCHAIN_ROOT}/sysroot/usr/include/c++/v1")
foreach (file "${nuke_libcxx}/std.cppm" "${nuke_libcxx_headers}/vector")
    if (NOT EXISTS "${file}")
        set(cxx_FOUND FALSE)
        set(cxx_NOT_FOUND_MESSAGE "The NDK has no ${file}")
        return()
    endif ()
endforeach ()

if (NOT TARGET cxx::cxx)
    add_library(nuke_std STATIC)
    target_sources(nuke_std PUBLIC FILE_SET CXX_MODULES BASE_DIRS "${nuke_libcxx}" FILES "${nuke_libcxx}/std.cppm")
    target_compile_features(nuke_std PUBLIC cxx_std_23)
    # LSPlant turns the default headers off. CMake leaves out include directories that the compiler has by default, so the
    # way back to them is an option.
    target_compile_options(nuke_std PRIVATE -Wno-reserved-module-identifier INTERFACE "SHELL:-cxx-isystem ${nuke_libcxx_headers}")
    # Bionic defines these C functions `static`, which a module cannot export: the character classes always, the ones of
    # stdio.h only with FORTIFY. Users of the module need the same definitions.
    target_compile_definitions(nuke_std PUBLIC __BIONIC_CTYPE_INLINE=inline)
    target_compile_options(nuke_std PUBLIC -U_FORTIFY_SOURCE)
    add_library(cxx::cxx INTERFACE IMPORTED)
    set_target_properties(cxx::cxx PROPERTIES
            INTERFACE_INCLUDE_DIRECTORIES "${nuke_libcxx_headers}" INTERFACE_LINK_LIBRARIES nuke_std)
endif ()
