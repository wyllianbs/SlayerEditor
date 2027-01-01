cmake_minimum_required(VERSION 3.22.1)
project("slayer_native")
add_library(slayer_native SHARED
    slayer_terminal_bridge.c
)
find_library(log-lib log)
target_link_libraries(slayer_native ${log-lib})

target_link_options(slayer_native PRIVATE "-Wl,-z,max-page-size=16384")
