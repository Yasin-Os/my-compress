cmake_minimum_required(VERSION 3.22.1)
project("mozjpeg_jni")

add_library(mozjpeg_static STATIC IMPORTED)
set_target_properties(
    mozjpeg_static
    PROPERTIES IMPORTED_LOCATION "${CMAKE_SOURCE_DIR}/lib/${ANDROID_ABI}/libturbojpeg.a"
)

add_library(mozjpeg SHARED mozjpeg_jni.cpp)

target_include_directories(mozjpeg PRIVATE ${CMAKE_SOURCE_DIR})

# Size & speed optimization: strip unused decode/transform sections from libturbojpeg.a
# while keeping Android 15+ 16 KB ELF page alignment compliance.
target_compile_options(
    mozjpeg
    PRIVATE
    "-Oz"
    "-ffunction-sections"
    "-fdata-sections"
    "-fvisibility=hidden"
)

target_link_options(
    mozjpeg
    PRIVATE
    "-Wl,-z,max-page-size=16384"
    "-Wl,--gc-sections"
    "-Wl,--exclude-libs,ALL"
    "-Wl,-s"
)

find_library(log-lib log)
find_library(jnigraphics-lib jnigraphics)

target_link_libraries(
    mozjpeg
    mozjpeg_static
    ${jnigraphics-lib}
    ${log-lib}
)
