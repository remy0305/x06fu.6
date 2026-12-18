$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$ncnnRoot = Join-Path $root '.tools/ncnn-sdk/ncnn-20260526-android-vulkan-shared/arm64-v8a'
$cmake = Join-Path $root '.tools/sdk/cmake/3.22.1/bin/cmake.exe'
$ndk = Join-Path $root '.tools/sdk/ndk/28.2.13676358'
$nativeBuild = Join-Path $root '.tools/format-ab-native-r28'
& $cmake -S "$PSScriptRoot/format-ab-native" -B $nativeBuild -G Ninja "-DCMAKE_MAKE_PROGRAM=$root/.tools/sdk/cmake/3.22.1/bin/ninja.exe" "-DCMAKE_TOOLCHAIN_FILE=$ndk/build/cmake/android.toolchain.cmake" -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-24 -DANDROID_STL=c++_shared -DCMAKE_BUILD_TYPE=Release "-DNCNN_ROOT=$ncnnRoot"
if ($LASTEXITCODE) { throw 'NCNN JNI configuration failed' }
& $cmake --build $nativeBuild
if ($LASTEXITCODE) { throw 'NCNN JNI build failed' }
$destination = Join-Path $root 'app/src/androidTest/jniLibs/arm64-v8a'
New-Item -ItemType Directory -Force $destination | Out-Null
Copy-Item -LiteralPath "$nativeBuild/libformat_ab.so" -Destination $destination -Force
Copy-Item -LiteralPath "$ncnnRoot/lib/libncnn.so" -Destination $destination -Force
Copy-Item -LiteralPath "$ndk/toolchains/llvm/prebuilt/windows-x86_64/sysroot/usr/lib/aarch64-linux-android/libc++_shared.so" -Destination $destination -Force
