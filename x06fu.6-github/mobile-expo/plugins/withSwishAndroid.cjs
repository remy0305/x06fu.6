const {withAndroidManifest, withAppBuildGradle, withProjectBuildGradle, withGradleProperties} = require('expo/config-plugins');

module.exports = function withSwishAndroid(config) {
  config = withAndroidManifest(config, mod => {
    const application = mod.modResults.manifest.application[0].$;
    application['android:icon'] = '@drawable/island_icon';
    application['android:roundIcon'] = '@drawable/island_icon';
    return mod;
  });
  config = withAppBuildGradle(config, mod => {
    const marker = '// SwishAI Java 17 engine desugaring';
    if (!mod.modResults.contents.includes(marker)) mod.modResults.contents += `
${marker}
android {
    externalNativeBuild {
        cmake { buildStagingDirectory = System.getenv('SWISH_NATIVE_BUILD_ROOT') ? file("\${System.getenv('SWISH_NATIVE_BUILD_ROOT')}/a") : file("\${rootDir}/../.cxx") }
    }
    defaultConfig {
        externalNativeBuild {
            cmake { arguments '-DCMAKE_OBJECT_PATH_MAX=250' }
        }
    }
    compileOptions {
        sourceCompatibility JavaVersion.VERSION_17
        targetCompatibility JavaVersion.VERSION_17
        coreLibraryDesugaringEnabled true
    }
}
dependencies { coreLibraryDesugaring 'com.android.tools:desugar_jdk_libs:2.1.4' }
`;
    mod.modResults.contents = mod.modResults.contents
      .replace(/CMAKE_OBJECT_PATH_MAX=\d+/g, 'CMAKE_OBJECT_PATH_MAX=250')
      .replace('cmake { buildStagingDirectory = file("${rootDir}/../.cxx") }',
        'cmake { buildStagingDirectory = System.getenv(\'SWISH_NATIVE_BUILD_ROOT\') ? file("${System.getenv(\'SWISH_NATIVE_BUILD_ROOT\')}/a") : file("${rootDir}/../.cxx") }');
    if (!mod.modResults.contents.includes('// SwishAI model asset storage'))
      mod.modResults.contents += "\n// SwishAI model asset storage\nandroid { androidResources { noCompress 'onnx', 'task' } }\n";
    return mod;
  });
  config = withProjectBuildGradle(config, mod => {
    const marker = '// SwishAI short native library paths';
    if (!mod.modResults.contents.includes(marker)) mod.modResults.contents += `
${marker}
subprojects { nativeProject ->
    nativeProject.plugins.withId('com.android.library') {
        nativeProject.android {
            externalNativeBuild {
                cmake { buildStagingDirectory = rootProject.file("../.cxx/\${nativeProject.name}") }
            }
            defaultConfig {
                externalNativeBuild {
                    cmake { arguments '-DCMAKE_OBJECT_PATH_MAX=240' }
                }
            }
        }
    }
}
`;
    return mod;
  });
  return withGradleProperties(config, mod => {
    for (const [key, value] of Object.entries({
      reactNativeArchitectures: 'arm64-v8a,x86_64',
      'org.gradle.workers.max': '2',
      'android.packagingOptions.pickFirsts': '**/libc++_shared.so',
    })) {
      mod.modResults = mod.modResults.filter(p => p.type !== 'property' || p.key !== key);
      mod.modResults.push({type: 'property', key, value});
    }
    return mod;
  });
};
