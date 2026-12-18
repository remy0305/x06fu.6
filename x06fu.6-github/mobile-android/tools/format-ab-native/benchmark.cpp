#include <jni.h>
#include <android/asset_manager_jni.h>
#include <net.h>
#include <gpu.h>
#include <mat.h>
#include <memory>

struct Session { ncnn::Net net; bool gpu; };
static void fail(JNIEnv* e,const char* msg){e->ThrowNew(e->FindClass("java/lang/IllegalStateException"),msg);}
extern "C" JNIEXPORT jlong JNICALL Java_com_swishai_mobile_ModelFormatBenchmarkTest_ncnnCreate(JNIEnv* e,jclass,jobject assets,jboolean gpu,jboolean fp16){
    auto s=std::make_unique<Session>();s->gpu=gpu;
    if(gpu){ncnn::create_gpu_instance();if(ncnn::get_gpu_count()==0){ncnn::destroy_gpu_instance();fail(e,"No NCNN Vulkan GPU available");return 0;}}
    s->net.opt.num_threads=4;s->net.opt.use_vulkan_compute=gpu;
    s->net.opt.use_fp16_storage=fp16;s->net.opt.use_fp16_packed=fp16;s->net.opt.use_fp16_arithmetic=fp16;
    auto manager=AAssetManager_fromJava(e,assets);
    if(s->net.load_param(manager,"format-ab/ncnn/model.ncnn.param")||s->net.load_model(manager,"format-ab/ncnn/model.ncnn.bin")){
        s->net.clear();if(gpu)ncnn::destroy_gpu_instance();fail(e,"Cannot load NCNN test model");return 0;
    }
    return reinterpret_cast<jlong>(s.release());
}
extern "C" JNIEXPORT jfloatArray JNICALL Java_com_swishai_mobile_ModelFormatBenchmarkTest_ncnnForward(JNIEnv* e,jclass,jlong handle,jobject buffer){
    auto s=reinterpret_cast<Session*>(handle);auto data=static_cast<float*>(e->GetDirectBufferAddress(buffer));
    if(!s||!data){fail(e,"Invalid NCNN input buffer");return nullptr;}
    ncnn::Mat input(416,416,3,data);auto extractor=s->net.create_extractor();ncnn::Mat output;
    if(extractor.input("in0",input)||extractor.extract("out0",output)){fail(e,"NCNN extraction failed");return nullptr;}
    ncnn::Mat unpacked;ncnn::convert_packing(output,unpacked,1);
    if(unpacked.elemsize!=4){fail(e,"NCNN output is not float32");return nullptr;}
    int count=unpacked.w*unpacked.h*unpacked.c;if(count!=9*3549){fail(e,"Unexpected NCNN output size");return nullptr;}
    auto values=e->NewFloatArray(count);e->SetFloatArrayRegion(values,0,count,static_cast<const float*>(unpacked));return values;
}
extern "C" JNIEXPORT void JNICALL Java_com_swishai_mobile_ModelFormatBenchmarkTest_ncnnClose(JNIEnv*,jclass,jlong handle){
    auto s=reinterpret_cast<Session*>(handle);if(!s)return;bool gpu=s->gpu;delete s;if(gpu)ncnn::destroy_gpu_instance();
}
