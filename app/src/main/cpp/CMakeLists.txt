cmake_minimum_required(VERSION 3.4.1)

project("image_processing")


# --- Paddle Lite setup ---
set(PaddleLite_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../PaddleLite") # adjust path
include_directories(${PaddleLite_DIR}/cxx/include)

add_library(
        paddle_light_api_shared
        SHARED
        IMPORTED
)
set_target_properties(
        paddle_light_api_shared
        PROPERTIES
        IMPORTED_LOCATION
        ${PaddleLite_DIR}/cxx/libs/${ANDROID_ABI}/libpaddle_light_api_shared.so
)

# --- OpenCV setup ---
set(OpenCV_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../OpenCV/sdk/native/jni") # adjust path
find_package(OpenCV REQUIRED)
include_directories(${OpenCV_INCLUDE_DIRS})
aux_source_directory(. SOURCES)



# --- NDK and Android dependencies ---
include_directories(${ANDROID_NDK}/sources/android/cpufeatures)
find_library(log-lib log)
find_library(cpp_lib c++_shared)

# --- Compiler flags ---
set(CMAKE_CXX_FLAGS "${CMAKE_CXX_FLAGS} -ffast-math -Ofast -Os -fvisibility=hidden -fvisibility-inlines-hidden -fdata-sections -ffunction-sections")
set(CMAKE_SHARED_LINKER_FLAGS "${CMAKE_SHARED_LINKER_FLAGS} -Wl,--gc-sections -Wl,-z,nocopyreloc")



# --- Create your native library ---
add_library(
        image_processing
        SHARED
        ${SOURCES}
)

# --- Link libraries ---
target_link_libraries(
        image_processing
        paddle_light_api_shared
        ${OpenCV_LIBS}
        ${cpp_lib}
        GLESv2
        EGL
        jnigraphics
        ${log-lib}
)


add_custom_command(
        TARGET image_processing
        POST_BUILD
        COMMAND ${CMAKE_COMMAND} -E copy
        ${PaddleLite_DIR}/cxx/libs/${ANDROID_ABI}/libpaddle_light_api_shared.so
        ${CMAKE_LIBRARY_OUTPUT_DIRECTORY}/libpaddle_light_api_shared.so
)

add_custom_command(
        TARGET image_processing
        POST_BUILD
        COMMAND ${CMAKE_COMMAND} -E copy
        ${PaddleLite_DIR}/cxx/libs/${ANDROID_ABI}/libhiai.so
        ${CMAKE_LIBRARY_OUTPUT_DIRECTORY}/libhiai.so
)

add_custom_command(
        TARGET image_processing
        POST_BUILD
        COMMAND ${CMAKE_COMMAND} -E copy
        ${PaddleLite_DIR}/cxx/libs/${ANDROID_ABI}/libhiai_ir.so
        ${CMAKE_LIBRARY_OUTPUT_DIRECTORY}/libhiai_ir.so
)

add_custom_command(
        TARGET image_processing
        POST_BUILD
        COMMAND ${CMAKE_COMMAND} -E copy
        ${PaddleLite_DIR}/cxx/libs/${ANDROID_ABI}/libhiai_ir_build.so
        ${CMAKE_LIBRARY_OUTPUT_DIRECTORY}/libhiai_ir_build.so
)
