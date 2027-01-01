
#include <jni.h>
#include <android/log.h>
#include <libretro.h>

#include <dlfcn.h>
#include <cstdint>
#include <cstring>
#include <string>
#include <vector>
#include <mutex>
#include <atomic>
#include <cstdarg>
#include <limits>
#include <algorithm>
#include <cctype>

#define LOG_TAG "RETROBILY"

enum class CoreType {
    NONE,
    GAMBATTE,
    FCEUMM,
    MGBA
};

static std::string appDirectory;
static std::vector<uint8_t> romData;

static std::vector<uint16_t> videoFrame;
static std::mutex frameMutex;
static std::mutex coreMutex;

static unsigned frameWidth = 160;
static unsigned frameHeight = 144;

static bool initialized = false;
static bool gameLoaded = false;

static CoreType activeCore = CoreType::NONE;
static void* fceummHandle = nullptr;
static void* mgbaHandle = nullptr;

static std::atomic<unsigned> buttons{0};

struct FceummApi {
    decltype(&retro_set_environment) set_environment = nullptr;
    decltype(&retro_set_video_refresh) set_video_refresh = nullptr;
    decltype(&retro_set_audio_sample) set_audio_sample = nullptr;
    decltype(&retro_set_audio_sample_batch) set_audio_sample_batch = nullptr;
    decltype(&retro_set_input_poll) set_input_poll = nullptr;
    decltype(&retro_set_input_state) set_input_state = nullptr;
    decltype(&retro_init) init = nullptr;
    decltype(&retro_deinit) deinit = nullptr;
    decltype(&retro_api_version) api_version = nullptr;
    decltype(&retro_get_system_info) get_system_info = nullptr;
    decltype(&retro_load_game) load_game = nullptr;
    decltype(&retro_unload_game) unload_game = nullptr;
    decltype(&retro_run) run = nullptr;
    decltype(&retro_set_controller_port_device) set_controller = nullptr;
};

static FceummApi nes;
static FceummApi gba;

static void audioSample(int16_t left, int16_t right) {
    (void)left;
    (void)right;
}

static size_t audioBatch(const int16_t* data, size_t frames) {
    (void)data;
    return frames;
}

static void inputPoll() {
}

static int16_t inputState(
    unsigned port,
    unsigned device,
    unsigned index,
    unsigned id
) {
    (void)index;

    if (port != 0 ||
        device != RETRO_DEVICE_JOYPAD ||
        id >= 16) {
        return 0;
    }

    return (buttons.load() & (1u << id)) ? 1 : 0;
}

static void videoRefresh(
    const void* data,
    unsigned width,
    unsigned height,
    size_t pitch
) {
    if (!data || width == 0 || height == 0) {
        return;
    }

    const size_t rowBytes =
        static_cast<size_t>(width) * sizeof(uint16_t);

    if (pitch < rowBytes) {
        return;
    }

    if (height >
        std::numeric_limits<size_t>::max() / width) {
        return;
    }

    std::lock_guard<std::mutex> lock(frameMutex);

    frameWidth = width;
    frameHeight = height;

    videoFrame.resize(
        static_cast<size_t>(width) * height
    );

    const uint8_t* source =
        static_cast<const uint8_t*>(data);

    for (unsigned y = 0; y < height; y++) {
        memcpy(
            videoFrame.data() +
                static_cast<size_t>(y) * width,
            source + static_cast<size_t>(y) * pitch,
            rowBytes
        );
    }
}

static void retroLog(
    enum retro_log_level level,
    const char* format,
    ...
) {
    android_LogPriority priority = ANDROID_LOG_INFO;

    if (level >= RETRO_LOG_ERROR) {
        priority = ANDROID_LOG_ERROR;
    } else if (level >= RETRO_LOG_WARN) {
        priority = ANDROID_LOG_WARN;
    }

    va_list args;
    va_start(args, format);

    __android_log_vprint(
        priority,
        LOG_TAG,
        format,
        args
    );

    va_end(args);
}

