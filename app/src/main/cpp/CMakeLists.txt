cmake_minimum_required(VERSION 3.18)
project("vpnaim")
add_library(vpnaim SHARED vpnaim.cpp)
target_link_libraries(vpnaim log)
