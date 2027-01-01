cmake_minimum_required(VERSION 3.22.1)

project(retrobox_engine)

include(FetchContent)

# =====================================================
# GAMBATTE - GAME BOY / GAME BOY COLOR
# =====================================================

FetchContent_Declare(
    gambatte
    GIT_REPOSITORY https://github.com/libretro/gambatte-libretro.git
    GIT_TAG master
    GIT_SHALLOW TRUE
    GIT_SUBMODULES_RECURSE TRUE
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

add_library(retrobox_engine SHARED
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

target_include_directories(retrobox_engine PRIVATE
    ${CORE_DIR}
    ${GAMBATTE_ROOT}/libgambatte/include
    ${COMMON_DIR}
    ${COMMON_DIR}/resample
    ${LIBRETRO_DIR}
    ${LIBRETRO_COMMON}/include
)

target_compile_definitions(retrobox_engine PRIVATE
    __LIBRETRO__
    HAVE_STDINT_H
    HAVE_INTTYPES_H
    VIDEO_RGB565
    CC_RESAMPLER_NO_HIGHPASS
)

set_target_properties(retrobox_engine PROPERTIES
    CXX_STANDARD 17
    CXX_STANDARD_REQUIRED ON
    POSITION_INDEPENDENT_CODE ON
)

# =====================================================
# FCEUMM - NINTENDO NES
# BIBLIOTECA INDEPENDIENTE
# =====================================================

FetchContent_Declare(
    fceumm
    GIT_REPOSITORY https://github.com/libretro/libretro-fceumm.git
    GIT_TAG master
    GIT_SHALLOW TRUE
    GIT_SUBMODULES_RECURSE TRUE
)

FetchContent_GetProperties(fceumm)

if(NOT fceumm_POPULATED)
    FetchContent_Populate(fceumm)
endif()

set(FCEUMM_ROOT ${fceumm_SOURCE_DIR})
set(FCEUMM_CORE ${FCEUMM_ROOT}/src)

set(FCEUMM_COMMON
    ${FCEUMM_CORE}/drivers/libretro/libretro-common
)

# Fuentes de placas y dispositivos de entrada.
file(GLOB FCEUMM_BOARD_SOURCES CONFIGURE_DEPENDS
    "${FCEUMM_CORE}/boards/*.c"
)

file(GLOB FCEUMM_INPUT_SOURCES CONFIGURE_DEPENDS
    "${FCEUMM_CORE}/input/*.c"
)

set(FCEUMM_SOURCES
    ${FCEUMM_BOARD_SOURCES}
    ${FCEUMM_INPUT_SOURCES}

    ${FCEUMM_CORE}/ntsc/nes_ntsc.c

    ${FCEUMM_CORE}/drivers/libretro/libretro.c
    ${FCEUMM_CORE}/drivers/libretro/libretro_dipswitch.c

    ${FCEUMM_CORE}/cart.c
    ${FCEUMM_CORE}/cheat.c
    ${FCEUMM_CORE}/crc32.c
    ${FCEUMM_CORE}/fceu-endian.c
    ${FCEUMM_CORE}/fceu-memory.c
    ${FCEUMM_CORE}/fceu.c
    ${FCEUMM_CORE}/fds.c
    ${FCEUMM_CORE}/fds_apu.c
    ${FCEUMM_CORE}/file.c
    ${FCEUMM_CORE}/filter.c
    ${FCEUMM_CORE}/general.c
    ${FCEUMM_CORE}/input.c
    ${FCEUMM_CORE}/md5.c
    ${FCEUMM_CORE}/nsf.c
    ${FCEUMM_CORE}/palette.c
    ${FCEUMM_CORE}/ppu.c
    ${FCEUMM_CORE}/sound.c
    ${FCEUMM_CORE}/state.c
    ${FCEUMM_CORE}/video.c
    ${FCEUMM_CORE}/vsuni.c
    ${FCEUMM_CORE}/ines.c
    ${FCEUMM_CORE}/unif.c
    ${FCEUMM_CORE}/x6502.c

    # Dependencias oficiales libretro-common
    ${FCEUMM_COMMON}/compat/compat_posix_string.c
    ${FCEUMM_COMMON}/compat/compat_snprintf.c
    ${FCEUMM_COMMON}/compat/compat_strcasestr.c
    ${FCEUMM_COMMON}/compat/compat_strl.c
    ${FCEUMM_COMMON}/compat/fopen_utf8.c

    ${FCEUMM_COMMON}/encodings/encoding_crc32.c
    ${FCEUMM_COMMON}/encodings/encoding_utf.c

    ${FCEUMM_COMMON}/features/features_cpu.c

    ${FCEUMM_COMMON}/file/file_path.c
    ${FCEUMM_COMMON}/file/file_path_io.c

    ${FCEUMM_COMMON}/streams/file_stream.c

    ${FCEUMM_COMMON}/string/rstrtod.c
    ${FCEUMM_COMMON}/string/stdstring.c

    ${FCEUMM_COMMON}/time/rtime.c
    ${FCEUMM_COMMON}/vfs/vfs_implementation.c
)

add_library(fceumm_core SHARED
    ${FCEUMM_SOURCES}
)

target_include_directories(fceumm_core PRIVATE
    ${FCEUMM_CORE}
    ${FCEUMM_CORE}/drivers/libretro
    ${FCEUMM_CORE}/ntsc
    ${FCEUMM_COMMON}/include
)

target_compile_definitions(fceumm_core PRIVATE
    __LIBRETRO__
    PATH_MAX=1024
    FCEU_VERSION_NUMERIC=9901
    FRONTEND_SUPPORTS_RGB565
    HAVE_NTSC_FILTER

    retro_set_environment=fceumm_retro_set_environment
    retro_set_video_refresh=fceumm_retro_set_video_refresh
    retro_set_audio_sample=fceumm_retro_set_audio_sample
    retro_set_audio_sample_batch=fceumm_retro_set_audio_sample_batch
    retro_set_input_poll=fceumm_retro_set_input_poll
    retro_set_input_state=fceumm_retro_set_input_state
    retro_init=fceumm_retro_init
    retro_deinit=fceumm_retro_deinit
    retro_api_version=fceumm_retro_api_version
    retro_get_system_info=fceumm_retro_get_system_info
    retro_load_game=fceumm_retro_load_game
    retro_unload_game=fceumm_retro_unload_game
    retro_run=fceumm_retro_run
    retro_set_controller_port_device=fceumm_retro_set_controller_port_device
)

target_compile_options(fceumm_core PRIVATE
    -Wno-write-strings
    -Wno-sign-compare
    -Wno-undef
    -Wno-missing-prototypes
)

set_target_properties(fceumm_core PROPERTIES
    OUTPUT_NAME "fceumm_core"
    C_STANDARD 99
    C_STANDARD_REQUIRED ON
    POSITION_INDEPENDENT_CODE ON
)

# =====================================================
# mGBA - GAME BOY ADVANCE
# NUCLEO LIBRETRO INDEPENDIENTE
# =====================================================

FetchContent_Declare(
    mgba
    GIT_REPOSITORY https://github.com/libretro/mgba.git
    GIT_TAG master
    GIT_SHALLOW TRUE
)

FetchContent_GetProperties(mgba)

if(NOT mgba_POPULATED)
    FetchContent_Populate(mgba)
endif()

# Compilar únicamente el núcleo Libretro GBA, sin frontends de escritorio.
set(BINARY_NAME mgba CACHE STRING "" FORCE)
set(BUILD_LIBRETRO ON CACHE BOOL "" FORCE)
set(SKIP_LIBRARY ON CACHE BOOL "" FORCE)
set(BUILD_QT OFF CACHE BOOL "" FORCE)
set(BUILD_SDL OFF CACHE BOOL "" FORCE)
set(BUILD_TEST OFF CACHE BOOL "" FORCE)
set(BUILD_SUITE OFF CACHE BOOL "" FORCE)
set(BUILD_CINEMA OFF CACHE BOOL "" FORCE)
set(BUILD_HEADLESS OFF CACHE BOOL "" FORCE)
set(BUILD_EXAMPLE OFF CACHE BOOL "" FORCE)
set(BUILD_PYTHON OFF CACHE BOOL "" FORCE)
set(BUILD_PERF OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED OFF CACHE BOOL "" FORCE)
set(BUILD_STATIC OFF CACHE BOOL "" FORCE)
set(DISABLE_DEPS ON CACHE BOOL "" FORCE)
set(M_CORE_GBA ON CACHE BOOL "" FORCE)
set(M_CORE_GB OFF CACHE BOOL "" FORCE)

add_subdirectory(
    ${mgba_SOURCE_DIR}
    ${mgba_BINARY_DIR}
    EXCLUDE_FROM_ALL
)

if(TARGET mgba_libretro)
    # Prefijo lib para que Android empaquete y encuentre la biblioteca como .so.
    set_target_properties(mgba_libretro PROPERTIES
        PREFIX "lib"
        OUTPUT_NAME "mgba_libretro"
        POSITION_INDEPENDENT_CODE ON
    )
else()
    message(FATAL_ERROR "No se ha generado el objetivo mgba_libretro")
endif()

# =====================================================
# LIBRERIAS DEL SISTEMA
# =====================================================

find_library(log-lib log)
find_library(m-lib m)

target_link_libraries(retrobox_engine
    ${log-lib}
    ${CMAKE_DL_LIBS}
)

target_link_libraries(fceumm_core
    ${log-lib}
    ${m-lib}
)
