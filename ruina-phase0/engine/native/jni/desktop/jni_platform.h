/*
 * Phase 0 of the desktop port, throwaway code (GPL v3 or later, like the files it is used by).
 * What the JNI code takes from the NDK, for a build with the JDK's jni.h.
 */
#ifndef JNI_PLATFORM_H
#define JNI_PLATFORM_H

#include <jni.h>

#ifdef CR_DESKTOP_JVM
// The JDK declares AttachCurrentThread(void **, void *), the NDK (JNIEnv **, void *)
#define CR_JNI_ENV_PP(p) (reinterpret_cast<void **>(p))
#else
#define CR_JNI_ENV_PP(p) (p)
#endif

#endif