static bool environmentCallback(
    unsigned command,
    void* data
) {
    switch (command) {
        case RETRO_ENVIRONMENT_SET_PIXEL_FORMAT:
            return data &&
                *static_cast<retro_pixel_format*>(data)
                == RETRO_PIXEL_FORMAT_RGB565;

        case RETRO_ENVIRONMENT_GET_CAN_DUPE:
            if (data) {
                *static_cast<bool*>(data) = true;
                return true;
            }
            return false;

        case RETRO_ENVIRONMENT_GET_LOG_INTERFACE:
            if (data) {
                auto* log =
                    static_cast<retro_log_callback*>(data);
                log->log = retroLog;
                return true;
            }
            return false;

        case RETRO_ENVIRONMENT_GET_SYSTEM_DIRECTORY:
        case RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY:
        case RETRO_ENVIRONMENT_GET_CONTENT_DIRECTORY:
            if (data && !appDirectory.empty()) {
                *static_cast<const char**>(data) =
                    appDirectory.c_str();
                return true;
            }
            return false;

        case RETRO_ENVIRONMENT_GET_LANGUAGE:
            if (data) {
                *static_cast<unsigned*>(data) =
                    RETRO_LANGUAGE_ENGLISH;
                return true;
            }
            return false;

        case RETRO_ENVIRONMENT_GET_MESSAGE_INTERFACE_VERSION:
            if (data) {
                *static_cast<unsigned*>(data) = 0;
                return true;
            }
            return false;

        case RETRO_ENVIRONMENT_GET_VARIABLE_UPDATE:
            if (data) {
                *static_cast<bool*>(data) = false;
                return true;
            }
            return false;

        case RETRO_ENVIRONMENT_SET_PERFORMANCE_LEVEL:
            return true;

        default:
            return false;
    }
}

static void configureCallbacks() {
    retro_set_environment(environmentCallback);
    retro_set_video_refresh(videoRefresh);
    retro_set_audio_sample(audioSample);
    retro_set_audio_sample_batch(audioBatch);
    retro_set_input_poll(inputPoll);
    retro_set_input_state(inputState);
}

static bool startGambatte() {
    configureCallbacks();

    retro_init();

    retro_set_controller_port_device(
        0,
        RETRO_DEVICE_JOYPAD
    );

    activeCore = CoreType::GAMBATTE;
    initialized = true;

    return true;
}

static bool loadFceummLibrary() {
    if (fceummHandle) {
        return true;
    }

    fceummHandle = dlopen(
        "libfceumm_core.so",
        RTLD_NOW | RTLD_LOCAL
    );

    if (!fceummHandle) {
        __android_log_print(
            ANDROID_LOG_ERROR,
            LOG_TAG,
            "No se pudo cargar FCEUmm: %s",
            dlerror()
        );
        return false;
    }

#define LOAD_FCEUMM_FUNCTION(member, symbol) \
    nes.member = reinterpret_cast<decltype(nes.member)>( \
        dlsym(fceummHandle, symbol) \
    ); \
    if (!nes.member) { \
        __android_log_print( \
            ANDROID_LOG_ERROR, LOG_TAG, \
            "Falta símbolo FCEUmm: %s", symbol \
        ); \
        dlclose(fceummHandle); \
        fceummHandle = nullptr; \
        nes = {}; \
        return false; \
    }

    LOAD_FCEUMM_FUNCTION(set_environment, "fceumm_retro_set_environment")
    LOAD_FCEUMM_FUNCTION(set_video_refresh, "fceumm_retro_set_video_refresh")
    LOAD_FCEUMM_FUNCTION(set_audio_sample, "fceumm_retro_set_audio_sample")
    LOAD_FCEUMM_FUNCTION(set_audio_sample_batch, "fceumm_retro_set_audio_sample_batch")
    LOAD_FCEUMM_FUNCTION(set_input_poll, "fceumm_retro_set_input_poll")
    LOAD_FCEUMM_FUNCTION(set_input_state, "fceumm_retro_set_input_state")
    LOAD_FCEUMM_FUNCTION(init, "fceumm_retro_init")
    LOAD_FCEUMM_FUNCTION(deinit, "fceumm_retro_deinit")
    LOAD_FCEUMM_FUNCTION(api_version, "fceumm_retro_api_version")
    LOAD_FCEUMM_FUNCTION(get_system_info, "fceumm_retro_get_system_info")
    LOAD_FCEUMM_FUNCTION(load_game, "fceumm_retro_load_game")
    LOAD_FCEUMM_FUNCTION(unload_game, "fceumm_retro_unload_game")
    LOAD_FCEUMM_FUNCTION(run, "fceumm_retro_run")
    LOAD_FCEUMM_FUNCTION(set_controller, "fceumm_retro_set_controller_port_device")

#undef LOAD_FCEUMM_FUNCTION

    return true;
}

