cmake_minimum_required(VERSION 3.22.1)
project(zebzino CXX)
set(CMAKE_CXX_STANDARD 17)
add_library(zebzino_core SHARED core.cpp)          # rules: used by the app and by the C# check
if(ANDROID)
  add_library(game SHARED jni.cpp)
  target_link_libraries(game zebzino_core)
endif()
