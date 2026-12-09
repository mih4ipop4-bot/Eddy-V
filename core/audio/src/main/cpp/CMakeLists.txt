cmake_minimum_required(VERSION 3.22.1)
project(davecraft_audio LANGUAGES CXX)

find_package(oboe REQUIRED CONFIG)
find_library(log-lib log)

add_library(davecraft_audio SHARED native_audio.cpp)
target_compile_features(davecraft_audio PRIVATE cxx_std_17)
target_compile_options(davecraft_audio PRIVATE -Wall -Wextra -Wpedantic)
target_link_libraries(davecraft_audio oboe::oboe ${log-lib})
