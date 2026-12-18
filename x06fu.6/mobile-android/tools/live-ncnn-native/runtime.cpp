#include <jni.h>
#include <android/asset_manager_jni.h>
#include <net.h>
#include <gpu.h>
#include <memory>
#include <mutex>

// 1.8: one Net per lane. The CPU lane is unchanged (FP16, 4 threads); an optional GPU lane runs the
// same weights through Vulkan so two frames can be inferred at the same time.
struct Session { ncnn::Net net; bool gpu=false; };
static std::mutex gpuLock; static int gpuUsers=0;
static void fail(JNIEnv* e,const char* message){e->ThrowNew(e->FindClass("java/lang/IllegalStateException"),message);}
static void releaseGpu(){std::lock_guard<std::mutex> l(gpuLock);if(--gpuUsers==0)ncnn::destroy_gpu_instance();}
extern "C" JNIEXPORT jlong JNICALL Java_com_swishai_mobile_NcnnRuntime_create(JNIEnv* e,jclass,jobject assets,jboolean gpu){
    if(gpu){
        std::lock_guard<std::mutex> l(gpuLock);
        if(gpuUsers==0)ncnn::create_gpu_instance();
        if(ncnn::get_gpu_count()==0){if(gpuUsers==0)ncnn::destroy_gpu_instance();fail(e,"No Vulkan GPU");return 0;}
        gpuUsers++;
    }
    auto s=std::make_unique<Session>();s->gpu=gpu;
    s->net.opt.num_threads=gpu?2:4;s->net.opt.use_vulkan_compute=gpu;
    s->net.opt.use_fp16_storage=true;s->net.opt.use_fp16_packed=true;s->net.opt.use_fp16_arithmetic=true;
    auto manager=AAssetManager_fromJava(e,assets);
    if(s->net.load_param(manager,"ncnn/model.ncnn.param")||s->net.load_model(manager,"ncnn/model.ncnn.bin")){
        bool g=s->gpu;s.reset();if(g)releaseGpu();fail(e,"Cannot load NCNN basketball model");return 0;
    }
    return reinterpret_cast<jlong>(s.release());
}
extern "C" JNIEXPORT jfloatArray JNICALL Java_com_swishai_mobile_NcnnRuntime_forward(JNIEnv* e,jclass,jlong handle,jobject buffer){
    auto s=reinterpret_cast<Session*>(handle);auto data=static_cast<float*>(e->GetDirectBufferAddress(buffer));
    if(!s||!data||e->GetDirectBufferCapacity(buffer)!=416*416*3){fail(e,"Invalid NCNN input buffer");return nullptr;}
    ncnn::Mat input(416,416,3,data);auto extractor=s->net.create_extractor();ncnn::Mat output;
    if(extractor.input("in0",input)||extractor.extract("out0",output)){fail(e,"NCNN inference failed");return nullptr;}
    ncnn::Mat unpacked;ncnn::convert_packing(output,unpacked,1);
    if(unpacked.elemsize!=4||unpacked.w*unpacked.h*unpacked.c!=9*3549){fail(e,"Unexpected NCNN output layout");return nullptr;}
    auto values=e->NewFloatArray(9*3549);if(!values)return nullptr;
    if(unpacked.dims<=2)e->SetFloatArrayRegion(values,0,9*3549,static_cast<const float*>(unpacked));
    else for(int channel=0;channel<unpacked.c;channel++)e->SetFloatArrayRegion(values,channel*unpacked.w*unpacked.h,unpacked.w*unpacked.h,unpacked.channel(channel));
    return values;
}
extern "C" JNIEXPORT void JNICALL Java_com_swishai_mobile_NcnnRuntime_destroy(JNIEnv*,jclass,jlong handle){
    auto s=reinterpret_cast<Session*>(handle);if(!s)return;bool g=s->gpu;delete s;if(g)releaseGpu();
}
