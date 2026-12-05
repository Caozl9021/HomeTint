cmake_minimum_required(VERSION 3.22.1)
project(hometint_hyperos LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

add_library(hometint_hyperos SHARED
    src/main.cpp
    src/elf_got.cpp
    src/rules_store.cpp
)

add_library(hometint_core SHARED
    src/main.cpp
    src/elf_got.cpp
    src/rules_store.cpp
)

foreach(tgt IN ITEMS hometint_hyperos hometint_core)
    target_include_directories(${tgt} PRIVATE
        ${CMAKE_CURRENT_SOURCE_DIR}/include
        ${CMAKE_CURRENT_SOURCE_DIR}/src
    )

    target_compile_options(${tgt} PRIVATE
        -O2
        -fvisibility=hidden
        -ffunction-sections
        -fdata-sections
        -Wall
        -Wextra
    )

    target_link_options(${tgt} PRIVATE
        -Wl,--gc-sections
        -Wl,--exclude-libs,ALL
    )

    target_link_libraries(${tgt} PRIVATE log dl)
endforeach()

target_compile_definitions(hometint_core PRIVATE HOMETINT_CORE_ONLY=1)
