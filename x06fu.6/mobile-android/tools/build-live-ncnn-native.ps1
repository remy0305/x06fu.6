$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
$ncnnRoot=Join-Path $root '.tools/ncnn-sdk/ncnn-20260526-android-vulkan-shared/arm64-v8a'
$cmake=Join-Path $root '.tools/sdk/cmake/3.22.1/bin/cmake.exe'
$ndk=Join-Path $root '.tools/sdk/ndk/28.2.13676358'
$nativeBuild=Join-Path $root '.tools/live-ncnn-native-r28'
& $cmake -S "$PSScriptRoot/live-ncnn-native" -B $nativeBuild -G Ninja "-DCMAKE_MAKE_PROGRAM=$root/.tools/sdk/cmake/3.22.1/bin/ninja.exe" "-DCMAKE_TOOLCHAIN_FILE=$ndk/build/cmake/android.toolchain.cmake" -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-26 -DANDROID_STL=c++_shared -DCMAKE_BUILD_TYPE=Release "-DNCNN_ROOT=$ncnnRoot"
if($LASTEXITCODE){throw 'Live NCNN JNI configuration failed'}
& $cmake --build $nativeBuild
if($LASTEXITCODE){throw 'Live NCNN JNI build failed'}
$destination=Join-Path $root 'app/src/main/jniLibs/arm64-v8a'
New-Item -ItemType Directory -Force $destination | Out-Null
Copy-Item -LiteralPath "$nativeBuild/libswish_ncnn.so","$ncnnRoot/lib/libncnn.so","$ndk/toolchains/llvm/prebuilt/windows-x86_64/sysroot/usr/lib/aarch64-linux-android/libc++_shared.so" -Destination $destination -Force
