cmake_minimum_required(VERSION 3.22)
project(fluidify_native CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Optional AACP platform access. Kotlin loads this only for an explicit AirPods probe/session.
add_library(airpods_socket SHARED airpods_socket.cpp)
