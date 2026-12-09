#include <jni.h>
#include <string>

// Initial JNI bridge. The real-time audio engine and Oboe integration
// will be implemented in the next development stage.
extern "C"
JNIEXPORT jstring JNICALL
Java_com_davecraft_studio_MainActivity_nativeEngineVersion(JNIEnv* env, jobject /* thiz */) {
    const std::string version = "DaveCraft Audio Engine 0.1.0 (foundation)";
    return env->NewStringUTF(version.c_str());
}
