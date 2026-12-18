#include <jni.h>
#include <android/asset_manager_jni.h>
#include <net.h>
#include <memory>

static void fail(JNIEnv* e,const char* message){e->ThrowNew(e->FindClass("java/lang/IllegalStateException"),message);}
extern "C" JNIEXPORT jlong JNICALL Java_com_swishai_mobile_NcnnRuntime_create(JNIEnv* e,jclass,jobject assets){
    auto net=std::make_unique<ncnn::Net>();
    net->opt.num_threads=4;net->opt.use_vulkan_compute=false;
    net->opt.use_fp16_storage=true;net->opt.use_fp16_packed=true;net->opt.use_fp16_arithmetic=true;
    auto manager=AAssetManager_fromJava(e,assets);
    if(net->load_param(manager,"ncnn/model.ncnn.param")||net->load_model(manager,"ncnn/model.ncnn.bin")){
        fail(e,"Cannot load NCNN basketball model");return 0;
    }
    return reinterpret_cast<jlong>(net.release());
}
extern "C" JNIEXPORT jfloatArray JNICALL Java_com_swishai_mobile_NcnnRuntime_forward(JNIEnv* e,jclass,jlong handle,jobject buffer){
    auto net=reinterpret_cast<ncnn::Net*>(handle);auto data=static_cast<float*>(e->GetDirectBufferAddress(buffer));
    if(!net||!data||e->GetDirectBufferCapacity(buffer)!=416*416*3){fail(e,"Invalid NCNN input buffer");return nullptr;}
    ncnn::Mat input(416,416,3,data);auto extractor=net->create_extractor();ncnn::Mat output;
    if(extractor.input("in0",input)||extractor.extract("out0",output)){fail(e,"NCNN inference failed");return nullptr;}
    ncnn::Mat unpacked;ncnn::convert_packing(output,unpacked,1);
    if(unpacked.elemsize!=4||unpacked.w*unpacked.h*unpacked.c!=9*3549){fail(e,"Unexpected NCNN output layout");return nullptr;}
    auto values=e->NewFloatArray(9*3549);if(!values)return nullptr;
    if(unpacked.dims<=2)e->SetFloatArrayRegion(values,0,9*3549,static_cast<const float*>(unpacked));
    else for(int channel=0;channel<unpacked.c;channel++)e->SetFloatArrayRegion(values,channel*unpacked.w*unpacked.h,unpacked.w*unpacked.h,unpacked.channel(channel));
    return values;
}
extern "C" JNIEXPORT void JNICALL Java_com_swishai_mobile_NcnnRuntime_destroy(JNIEnv*,jclass,jlong handle){delete reinterpret_cast<ncnn::Net*>(handle);}
