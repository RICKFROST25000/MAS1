#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include "_cgo_export.h"

static char *copy_java_string(JNIEnv *env, jstring value) {
    if (value == NULL) return NULL;
    const char *utf = (*env)->GetStringUTFChars(env, value, NULL);
    if (utf == NULL) return NULL;
    size_t n = strlen(utf) + 1;
    char *copy = (char *)malloc(n);
    if (copy != NULL) memcpy(copy, utf, n);
    (*env)->ReleaseStringUTFChars(env, value, utf);
    return copy;
}

JNIEXPORT jint JNICALL
Java_com_example_vpn_MasterDnsNative_nativeStart(JNIEnv *env, jclass clazz,
                                                  jstring config_path,
                                                  jstring log_path) {
    (void)clazz;
    char *config = copy_java_string(env, config_path);
    char *log = copy_java_string(env, log_path);
    if (config == NULL) {
        free(log);
        return -10;
    }
    int result = MasterDnsStart(config, log);
    free(config);
    free(log);
    return (jint)result;
}

JNIEXPORT jint JNICALL
Java_com_example_vpn_MasterDnsNative_nativeStop(JNIEnv *env, jclass clazz) {
    (void)env; (void)clazz;
    return (jint)MasterDnsStop();
}

JNIEXPORT jboolean JNICALL
Java_com_example_vpn_MasterDnsNative_nativeIsRunning(JNIEnv *env, jclass clazz) {
    (void)env; (void)clazz;
    return MasterDnsIsRunning() == 1 ? JNI_TRUE : JNI_FALSE;
}
