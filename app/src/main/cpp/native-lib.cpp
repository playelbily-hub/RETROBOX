#include <jni.h>
#include <android/log.h>
#include <libretro.h>

#include <cstdint>
#include <cstring>
#include <string>
#include <vector>
#include <mutex>
#include <atomic>
#include <cstdarg>
#include <limits>

#define LOG_TAG "RETROBOX"

static std::string appDirectory;
static std::vector<uint8_t> romData;

static std::vector<uint16_t> videoFrame;
static std::mutex frameMutex;

// Protege todas las llamadas al motor Libretro.
static std::mutex coreMutex;

static unsigned frameWidth = 160;
static unsigned frameHeight = 144;

static bool initialized = false;
static bool gameLoaded = false;

static std::atomic<unsigned> buttons{0};

// AUDIO
static void audioSample(int16_t left, int16_t right) {
    (void)left;
    (void)right;
}

static size_t audioBatch(const int16_t* data, size_t frames) {
    (void)data;
    return frames;
}

// INPUT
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

// VIDEO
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

// LOG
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

// LIBRETRO ENVIRONMENT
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

// INICIALIZAR MOTOR
extern "C"
JNIEXPORT jboolean JNICALL
Java_com_retrobox_app_MainActivity_nativeInit(
    JNIEnv* env,
    jobject,
    jstring directory
) {
    std::lock_guard<std::mutex> coreLock(coreMutex);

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

    retro_set_environment(environmentCallback);
    retro_set_video_refresh(videoRefresh);
    retro_set_audio_sample(audioSample);
    retro_set_audio_sample_batch(audioBatch);
    retro_set_input_poll(inputPoll);
    retro_set_input_state(inputState);

    retro_init();

    retro_set_controller_port_device(
        0,
        RETRO_DEVICE_JOYPAD
    );

    initialized = true;

    return JNI_TRUE;
}

// CARGAR ROM
extern "C"
JNIEXPORT jboolean JNICALL
Java_com_retrobox_app_MainActivity_nativeLoadGame(
    JNIEnv* env,
    jobject,
    jbyteArray rom
) {
    std::lock_guard<std::mutex> coreLock(coreMutex);

    if (!initialized || !rom) {
        return JNI_FALSE;
    }

    if (gameLoaded) {
        retro_unload_game();
        gameLoaded = false;
    }

    romData.clear();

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

    retro_game_info game = {};

    game.path = nullptr;
    game.data = romData.data();
    game.size = romData.size();
    game.meta = nullptr;

    retro_system_info systemInfo = {};
    retro_get_system_info(&systemInfo);

    if (systemInfo.need_fullpath) {
        romData.clear();
        return JNI_FALSE;
    }

    bool success = retro_load_game(&game);

    {
        std::lock_guard<std::mutex> frameLock(frameMutex);

        videoFrame.clear();
        frameWidth = 160;
        frameHeight = 144;
    }

    if (success) {
        gameLoaded = true;
        return JNI_TRUE;
    }

    romData.clear();

    return JNI_FALSE;
}

// EJECUTAR FOTOGRAMA
extern "C"
JNIEXPORT jshortArray JNICALL
Java_com_retrobox_app_MainActivity_nativeRunFrame(
    JNIEnv* env,
    jobject
) {
    std::lock_guard<std::mutex> coreLock(coreMutex);

    if (!initialized || !gameLoaded) {
        return env->NewShortArray(0);
    }

    retro_run();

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

// OBTENER ANCHURA
extern "C"
JNIEXPORT jint JNICALL
Java_com_retrobox_app_MainActivity_nativeGetVideoWidth(
    JNIEnv*,
    jobject
) {
    std::lock_guard<std::mutex> lock(frameMutex);

    return static_cast<jint>(frameWidth);
}

// OBTENER ALTURA
extern "C"
JNIEXPORT jint JNICALL
Java_com_retrobox_app_MainActivity_nativeGetVideoHeight(
    JNIEnv*,
    jobject
) {
    std::lock_guard<std::mutex> lock(frameMutex);

    return static_cast<jint>(frameHeight);
}

// BOTONES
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

// CERRAR JUEGO Y MOTOR
extern "C"
JNIEXPORT void JNICALL
Java_com_retrobox_app_MainActivity_nativeUnload(
    JNIEnv*,
    jobject
) {
    std::lock_guard<std::mutex> coreLock(coreMutex);

    if (initialized) {
        if (gameLoaded) {
            retro_unload_game();
            gameLoaded = false;
        }

        retro_deinit();
        initialized = false;
    }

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

// ESTADO DEL MOTOR
extern "C"
JNIEXPORT jstring JNICALL
Java_com_retrobox_app_MainActivity_getEngineStatus(
    JNIEnv* env,
    jobject
) {
    std::string status =
        "RETROBOX Gambatte API v" +
        std::to_string(retro_api_version());

    return env->NewStringUTF(status.c_str());
}
