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
| Verification | APK compilation and native payload passed; successful text replies observed on reference phone; microphone and long generation issues reported |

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

Build 3 was compiled and text inference was observed working on the POCO F7 Ultra. User-reported issues #1–#8 are addressed in the 0.2.0 source update; device verification of the new build is pending. CPU inference speed, battery impact, native process startup, and offline speech availability must be measured on actual Android hardware.

Acceptance: install APK, download/verify weights, start in airplane mode, ask a question, see a real streamed answer, dictate offline, and repeat after app restart. No simulated answers.

## 0.2.0 changes

- Familiar mobile chat, real timestamps and elapsed response duration, direct-answer default, Stop and a 90-second deadline, progress indicator, custom icon and reactive native brain.
- Optional third-party abliterated Dory Q4_K_M (2.69 GB) with pinned SHA-256. Original model is default. Both model files are stored separately. See [modified model card](https://huggingface.co/javiermtinez/NVIDIA-Nemotron-Labs-Dory2.0-4B-abliterated-GGUF).
- Offline speech language download via Android's speech service; no cloud fallback.
- Android share sheet and README share badge.

## 0.4.0 reliability and Model Lab

- Host regression checks: `bash scripts/test-policy.sh` (21 assertions; Java 17+). CI runs these before assembling the signed APK. These are policy tests, not Android device UI tests.
- Approximate context budgeting preserves the latest complete exchanges; the full chat remains saved locally. Empty SSE events no longer reset the watchdog.
- Model Lab retains up to 100 local operational samples (model, CPU threads, mode, first-answer latency, total latency, outcome, characters and engine completion tokens if returned). It never stores prompt or answer text in those metrics. Character throughput is explicitly labelled, not called tokens/sec.
- Experimental Qwen2.5-1.5B-Instruct Q4_K_M: [official weights](https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF), Apache-2.0, pinned revision `91cad51170dc346986eccefdc2dd33a9da36ead9`, SHA-256 `6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e`, 1,117,320,736 bytes. It uses the same pinned runtime without the Dory-specific loop override; Android model startup/performance are not yet verified.
- Voice playback selects an installed English Android TTS voice marked as non-network-required; no cloud fallback. Optional auto-read and auto-send dictation are disabled by default.
- Built-in demo prompts execute real inference. Memory recall and critical-thinking demos use the current chat; other demos default to a new chat.

## Markdown rendering

Replies use [Markwon 4.6.2](https://github.com/noties/Markwon) (Apache-2.0) and its CommonMark parser (BSD-2-Clause), with table, task-list and strikethrough extensions. Native rendering works offline; no image-loading or HTML execution plugin is enabled. The Copy action retains raw Markdown, including tables. Six JVM parser tests run in CI; Android visual rendering and selection still require device verification.
