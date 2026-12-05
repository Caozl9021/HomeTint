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

target_include_directories(hometint_hyperos PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/include
    ${CMAKE_CURRENT_SOURCE_DIR}/src
)

target_compile_options(hometint_hyperos PRIVATE
    -O2
    -fvisibility=hidden
    -ffunction-sections
    -fdata-sections
    -Wall
    -Wextra
)

target_link_options(hometint_hyperos PRIVATE
    -Wl,--gc-sections
    -Wl,--exclude-libs,ALL
)

target_link_libraries(hometint_hyperos PRIVATE log)
