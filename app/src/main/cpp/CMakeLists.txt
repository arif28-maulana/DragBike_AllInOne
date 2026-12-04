cmake_minimum_required(VERSION 3.22.1)
project("dragbikemod" LANGUAGES CXX)

add_library(
    dragbikemod
    SHARED
    native-lib.cpp
)

find_library(
    log-lib
    log
)

target_link_libraries(
    dragbikemod
    ${log-lib}
    dl
)
