# Developer notes

## Reference device

| Specification | Value |
|---|---|
| Phone | POCO F7 Ultra |
| OS | Android 17 |
| SoC | Qualcomm Snapdragon 8 Elite |
| CPU | 64-bit ARM, octa-core (up to 4.32 GHz) |
| GPU | Adreno 830 (not used by this CPU-only build) |
| RAM | 12 GB or 16 GB LPDDR5X; exact handset configuration not confirmed |
| Storage | 256 GB or 512 GB UFS 4.1; exact handset configuration not confirmed |
| Model | NVIDIA Nemotron Labs Dory 2.0 4B, Q4_K_M GGUF (2.78 GB) |
| APK | Android build 3, 56.2 MB |
| Verification | APK compilation and native payload passed; physical-device inference result not yet recorded |

[Manufacturer specifications](https://www.po.co/global/product/poco-f7-ultra/specs/)

## Technical design

- CPU-only ARM64 build using Android NDK and NVIDIA's documented Dory-compatible llama.cpp fork, pinned to commit c7a2009584dce855eb7dece379010e89f1ceb521.
- Q4_K_M weights, 4096-token context, two loops, six CPU threads; these are conservative initial choices, not measured optimum settings.
- Native executable packaged in the APK and launched from the extracted native-library directory. Local OpenAI-compatible SSE chat streaming. No external API key.
- Offline microphone via Android SpeechRecognizer.createOnDeviceSpeechRecognizer.
- Android 12+, approximately 3 GB free disk required, 12 GB RAM recommended.
- Model source: https://huggingface.co/netprojects/Nemotron-Labs-Dory2.0-4B-GGUF
- NVIDIA documentation: https://huggingface.co/nvidia/NVIDIA-Nemotron-Labs-Dory2.0-4B-GGUF
- Upstream support: https://github.com/ggml-org/llama.cpp/pull/32766

## Build

GitHub Actions builds a debug APK using JDK 17, Gradle 8.9, Android SDK 35 and NDK 27.2.12479018. To build locally with those tools, CMake and Ninja installed:

```sh
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/27.2.12479018"
bash scripts/build-engine.sh
gradle assembleDebug
```

The APK is at `app/build/outputs/apk/debug/app-debug.apk`. Model weights are not embedded or redistributed. The weights use the NVIDIA OpenMDW license 1.1; review the model card and terms separately. The bundled llama.cpp license is included in APK assets.

## Status

Prototype. Android SDK/NDK compilation and APK packaging passed in build 3; physical-phone inference still needs verification. CPU inference speed, battery impact, native process startup, and offline speech availability must be measured on actual Android hardware.

Acceptance: install APK, download/verify weights, start in airplane mode, ask a question, see a real streamed answer, dictate offline, and repeat after app restart. No simulated answers.
