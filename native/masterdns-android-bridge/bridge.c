#include <jni.h>
#include <stdlib.h>
#include "_cgo_export.h"

static jboolean native_start(
        JNIEnv *env,
        jclass clazz,
        jstring config_path,
        jstring resolvers_path,
        jstring log_path) {
    (void) clazz;

    if (config_path == NULL || resolvers_path == NULL) {
        return JNI_FALSE;
    }

    const char *config_utf = (*env)->GetStringUTFChars(env, config_path, NULL);
    const char *resolvers_utf = (*env)->GetStringUTFChars(env, resolvers_path, NULL);
    const char *log_utf = log_path != NULL
            ? (*env)->GetStringUTFChars(env, log_path, NULL)
            : NULL;

    if (config_utf == NULL || resolvers_utf == NULL ||
            (log_path != NULL && log_utf == NULL)) {
        if (config_utf != NULL) {
            (*env)->ReleaseStringUTFChars(env, config_path, config_utf);
        }
        if (resolvers_utf != NULL) {
            (*env)->ReleaseStringUTFChars(env, resolvers_path, resolvers_utf);
        }
        if (log_utf != NULL) {
            (*env)->ReleaseStringUTFChars(env, log_path, log_utf);
        }
        return JNI_FALSE;
    }

    int result = GoMasterDnsStart(
            (char *) config_utf,
            (char *) resolvers_utf,
            (char *) log_utf);

    (*env)->ReleaseStringUTFChars(env, config_path, config_utf);
    (*env)->ReleaseStringUTFChars(env, resolvers_path, resolvers_utf);
    if (log_utf != NULL) {
        (*env)->ReleaseStringUTFChars(env, log_path, log_utf);
    }

    return result == 1 ? JNI_TRUE : JNI_FALSE;
}

static jboolean native_stop(JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    return GoMasterDnsStop() == 1 ? JNI_TRUE : JNI_FALSE;
}

static jboolean native_is_running(JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    return GoMasterDnsIsRunning() == 1 ? JNI_TRUE : JNI_FALSE;
}

static jstring native_last_error(JNIEnv *env, jclass clazz) {
    (void) clazz;
    char *message = GoMasterDnsLastError();
    if (message == NULL) {
        return (*env)->NewStringUTF(env, "");
    }
    jstring result = (*env)->NewStringUTF(env, message);
    free(message);
    return result;
}

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *reserved) {
    (void) reserved;
    JNIEnv *env = NULL;
    if ((*vm)->GetEnv(vm, (void **) &env, JNI_VERSION_1_6) != JNI_OK) {
        return JNI_ERR;
    }

    jclass clazz = (*env)->FindClass(env, "com/example/vpn/MasterDnsNative");
    if (clazz == NULL) {
        return JNI_ERR;
    }

    static const JNINativeMethod methods[] = {
        {"start", "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)Z", (void *) native_start},
        {"stop", "()Z", (void *) native_stop},
        {"isRunning", "()Z", (void *) native_is_running},
        {"lastError", "()Ljava/lang/String;", (void *) native_last_error},
    };

    jint result = (*env)->RegisterNatives(
            env, clazz, methods, sizeof(methods) / sizeof(methods[0]));
    (*env)->DeleteLocalRef(env, clazz);
    return result == JNI_OK ? JNI_VERSION_1_6 : JNI_ERR;
}
