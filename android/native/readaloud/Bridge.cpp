#include <android/asset_manager_jni.h>
#include <jni.h>
#include <memory>
#include "Passage.hpp"

extern "C" JNIEXPORT jshortArray JNICALL
Java_org_eimg_mboard_speech_BurmeseVoice_render(JNIEnv *env, jobject, jobject assets, jstring text,
                                                 jintArray cursor, jobject cancelled) {
    try {
        auto manager = AAssetManager_fromJava(env, assets);
        if (!manager || env->GetArrayLength(cursor) != 1) return nullptr;
        std::unique_ptr<AAsset,decltype(&AAsset_close)> asset(
            AAssetManager_open(manager,"speech/Burmese.mbt",AASSET_MODE_BUFFER), AAsset_close);
        if (!asset || AAsset_isAllocated(asset.get())) return nullptr;
        auto data = static_cast<const uint8_t *>(AAsset_getBuffer(asset.get()));
        if (!data || AAsset_isAllocated(asset.get())) return nullptr;
        auto type = env->GetObjectClass(cancelled);
        auto get = env->GetMethodID(type,"get","()Z");
        if (!get) return nullptr;
        jint start = 0;
        env->GetIntArrayRegion(cursor,0,1,&start);
        std::u16string input(env->GetStringLength(text),0);
        env->GetStringRegion(text,0,input.size(),reinterpret_cast<jchar *>(input.data()));
        size_t offset = start;
        readaloud::Workers workers;
        readaloud::pool = &workers;
        auto pcm = readaloud::next(data,AAsset_getLength(asset.get()),input,offset,
                                    [&]{return env->CallBooleanMethod(cancelled,get);},2);
        start = jint(offset);
        env->SetIntArrayRegion(cursor,0,1,&start);
        auto output = env->NewShortArray(pcm.size());
        if (output && !pcm.empty()) env->SetShortArrayRegion(output,0,pcm.size(),pcm.data());
        return output;
    } catch (...) { return nullptr; }
}
