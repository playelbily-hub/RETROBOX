#include <jni.h>
#include <string>
#include <libretro.h>

extern "C"
JNIEXPORT jstring JNICALL
Java_com_retrobox_app_MainActivity_getEngineStatus(
        JNIEnv* env,
        jobject /* this */) {

    std::string status =
        "Gambatte Libretro API v" +
        std::to_string(retro_api_version());

    return env->NewStringUTF(status.c_str());
}
