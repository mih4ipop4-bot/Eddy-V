cmake_minimum_required(VERSION 3.22.1)
project(davecraft_audio_engine LANGUAGES CXX)

add_library(davecraft_audio SHARED native-lib.cpp)

find_library(log-lib log)

target_compile_features(davecraft_audio PRIVATE cxx_std_17)
target_compile_options(davecraft_audio PRIVATE -Wall -Wextra -Wpedantic)
target_link_libraries(davecraft_audio ${log-lib})