static bool loadMgbaLibrary() {
    if (mgbaHandle) {
        return true;
    }

    mgbaHandle = dlopen(
        "libmgba_libretro.so",
        RTLD_NOW | RTLD_LOCAL
    );

    if (!mgbaHandle) {
        __android_log_print(
            ANDROID_LOG_ERROR,
            LOG_TAG,
            "No se pudo cargar mGBA: %s",
            dlerror()
        );
        return false;
    }

#define LOAD_MGBA_FUNCTION(member, symbol) \
    gba.member = reinterpret_cast<decltype(gba.member)>( \
        dlsym(mgbaHandle, symbol) \
    ); \
    if (!gba.member) { \
        __android_log_print( \
            ANDROID_LOG_ERROR, LOG_TAG, \
            "Falta símbolo mGBA: %s", symbol \
        ); \
        dlclose(mgbaHandle); \
        mgbaHandle = nullptr; \
        gba = {}; \
        return false; \
    }

    LOAD_MGBA_FUNCTION(set_environment, "retro_set_environment")
    LOAD_MGBA_FUNCTION(set_video_refresh, "retro_set_video_refresh")
    LOAD_MGBA_FUNCTION(set_audio_sample, "retro_set_audio_sample")
    LOAD_MGBA_FUNCTION(set_audio_sample_batch, "retro_set_audio_sample_batch")
    LOAD_MGBA_FUNCTION(set_input_poll, "retro_set_input_poll")
    LOAD_MGBA_FUNCTION(set_input_state, "retro_set_input_state")
    LOAD_MGBA_FUNCTION(init, "retro_init")
    LOAD_MGBA_FUNCTION(deinit, "retro_deinit")
    LOAD_MGBA_FUNCTION(api_version, "retro_api_version")
    LOAD_MGBA_FUNCTION(get_system_info, "retro_get_system_info")
    LOAD_MGBA_FUNCTION(load_game, "retro_load_game")
    LOAD_MGBA_FUNCTION(unload_game, "retro_unload_game")
    LOAD_MGBA_FUNCTION(run, "retro_run")
    LOAD_MGBA_FUNCTION(set_controller, "retro_set_controller_port_device")

#undef LOAD_MGBA_FUNCTION

    return true;
}

static bool isNesRom(const uint8_t* data, size_t size) {
    return data &&
        size >= 4 &&
        data[0] == 'N' &&
        data[1] == 'E' &&
        data[2] == 'S' &&
        data[3] == 0x1A;
}

static void stopActiveCore() {
    if (gameLoaded) {
        if (activeCore == CoreType::FCEUMM) {
            nes.unload_game();
        } else if (activeCore == CoreType::GAMBATTE) {
            retro_unload_game();
        } else if (activeCore == CoreType::MGBA) {
            gba.unload_game();
        }

        gameLoaded = false;
    }

    if (activeCore == CoreType::FCEUMM && fceummHandle) {
        nes.deinit();
        dlclose(fceummHandle);
        fceummHandle = nullptr;
        nes = {};
    } else if (activeCore == CoreType::GAMBATTE) {
        retro_deinit();
    } else if (activeCore == CoreType::MGBA && mgbaHandle) {
        gba.deinit();
        dlclose(mgbaHandle);
        mgbaHandle = nullptr;
        gba = {};
    }

    activeCore = CoreType::NONE;
    initialized = false;
}

