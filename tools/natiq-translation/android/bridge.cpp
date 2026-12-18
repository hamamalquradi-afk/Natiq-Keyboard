// SPDX-License-Identifier: GPL-3.0-only
#include <jni.h>
#include <memory>
#include <string>
#include <mutex>
#include "slimt/Frontend.hh"
#include "slimt/Model.hh"
#include "slimt/Response.hh"

namespace {
std::mutex guard;
std::shared_ptr<slimt::Model> model;
std::string active;
std::string bytes(JNIEnv *env, jbyteArray a) {
    const auto n = env->GetArrayLength(a);
    std::string result(n,0);
    env->GetByteArrayRegion(a,0,n,reinterpret_cast<jbyte*>(result.data()));
    return result;
}
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_helium314_keyboard_latin_LocalEngine_translate(JNIEnv *env, jobject, jbyteArray dir, jbyteArray text) {
    try {
        std::lock_guard<std::mutex> lock(guard);
        auto path=bytes(env,dir);
        auto input=bytes(env,text);
        if (env->ExceptionCheck() || input.empty() || input.size()>4096) return nullptr;
        if (!model || active!=path) {
            model.reset();
            slimt::Model::Config cfg;
            cfg.decoder_layers=4;
            slimt::Package<std::string> pkg;
            pkg.model=path+"/weights";
            pkg.vocabulary=path+"/vocab";
            pkg.shortlist=path+"/shortlist";
            model=std::make_shared<slimt::Model>(cfg,pkg);
            active=path;
        }
        slimt::Config options;
        options.cache_size=0;
        slimt::Blocking service(options);
        auto result=service.translate(model,{input},slimt::Options{});
        if (result.empty()) return nullptr;
        const auto &output=result.front().target.text;
        if (output.empty() || output.size()>16384) return nullptr;
        auto data=env->NewByteArray(static_cast<jsize>(output.size()));
        if(data)env->SetByteArrayRegion(data,0,output.size(),reinterpret_cast<const jbyte*>(output.data()));
        return data;
    } catch(...) { return nullptr; }
}

extern "C" JNIEXPORT void JNICALL
Java_helium314_keyboard_latin_LocalEngine_release(JNIEnv *, jobject) {
    std::lock_guard<std::mutex> lock(guard);
    model.reset();
    active.clear();
}
