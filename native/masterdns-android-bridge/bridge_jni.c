#include <jni.h>
#include <stdlib.h>
#include <string.h>

/* JNI string conversion helpers called by the exported Go JNI entrypoints. */
char* GoJNIStringCopy(void *env_ptr, void *value_ptr) {
    if (value_ptr == NULL) return NULL;
    JNIEnv *env = (JNIEnv *)env_ptr;
    jstring value = (jstring)value_ptr;
    const char *utf = (*env)->GetStringUTFChars(env, value, NULL);
    if (utf == NULL) return NULL;
    size_t n = strlen(utf) + 1;
    char *copy = (char *)malloc(n);
    if (copy != NULL) memcpy(copy, utf, n);
    (*env)->ReleaseStringUTFChars(env, value, utf);
    return copy;
}

void GoJNIFree(char *value) {
    free(value);
}
