cmake_minimum_required(VERSION 3.22.1)
project("nexo_native" LANGUAGES CXX)

add_library(
    nexo_native
    SHARED
    nexo_native.cpp
    dir_scanner.cpp
    hasher.cpp
    fuzzy_scorer.cpp
    natural_sort.cpp
)

target_compile_features(nexo_native PRIVATE cxx_std_17)

find_library(log-lib log)

target_link_libraries(
    nexo_native
    ${log-lib}
)
