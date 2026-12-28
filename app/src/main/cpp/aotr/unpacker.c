/*
 * Connects com.aotr.launcher.core.NativeLzma to the LZMA decoder by Igor Pavlov, the author of 7-Zip.
 */
#include <jni.h>
#include <stdlib.h>

#include "lzma/Lzma2Dec.h"

typedef struct {
    int version2;
    /* Contains a decoder for the first version, which is used on its own if that is what we need */
    CLzma2Dec decoder;
} Unpacker;

static void *allocate(ISzAllocPtr unused, size_t size) {
    return size ? malloc(size) : NULL;
}

static void release(ISzAllocPtr unused, void *address) {
    free(address);
}

static const ISzAlloc memory = {allocate, release};

/* Returns 0 if there isn't enough memory, or if the properties make no sense. */
JNIEXPORT jlong JNICALL
Java_com_aotr_launcher_core_NativeLzma_create(JNIEnv *env, jclass type, jbyteArray properties) {
    jsize length = (*env)->GetArrayLength(env, properties);
    Byte bytes[LZMA_PROPS_SIZE];
    Unpacker *unpacker;
    SRes result;
    if (length != 1 && length != LZMA_PROPS_SIZE) return 0;
    unpacker = malloc(sizeof(Unpacker));
    if (!unpacker) return 0;
    (*env)->GetByteArrayRegion(env, properties, 0, length, (jbyte *)bytes);

    unpacker->version2 = length == 1;
    Lzma2Dec_CONSTRUCT(&unpacker->decoder)
    if (unpacker->version2) {
        result = Lzma2Dec_Allocate(&unpacker->decoder, bytes[0], &memory);
        if (result == SZ_OK) Lzma2Dec_Init(&unpacker->decoder);
    }
    else {
        result = LzmaDec_Allocate(&unpacker->decoder.decoder, bytes, LZMA_PROPS_SIZE, &memory);
        if (result == SZ_OK) LzmaDec_Init(&unpacker->decoder.decoder);
    }
    if (result == SZ_OK) return (jlong)(intptr_t)unpacker;
    free(unpacker);
    return 0;
}

/* Returns the number of bytes it used in the upper half and the number of bytes it made in the lower one, or -1. */
JNIEXPORT jlong JNICALL
Java_com_aotr_launcher_core_NativeLzma_unpack(JNIEnv *env, jclass type, jlong address, jbyteArray packed, jint start, jint length,
                                              jbyteArray buffer, jint offset, jint count) {
    Unpacker *unpacker = (Unpacker *)(intptr_t)address;
    SizeT used = (SizeT)length, made = (SizeT)count;
    ELzmaStatus status;
    SRes result = SZ_ERROR_MEM;
    Byte *in = (*env)->GetPrimitiveArrayCritical(env, packed, NULL);
    Byte *out = in ? (*env)->GetPrimitiveArrayCritical(env, buffer, NULL) : NULL;
    if (out) {
        if (unpacker->version2) {
            result = Lzma2Dec_DecodeToBuf(&unpacker->decoder, out + offset, &made, in + start, &used, LZMA_FINISH_ANY, &status);
        }
        else result = LzmaDec_DecodeToBuf(&unpacker->decoder.decoder, out + offset, &made, in + start, &used, LZMA_FINISH_ANY, &status);
        (*env)->ReleasePrimitiveArrayCritical(env, buffer, out, 0);
    }
    if (in) (*env)->ReleasePrimitiveArrayCritical(env, packed, in, JNI_ABORT);
    return result == SZ_OK ? (jlong)used << 32 | (jlong)made : -1;
}

JNIEXPORT void JNICALL
Java_com_aotr_launcher_core_NativeLzma_destroy(JNIEnv *env, jclass type, jlong address) {
    Unpacker *unpacker = (Unpacker *)(intptr_t)address;
    LzmaDec_Free(&unpacker->decoder.decoder, &memory);
    free(unpacker);
}