static bool selectCore(CoreType requested) {
    if (activeCore == requested && initialized) {
        return true;
    }

    stopActiveCore();

    if (requested == CoreType::GAMBATTE) {
        return startGambatte();
    }

    if (requested == CoreType::FCEUMM) {
        if (!loadFceummLibrary()) {
            return false;
        }

        nes.set_environment(environmentCallback);
        nes.set_video_refresh(videoRefresh);
        nes.set_audio_sample(audioSample);
        nes.set_audio_sample_batch(audioBatch);
        nes.set_input_poll(inputPoll);
        nes.set_input_state(inputState);

        nes.init();

        nes.set_controller(
            0,
            RETRO_DEVICE_JOYPAD
        );

        activeCore = CoreType::FCEUMM;
        initialized = true;

        return true;
    }

    if (requested == CoreType::MGBA) {
        if (!loadMgbaLibrary()) {
            return false;
        }

        gba.set_environment(environmentCallback);
        gba.set_video_refresh(videoRefresh);
        gba.set_audio_sample(audioSample);
        gba.set_audio_sample_batch(audioBatch);
        gba.set_input_poll(inputPoll);
        gba.set_input_state(inputState);

        gba.init();
        gba.set_controller(0, RETRO_DEVICE_JOYPAD);

        activeCore = CoreType::MGBA;
        initialized = true;
        return true;
    }

    return false;
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_retrobox_app_MainActivity_nativeInit(
    JNIEnv* env,
    jobject,
    jstring directory
) {
    std::lock_guard<std::mutex> lock(coreMutex);

    if (initialized) {
        return JNI_TRUE;
    }

    if (!directory) {
        return JNI_FALSE;
    }

    const char* path =
        env->GetStringUTFChars(directory, nullptr);

    if (!path) {
        return JNI_FALSE;
    }

    appDirectory = path;
    env->ReleaseStringUTFChars(directory, path);

    return startGambatte() ? JNI_TRUE : JNI_FALSE;
}

extern "C"
JNIEXPORT jboolean JNICALL
Java_com_retrobox_app_MainActivity_nativeLoadGame(
    JNIEnv* env,
    jobject,
    jstring fileName,
    jbyteArray rom
) {
    std::lock_guard<std::mutex> lock(coreMutex);

    if (!rom) {
        return JNI_FALSE;
    }

    jsize length = env->GetArrayLength(rom);

    if (length <= 0) {
        return JNI_FALSE;
    }

    romData.resize(static_cast<size_t>(length));

    env->GetByteArrayRegion(
        rom,
        0,
        length,
        reinterpret_cast<jbyte*>(romData.data())
    );

    if (env->ExceptionCheck()) {
        env->ExceptionClear();
        romData.clear();
        return JNI_FALSE;
    }

    // Seleccionar el núcleo por extensión: nunca enviar por defecto
    // una ROM desconocida a Gambatte.
    if (!fileName) {
        romData.clear();
        return JNI_FALSE;
    }

    const char* rawName = env->GetStringUTFChars(fileName, nullptr);
    if (!rawName) {
        romData.clear();
        return JNI_FALSE;
    }

    std::string name(rawName);
    env->ReleaseStringUTFChars(fileName, rawName);

    const size_t dot = name.find_last_of('.');
    std::string extension = dot == std::string::npos
        ? std::string()
        : name.substr(dot);
    std::transform(
        extension.begin(), extension.end(), extension.begin(),
        [](unsigned char ch) { return static_cast<char>(std::tolower(ch)); }
    );

    CoreType requested = CoreType::NONE;
    if (extension == ".gb" || extension == ".gbc") {
        requested = CoreType::GAMBATTE;
    } else if (extension == ".gba") {
        requested = CoreType::MGBA;
    } else if (extension == ".nes") {
        if (!isNesRom(romData.data(), romData.size())) {
            __android_log_print(
                ANDROID_LOG_WARN, LOG_TAG,
                "Archivo .nes sin cabecera iNES válida"
            );
            romData.clear();
            return JNI_FALSE;
        }
        requested = CoreType::FCEUMM;
    } else {
        __android_log_print(
            ANDROID_LOG_WARN, LOG_TAG,
            "Formato todavía no compatible: %s", extension.c_str()
        );
        romData.clear();
        return JNI_FALSE;
    }

    if (!selectCore(requested)) {
        romData.clear();
        return JNI_FALSE;
    }

    // Descargar el juego anterior si el motor sigue activo.
    if (gameLoaded) {
        if (activeCore == CoreType::FCEUMM) {
            nes.unload_game();
        } else if (activeCore == CoreType::GAMBATTE) {
            retro_unload_game();
        } else if (activeCore == CoreType::MGBA) {
            gba.unload_game();
        }

        gameLoaded = false;
    }

    retro_game_info game = {};
    game.path = nullptr;
    game.data = romData.data();
    game.size = romData.size();
    game.meta = nullptr;

    retro_system_info systemInfo = {};

    if (activeCore == CoreType::FCEUMM) {
        nes.get_system_info(&systemInfo);
    } else if (activeCore == CoreType::MGBA) {
        gba.get_system_info(&systemInfo);
    } else {
        retro_get_system_info(&systemInfo);
    }

    if (systemInfo.need_fullpath) {
        romData.clear();
        return JNI_FALSE;
    }

    bool success = false;

    if (activeCore == CoreType::FCEUMM) {
        success = nes.load_game(&game);
    } else if (activeCore == CoreType::MGBA) {
        success = gba.load_game(&game);
    } else {
        success = retro_load_game(&game);
    }

    {
        std::lock_guard<std::mutex> frameLock(frameMutex);
        videoFrame.clear();
        frameWidth = 160;
        frameHeight = 144;
    }

    if (success) {
        gameLoaded = true;
        buttons.store(0);
        return JNI_TRUE;
    }

    romData.clear();
    return JNI_FALSE;
}

extern "C"
JNIEXPORT jshortArray JNICALL
Java_com_retrobox_app_MainActivity_nativeRunFrame(
    JNIEnv* env,
    jobject
) {
    std::lock_guard<std::mutex> lock(coreMutex);

    if (!initialized || !gameLoaded) {
        return env->NewShortArray(0);
    }

    if (activeCore == CoreType::FCEUMM) {
        nes.run();
    } else if (activeCore == CoreType::MGBA) {
        gba.run();
    } else {
        retro_run();
    }

    std::lock_guard<std::mutex> frameLock(frameMutex);

    if (videoFrame.empty()) {
        return env->NewShortArray(0);
    }

    if (videoFrame.size() >
        static_cast<size_t>(
            std::numeric_limits<jsize>::max()
        )) {
        return nullptr;
    }

    jsize size = static_cast<jsize>(videoFrame.size());

    jshortArray result = env->NewShortArray(size);

    if (!result) {
        return nullptr;
    }

    env->SetShortArrayRegion(
        result,
        0,
        size,
        reinterpret_cast<const jshort*>(videoFrame.data())
    );

    return result;
}

extern "C"
JNIEXPORT jint JNICALL
Java_com_retrobox_app_MainActivity_nativeGetVideoWidth(
    JNIEnv*,
    jobject
) {
    std::lock_guard<std::mutex> lock(frameMutex);
    return static_cast<jint>(frameWidth);
}

extern "C"
JNIEXPORT jint JNICALL
Java_com_retrobox_app_MainActivity_nativeGetVideoHeight(
    JNIEnv*,
    jobject
) {
    std::lock_guard<std::mutex> lock(frameMutex);
    return static_cast<jint>(frameHeight);
}

extern "C"
JNIEXPORT void JNICALL
Java_com_retrobox_app_MainActivity_nativeSetButton(
    JNIEnv*,
    jobject,
    jint button,
    jboolean pressed
) {
    if (button < 0 || button >= 16) {
        return;
    }

    unsigned mask = 1u << button;

    if (pressed) {
        buttons.fetch_or(mask);
    } else {
        buttons.fetch_and(~mask);
    }
}

extern "C"
JNIEXPORT void JNICALL
Java_com_retrobox_app_MainActivity_nativeUnload(
    JNIEnv*,
    jobject
) {
    std::lock_guard<std::mutex> lock(coreMutex);

    stopActiveCore();

    romData.clear();
    appDirectory.clear();

    {
        std::lock_guard<std::mutex> frameLock(frameMutex);
        videoFrame.clear();
        frameWidth = 160;
        frameHeight = 144;
    }

    buttons.store(0);
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_retrobox_app_MainActivity_getEngineStatus(
    JNIEnv* env,
    jobject
) {
    std::lock_guard<std::mutex> lock(coreMutex);

    unsigned version = 0;

    if (activeCore == CoreType::FCEUMM && nes.api_version) {
        version = nes.api_version();
    } else if (activeCore == CoreType::MGBA && gba.api_version) {
        version = gba.api_version();
    } else {
        version = retro_api_version();
    }

    std::string name = "Gambatte";
    if (activeCore == CoreType::FCEUMM) {
        name = "FCEUmm";
    } else if (activeCore == CoreType::MGBA) {
        name = "mGBA";
    }

    std::string status =
        "RETROBILY " + name +
        " API v" + std::to_string(version);

    return env->NewStringUTF(status.c_str());
}
