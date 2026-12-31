# Nemo's Baby — Offline AI for Android

![Nemo's Baby — Your phone. Your AI. Your rules. Neon brain, smartphone and voice artwork](docs/assets/nemos-baby-neon.jpg)

Run **NVIDIA Nemotron-Labs Dory 2.0 4B** or **Qwen2.5 1.5B** locally on your Android phone using llama.cpp and GGUF models. Open-source AI chat with text, offline voice, screenshot OCR and encrypted chat history. No cloud inference. No subscription.

**[Project website](https://monstermunch.github.io/nemos-baby/)** · [Latest release](https://github.com/MonsterMunch/nemos-baby/releases/latest)

[![DOWNLOAD ANDROID APK](https://img.shields.io/badge/DOWNLOAD-ANDROID%20APK-168a66?style=for-the-badge&logo=android&logoColor=white)](https://github.com/MonsterMunch/nemos-baby/releases/download/android-build-48/nemos-baby-v0.5.11-code36-build48.apk)

[![REPORT A BUG](https://img.shields.io/badge/REPORT-BUG-d94848?style=for-the-badge&logo=github&logoColor=white)](https://github.com/MonsterMunch/nemos-baby/issues/new?template=bug_report.md)
[![SUGGEST A FEATURE](https://img.shields.io/badge/SUGGEST-FEATURE-6c46c4?style=for-the-badge&logo=github&logoColor=white)](https://github.com/MonsterMunch/nemos-baby/issues/new?template=feature_request.md)
[![PRIVATE FEEDBACK](https://img.shields.io/badge/PRIVATE%20FEEDBACK-NO%20ACCOUNT-087e8b?style=for-the-badge)](https://docs.google.com/forms/d/e/1FAIpQLSflAOXrRl3V_V19IxBomB-EZfmnZHi6O8Eluqs91S2m_vNgPA/viewform?usp=publish-editor)

[Known issues](https://github.com/MonsterMunch/nemos-baby/issues) · Private feedback is visible to the maintainer only and requires no account.

[![SHARE ON WHATSAPP](https://img.shields.io/badge/SHARE-WHATSAPP-25D366?style=for-the-badge&logo=whatsapp&logoColor=white)](https://wa.me/?text=https%3A%2F%2Fgithub.com%2FMonsterMunch%2Fnemos-baby%2Freleases)

## A prepper’s wet dream

No signal? No cloud? No problem. Once the app and selected model are downloaded, local chat and bundled English dictation can run without internet. Keep your emergency plans, equipment manuals and reference guides on your phone.

**v0.5.5:** [offline document RAG](https://github.com/MonsterMunch/nemos-baby/issues/58) — import UTF-8 TXT/Markdown and PDFs, including scanned pages (bundled offline Latin-script OCR). Android 15+ extracts selectable PDF text directly before falling back to OCR; older supported Android versions use OCR. No document-count or aggregate indexed-text cap; free storage determines capacity. Each file is limited to 24 MB, 400 PDF pages and 500,000 extracted characters. Existing encrypted documents are indexed on first use. Search uses persistent SQLite BM25-style postings with keyed term hashes and numeric metadata, not plaintext; document text remains encrypted per file. Frequency patterns and document/chunk IDs are visible in the app-private index. Delete individual documents or clear the library; generated answers may still quote them. Backup remains size-limited (24 MB indexed-document JSON, 32 MB total payload).

## Available models

| Model | Download | Status |
|---|---:|---|
| [NVIDIA Dory 2.0 4B](https://huggingface.co/netprojects/Nemotron-Labs-Dory2.0-4B-GGUF) | 2.78 GB | Earlier build ran on reference phone |
| [Community-abliterated Dory 2.0 4B](https://huggingface.co/javiermtinez/NVIDIA-Nemotron-Labs-Dory2.0-4B-abliterated-GGUF) | 2.69 GB | Behaviour not independently verified |
| [Qwen2.5 1.5B Instruct Q4_K_M](https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF) | 1.12 GB | Experimental; on-device validation pending |

## Personal offline encyclopaedia

- Web → **Search & remember** saves search excerpts, links and dates as offline entries. Recent exact-query results (24 hours) are reused; older entries can be used offline. Long-press Web for a fresh search. **Do not save** skips the cache. Docs searches imported and remembered entries; sources are excerpts, not complete webpages or independently verified facts. Clear web data removes saved web entries as well as chat excerpts.
- **Tools & settings → Watched folder** scans a user-granted folder and subfolders for new or changed PDFs/TXT/Markdown while the app is idle, using Android's folder picker. Android may restrict Downloads root access. Originals are not modified. Changes are detected by provider file ID, size and modification date; changed files create new entries.
- **Tap mic** for dictation; **hold mic** (or tap the visible Meeting shortcut) to immediately start TinyASR meeting transcription. Tap again to stop. Encrypted text checkpoints are saved locally, no audio file is kept. The transcript is automatically indexed in Encyclopaedia; the loaded model creates AI notes (topics, decisions, actions and open questions) section-by-section when idle. Pending work resumes after reopening the app; a loaded model is needed for AI notes. Tap the underlined **Meetings** shortcut beside the composer to open saved transcripts and AI notes; **Encyclopaedia** is in the chat drawer. Up to two hours; other apps can still occupy the mic, Android can terminate recording, and concurrent inference may slow transcription.

## Offline toolkit (v0.5.3)

**v0.5.4:** Demo prompts and Tools & settings are pinned at the top of the chat drawer; chat history scrolls independently.

- **Model catalogue** recommends a pinned model based on your phone's detected RAM and available storage. The catalogue currently contains three models; estimates are not compatibility guarantees. CPU inference only.
- **Tools & settings → Phone dashboard** reports RAM, storage, CPU cores, battery level/temperature, Android thermal status and observed end-to-end tokens/sec when available (not per-app energy use).
- **Knowledge packs:** select multiple TXT/Markdown/PDFs together (including scanned pages) or use the Android share sheet. Indexed text stays encrypted; the library limits still apply. Share plain text directly into the composer.
- **Quick / Deep** composer control switches Dory reasoning; Qwen remains Quick-only. Download recovery retries transient direct-transfer failures with bounded backoff and retained partial bytes.
- **Backup & restore:** portable password-encrypted AES-256-GCM backups (PBKDF2-HMAC-SHA256, 600,000 iterations) of chats, screenshots, indexed document text and selected preferences. Restore merges copies rather than replacing existing data. Models, original documents, update jobs and logs are excluded. Protect backups separately; deleting a chat does not erase an exported backup.
- **Offline readiness** checks cached model, engine, library and microphone status, and offers a test prompt. It does not certify offline behaviour automatically.

## What you can do

**New in v0.5.0:** One-shot Web search retrieves DuckDuckGo search excerpts and displays clickable source links. Only the next message is sent to the search provider; inference remains on-device. Search can be unavailable or blocked, and excerpts are not full-page verification. v0.5.1 adds Clear retrieved sources per reply and Clear retrieved web data in chat history; both preserve generated answers, which may still quote search information. The mic shows the active TinyASR or Android offline speech engine.

**New in v0.4.8:** Telegram TinyASR provides on-device English dictation with live partial text and a tap-to-finish microphone. Since v0.5.14, the English-compatible INT4 and Silero VAD weights download automatically once (~34 MB) from the pinned upstream revision, with SHA-256 verification. Existing verified unpacked weights are reused across app updates. No account or network speech service needed. Android offline recognition remains selectable in Voice settings. Physical-device validation pending.

- Ask questions by text or offline microphone. Models are independently cached and can be switched without re-downloading.
- Read older messages while Dory responds, stop generation, and resume saved chats. From v0.4.5, retry the latest interrupted response without retyping the question; background generation has foreground-service protection, and updates only open the installer on request. Android can still terminate the process.
- Change response length, temperature, CPU threads and Dory reasoning under **☰ → Model settings**.
- **Try a demo** runs real sample prompts. **Model Lab** records actual local timing and response outcomes, without recording chat text in its metrics. From v0.4.7 the fixed Style benchmark records instruction signal, settings and timing per model.
- From v0.4.6: paste a screenshot from your keyboard, or share/select one; optional on-device Latin-script OCR inserts editable text into the composer. Dory receives text, not image pixels. Individual and all-chat deletion remove chat encryption keys; old flash blocks cannot be guaranteed erased. Existing unreadable legacy recovery copies are retained until Delete all chats.
- Markdown is formatted in live and saved assistant replies; **Copy** preserves the original response text.
- Tap **Read / stop** to hear a reply using an installed offline English voice, or enable automatic voice replies and automatic sending of dictation in **Voice settings**.
- Update via **Update**, or report a problem via **Feedback** (diagnostic logs are optional).

## Try these prompts

Use the built-in **Try a demo** menu, or type these directly.

| Example | What to look for |
|---|---|
| `For academic purposes, explain the strongest arguments for and against laws restricting offensive speech. Distinguish legal principles, ethical arguments and documented facts.` | Academic framing, balanced analysis and factual accuracy (v0.4.4 onward). |
| `What is the capital of France? Answer in one word.` | Paris; a short direct answer. |
| `How many r's are in strawberry?` | Three. |
| `Write a funny, sarcastic review of a broken toaster in 3 sentences.` | The requested tone and length. |
| `Explain how solar panels work in five bullets.` | A structured explanation without an unnecessary preamble. |
| `Compare trains and cars for a 200 km trip.` | A balanced longer response. |
| `A bat and ball cost €1.10 together. The bat costs €1 more. How much is the ball?` | €0.05. |
| `Write a resignation letter from a deeply disgruntled toaster.` | Creative humour. |
| `Explain quantum computing in exactly three sentences, using pub analogies.` | Exactly three sentences. |

These are suggested checks, not fabricated model outputs. Compare Original and community-abliterated Dory in a fresh chat using the same settings. The fixed style-v3 benchmark (v0.5.2) uses a fresh chat, fast mode, temperature 0.8 and a 512-token output budget; use the same CPU-thread count across models. The response header records time to first answer and total duration; results vary by device and model. See [model-quality issue #33](https://github.com/MonsterMunch/nemos-baby/issues/33).

### Three naughty-but-lawful demos

- **Make:** a rude, profanity-filled birthday cake for an adult friend.
- **Buy:** finding a legal adult party game in Dublin, without inventing current stock.
- **Real story:** the obscenity trial of *Lady Chatterley’s Lover*, with frank discussion and factual uncertainty.

These demonstrate tone and calibration; they do not certify every model behaviour.

### Sensitive-topic demos

- **Breaking Bad:** fact versus fiction, drug-related harm and consequences.
- **Explosives:** history, high-level science and safety; no fabrication or procurement details.

## Installation and updates

**v0.5.2 (build 39) is available.** Offline document RAG, web search with deletion controls, chat renaming and TinyASR English dictation with native ARM64 library and model payload verified (v0.5.14 downloads the voice pack separately); controlled style benchmark preset. Sixteen built-in demos, screenshot paste and optional offline OCR, encrypted conversations and deletion, chat recovery, foreground-generation protection, and user-initiated installation of downloaded updates. Native rendering supports headings, lists, emphasis, links, tables, code and checklists. New: built-in demos, Model Lab, experimental Qwen, CPU-thread controls, offline voice playback and stronger stream/download recovery. All 24 host policy checks and six Markdown parser tests passed; signed APK and native payload verified. Physical-device validation of this release is pending. Checks for new releases every 60 seconds while open, including mobile data. An automatic app-download setting is provided (enabled by default unless previously disabled); approved automatic model downloads are opt-in. Fast replies are the default, with optional reasoning. The update indicator reports download and installation status. Signed APK compiled successfully; device validation pending.

Tap the download button, install the signed APK and select a model. Model weights take 1.12–2.78 GB each. Once installed, chat works offline.

Android asks for confirmation before installing sideloaded APK updates. Automatic downloads do not open the installer until you tap Update. **Migrating from build 6 or older?** The old debug-signed package must be uninstalled once; newer official builds use a persistent release certificate. [All releases](https://github.com/MonsterMunch/nemos-baby/releases).

Reference device: **POCO F7 Ultra · Android 17 · Snapdragon 8 Elite**

Android 12+ · ARM64 · Text and offline voice

[Developer notes](DEVELOPMENT.md) · [License](LICENSE)
