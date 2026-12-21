cmake_minimum_required(VERSION 3.22.1)
project("neuron_llama")

# Native llama.cpp integration configuration for NEURON.
# Place the upstream llama.cpp repository at app/src/main/cpp/llama.cpp before enabling externalNativeBuild in Gradle.
set(LLAMA_CPP_DIR "${CMAKE_CURRENT_SOURCE_DIR}/llama.cpp")

if(EXISTS "${LLAMA_CPP_DIR}/CMakeLists.txt")
    add_subdirectory(${LLAMA_CPP_DIR} build-llama EXCLUDE_FROM_ALL)
    add_library(neuron_llama SHARED neuron_llama_jni.cpp)
    target_include_directories(neuron_llama PRIVATE ${LLAMA_CPP_DIR}/include)
    target_link_libraries(neuron_llama PRIVATE llama log android)
else()
    message(WARNING "llama.cpp source directory not found at ${LLAMA_CPP_DIR}. See docs/LOCAL_AI.md for setup instructions.")
endif()
