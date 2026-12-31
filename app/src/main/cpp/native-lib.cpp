#include <jni.h>
#include <string>

extern "C"
JNIEXPORT jstring JNICALL
Java_com_retrobox_app_MainActivity_getEngineStatus(
        JNIEnv* env,
        jobject /* this */) {

    std::string status = "RETROBOX ENGINE preparado";
    return env->NewStringUTF(status.c_str());
}
