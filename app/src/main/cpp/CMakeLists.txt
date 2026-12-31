
cmake_minimum_required(VERSION 3.22.1)

project(retrobox_engine)

include(FetchContent)

FetchContent_Declare(
    gambatte
    GIT_REPOSITORY https://github.com/libretro/gambatte-libretro.git
    GIT_TAG master
    GIT_SHALLOW TRUE
)

FetchContent_GetProperties(gambatte)

if(NOT gambatte_POPULATED)
    FetchContent_Populate(gambatte)
endif()

set(GAMBATTE_ROOT ${gambatte_SOURCE_DIR})
set(CORE_DIR ${GAMBATTE_ROOT}/libgambatte/src)
set(LIBRETRO_DIR ${GAMBATTE_ROOT}/libgambatte/libretro)
set(COMMON_DIR ${GAMBATTE_ROOT}/common)
set(LIBRETRO_COMMON ${GAMBATTE_ROOT}/libgambatte/libretro-common)

add_library(
    retrobox_engine
    SHARED

    native-lib.cpp

    ${CORE_DIR}/bootloader.cpp
    ${CORE_DIR}/cpu.cpp
    ${CORE_DIR}/gambatte.cpp
    ${CORE_DIR}/initstate.cpp
    ${CORE_DIR}/interrupter.cpp
    ${CORE_DIR}/interruptrequester.cpp
    ${CORE_DIR}/gambatte-memory.cpp
    ${CORE_DIR}/sound.cpp
    ${CORE_DIR}/statesaver.cpp
    ${CORE_DIR}/tima.cpp
    ${CORE_DIR}/video.cpp
    ${CORE_DIR}/video_libretro.cpp

    ${CORE_DIR}/mem/cartridge.cpp
    ${CORE_DIR}/mem/cartridge_libretro.cpp
    ${CORE_DIR}/mem/huc3.cpp
    ${CORE_DIR}/mem/memptrs.cpp
    ${CORE_DIR}/mem/rtc.cpp

    ${CORE_DIR}/sound/channel1.cpp
    ${CORE_DIR}/sound/channel2.cpp
    ${CORE_DIR}/sound/channel3.cpp
    ${CORE_DIR}/sound/channel4.cpp
    ${CORE_DIR}/sound/duty_unit.cpp
    ${CORE_DIR}/sound/envelope_unit.cpp
    ${CORE_DIR}/sound/length_counter.cpp

    ${CORE_DIR}/video/ly_counter.cpp
    ${CORE_DIR}/video/lyc_irq.cpp
    ${CORE_DIR}/video/next_m0_time.cpp
    ${CORE_DIR}/video/ppu.cpp
    ${CORE_DIR}/video/sprite_mapper.cpp

    ${LIBRETRO_DIR}/libretro.cpp
    ${LIBRETRO_DIR}/gambatte_log.c
    ${LIBRETRO_DIR}/blipper.c
    ${LIBRETRO_DIR}/cc_resampler.c

    ${LIBRETRO_COMMON}/compat/compat_posix_string.c
    ${LIBRETRO_COMMON}/compat/compat_snprintf.c
    ${LIBRETRO_COMMON}/compat/compat_strcasestr.c
    ${LIBRETRO_COMMON}/compat/compat_strl.c
    ${LIBRETRO_COMMON}/compat/fopen_utf8.c
    ${LIBRETRO_COMMON}/encodings/encoding_utf.c
    ${LIBRETRO_COMMON}/file/file_path.c
    ${LIBRETRO_COMMON}/file/file_path_io.c
    ${LIBRETRO_COMMON}/streams/file_stream.c
    ${LIBRETRO_COMMON}/streams/file_stream_transforms.c
    ${LIBRETRO_COMMON}/string/stdstring.c
    ${LIBRETRO_COMMON}/time/rtime.c
    ${LIBRETRO_COMMON}/vfs/vfs_implementation.c
)

target_include_directories(
    retrobox_engine PRIVATE
    ${CORE_DIR}
    ${GAMBATTE_ROOT}/libgambatte/include
    ${COMMON_DIR}
    ${COMMON_DIR}/resample
    ${LIBRETRO_DIR}
    ${LIBRETRO_COMMON}/include
)

target_compile_definitions(
    retrobox_engine PRIVATE
    __LIBRETRO__
    HAVE_STDINT_H
    HAVE_INTTYPES_H
    VIDEO_RGB565
    CC_RESAMPLER_NO_HIGHPASS
)

set_target_properties(
    retrobox_engine PROPERTIES
    CXX_STANDARD 17
    CXX_STANDARD_REQUIRED ON
    POSITION_INDEPENDENT_CODE ON
)

find_library(log-lib log)

target_link_libraries(
    retrobox_engine
    ${log-lib}
)
