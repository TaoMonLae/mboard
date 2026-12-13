// JNI consumes bounded UTF-8 byte arrays, never JNI's modified UTF-8 encoding.
#include <jni.h>
#include "network.hpp"

namespace {
using namespace mboard;

std::string stringOf(JNIEnv *env, jbyteArray data) {
    require(data);
    const auto size = env->GetArrayLength(data);
    require(size > 0 && size <= 32768);
    std::string text(size, '\0');
    env->GetByteArrayRegion(data, 0, size, reinterpret_cast<jbyte *>(text.data()));
    require(!env->ExceptionCheck() && text.find('\0') == std::string::npos);
    return text;
}

Network &model(jlong address) {
    require(address != 0);
    return *reinterpret_cast<Network *>(address);
}
}

extern "C" JNIEXPORT jlong JNICALL
Java_org_eimg_mboard_translation_Decoder_create(JNIEnv *env, jobject, jbyteArray directory) {
    try {
        auto network = new mboard::Network(stringOf(env, directory));
        return reinterpret_cast<jlong>(network);
    } catch (...) { return 0; }
}

extern "C" JNIEXPORT void JNICALL
Java_org_eimg_mboard_translation_Decoder_release(JNIEnv *, jobject, jlong address) {
    delete reinterpret_cast<mboard::Network *>(address);
}

extern "C" JNIEXPORT jint JNICALL
Java_org_eimg_mboard_translation_Decoder_tokens(JNIEnv *env, jobject, jlong address, jbyteArray text) {
    try {
        return static_cast<jint>(model(address).encode(stringOf(env, text)).size());
    } catch (...) { return -1; }
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_org_eimg_mboard_translation_Decoder_generate(JNIEnv *env, jobject, jlong address,
                                                  jbyteArray input, jboolean toBurmese, jobject stop) {
    try {
        auto type = env->GetObjectClass(stop);
        if (!type) return nullptr;
        auto get = env->GetMethodID(type, "get", "()Z");
        if (!get) return nullptr;
        auto cancelled = [=]() {
            const bool value = env->CallBooleanMethod(stop, get);
            return env->ExceptionCheck() || value;
        };
        if (cancelled()) return nullptr;
        const auto target = toBurmese ? mboard::burmese : mboard::english;
        auto text = model(address).translate(stringOf(env, input), target, cancelled);
        if (text.empty() || cancelled()) return nullptr;
        const auto size = static_cast<jsize>(text.size());
        jbyteArray output = env->NewByteArray(size);
        if (output)
            env->SetByteArrayRegion(output, 0, size, reinterpret_cast<const jbyte *>(text.data()));
        return output;
    } catch (...) { return nullptr; }
}
