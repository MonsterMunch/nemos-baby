# ORAK — Requirements and onboard test traceability

**Baseline:** 1 January 2027. **Status:** reconstructed requirements baseline for David's review, not a previously approved specification.

## Product intent

ORAK is a fast, private, cumulative, offline-first Android knowledge vault. Recording, ingestion, indexing, evidence retrieval, knowledge review and diagnostics should work locally. Networking is opt-in for model or knowledge downloads, updates and explicitly configured GitHub reporting; private content must not leak. No daily briefing. Preserve user data and completed curation work across ordinary updates. Development changes are batched on main; regression is executed on the installed phone, not by the developer.

## Coverage snapshot

| Measure | Count |
|---|---:|
| Baseline product/operational requirements | 42 |
| Requirements with at least one executable onboard check | 34 (81.0%) |
| Requirements without an executable corresponding check | 8 (19.0%) |
| Distinct executable check IDs | 75 |
| Smoke-eligible check IDs (also in full) | 59 |
| Additional full-only check IDs | 16 |
| Distinct requirement-to-check links (many-to-many) | 91 |
| Always-blocked placeholder IDs (not counted as tests) | 5 |
| Full end-to-end device verification demonstrated by this audit | Not established |

This is **structural coverage, not pass rate or evidence of completed requirements**. Counts were extracted from the actual `check(id, name, ...)` calls in [PhoneSelfTest.java](https://github.com/MonsterMunch/orak/blob/main/app/src/main/java/ie/dory/pocket/PhoneSelfTest.java), staged big-bang source. Smoke/full eligibility follows the source branches. Model, voice packs, MiniLM, cancellation or dependent fixture failures can cause eligible checks to be blocked; even smoke need not execute every check. One of the 75 checks is fixture reset ISO-001; 74 exercise product behavior. Some checks exercise more than one requirement; each ID counts once per requirement and once in the global distinct count. Cleanup/reporting status IDs ISO-002, ISO-003 and SEM-003 are harness setup/cleanup records, not additional executable product checks. Five unconditional blocked placeholders below are not tests. The audit read source and historical issue titles/handover, not the phone's current execution report. No developer tests were run.

## Standing minimum coverage mandate (David, 1 January 2027)

[Coverage completion issue #141](https://github.com/MonsterMunch/orak/issues/141) is the continuing development priority. Each requirement needs at least **three distinct meaningful executable checks running on the actual phone**, normally normal behavior, negative/boundary behavior, and lifecycle/integration or performance as appropriate. Include real production paths, not merely helper checks; never inflate counts by splitting a single assertion, repeating a test or counting blocked placeholders. All observed failures must use the automatic local persistent journal and configured GitHub reporting pipeline with safe diagnostics, deduplication, retry and recurrence/recovery receipts. Do not send synthetic failures to GitHub. Device execution and successful reporting must be verified separately from structural coverage. Run automatically per installed version according to smoke/full scheduling; guided device prerequisites for microphone, actual touch, signed APK installation and migration cannot be counted as unattended coverage until implemented.

Current minimum-three coverage: **16/42** requirements (38.1%); **26/42** below three, including **8** with zero. Minimum **51** additional requirement-to-check links to reach three per requirement, not necessarily 51 distinct tests because a meaningful scenario may cover multiple requirements. Additional tests are required when risk warrants it. The hourly maintenance task will implement missing cases on the staging branch without publishing intermediate releases, maintain this matrix, and keep #141 open until relevant on-device evidence exists.

## Requirements-to-test matrix

Each requirement has a stable ID, acceptance intent, the number of distinct implemented phone checks directly exercising part of it, test IDs, and the material missing acceptance coverage. Zero means no mapped executable check, not necessarily missing implementation. A nonzero number means at least partial coverage, not full satisfaction. Fixture-level helpers are deliberately distinguished from actual touch, network and device workflows.

| Requirement | Acceptance intent | Phone checks | Existing IDs | Missing verification / next test |
|---|---|---:|---|---|
| REQ-001 | Local inference — Answer questions locally, offline; load and run a usable model with source-specific reasoning. | 4 | `DEV-001`, `LLM-001`, `LLM-002`, `LLM-003` | Native payload and limited prompt fixtures; verify airplane mode, streaming and varied model quality. |
| REQ-002 | Inference bounds and recovery — Respect context/output limits, timeouts and cancellation; visibly recover from stalls. | 2 | `POL-001`, `POL-002` | Policy boundaries only; exercise real cancellation, engine reset, retry and interrupted reply. |
| REQ-003 | Interaction responsiveness — Keep composer, scrolling, navigation and foreground requests responsive during curation, indexing and tests. | 1 | `UI-003` | Main-looper callback only; benchmark actual input-to-paint and time-to-first-token under contention; agree SLA. |
| REQ-004 | Model downloads and selection — Download and resume safely across lifecycle/network changes; rank compatible models and manage disk space. | 2 | `POL-003`, `POL-004` | Range and storage policy; actual background transfer, checksum, switch, redownload avoidance and low-storage recovery untested. |
| REQ-005 | Model catalogue and settings — Expose compatible models, progress, CPU settings, model benchmark and offline readiness. | 0 | — | Test catalogue visibility, switch with existing models, model lab, download progress and airplane-mode readiness. |
| REQ-006 | Chat interaction and rendering — Render streamed answers, Markdown, clickable links, timestamps, elapsed progress and accessible composer; retain scroll/focus. | 0 | — | Instrument send, UI streaming, focus, scroll, links and long answers. |
| REQ-007 | Encrypted chat persistence — Persist and reopen chat history exactly and isolate session state. | 2 | `CHAT-001`, `CHAT-003` | Independent selection, rename and isolated save/reopen; actual activity recreation and switching during streaming unverified. |
| REQ-008 | Chat deletion — Delete chats individually or in bulk, without restoring deleted records on restart. | 2 | `CHAT-002`, `CHAT-004` | Single/bulk encrypted vault deletion; production UI, related knowledge and deletion races remain unverified. |
| REQ-009 | Ordinary chat curation — Incrementally ingest everyday conversations into the encyclopedia without reprocessing or duplicate knowledge. | 3 | `CUR-001`, `CUR-002`, `CUR-003` | Production turn processing with injected summary, real encrypted store and restart; live model and queue scheduling remain unverified. |
| REQ-010 | Live voice dictation — Short microphone press records actual microphone audio and inserts local speech into composer; recover from permissions/engine errors. | 1 | `DEV-002` | Native loading only; ASR-001 explicitly blocked; live microphone and fallback untested. |
| REQ-011 | Live meeting recording — Long press records a meeting locally, with start/stop/progress, durable storage and safe interruption recovery. | 0 | — | ASR-001 and RES-001 blocked; actual capture permission/lifecycle/storage/recovery paths absent. |
| REQ-012 | Speech accuracy and diarization — Transcribe locally, with credible words, speaker labels, timestamps and uncertainty. | 3 | `ASR-002`, `ASR-003`, `ASR-004` | Synthetic two-voice only; 55% WER ceiling is a weak guardrail, not acceptable production accuracy; real noise and overlaps untested. |
| REQ-013 | Meeting ingestion and durable receipts — Every saved transcript enters searchable and graph-indexed evidence even before AI notes; avoid duplicate work and phantom queues after restart. | 8 | `MTG-001`, `MTG-002`, `MTG-003`, `MTG-004`, `MTG-006`, `ASR-005`, `RAG-002`, `RAG-003` | Production storage/index fixture flows; live recording and restart/upgrade of real user data untested. |
| REQ-014 | Meeting titles — Generate short meaningful meeting titles and safe fallbacks. | 3 | `POL-005`, `NOTE-001`, `NOTE-003` | Title sanitation, generated-title checkpoint and manual title preservation; actual LLM generation and UI unverified. |
| REQ-015 | Meeting AI notes and actions — Produce source-backed notes, decisions, and action items; display pending/partial/completed states truthfully; allow immediate curation. | 3 | `NOTE-001`, `NOTE-002`, `NOTE-003` | Production checkpoint, source action spans and failure/reopen fixtures; actual model inference, notes completion and UI unverified. |
| REQ-016 | Meeting deletion — Delete from saved meeting vault, queue, encyclopedia and GraphRAG; no resurrection; confirm both swipe directions and accessible delete. | 4 | `MTG-005`, `UI-002`, `MTG-008`, `MTG-009` | Production deletion and cleanup fixtures; actual swipe/confirmation and busy/restart race remain unverified. |
| REQ-017 | Meeting interaction and export — Browse/search meetings; open, copy without dismissing, export transcript and available notes, show destination and open output. | 3 | `EXP-001`, `EXP-002`, `EXP-003` | Production text/PDF output; picker, copy and actual open/share UI remain unverified. |
| REQ-018 | Legacy demo cleanup — Keep Project Lantern out of ordinary meetings; remove exact legacy demo records and their evidence without touching real meetings. | 3 | `MTG-007`, `MTG-008`, `MTG-009` | Exact cleanup against mixed isolated meeting/index/queue records and reopen; actual list visibility and confirm UI remain unverified. |
| REQ-019 | Document ingestion — Import PDF and UTF-8 text from device, preserve passages and deduplicate. | 1 | `TUT-004` | Fixture extraction; Android picker, downloaded files and error handling untested. |
| REQ-020 | Other document/vision formats — Import EPUB, scanned PDFs/OCR, clipboard screenshots, watched folders, and optional local vision where supported. | 0 | — | Exercise real file picker, permissions, format failures, screenshots, and >24-file library. |
| REQ-021 | Opt-in web knowledge — Retrieve web content only when enabled, preserve attribution, cache for offline use, and separately clear web data. | 1 | `TUT-005` | Offline Wikipedia response parser only; live connection, toggle, cache and independent clearing untested. |
| REQ-022 | Encrypted local vault — Encrypt source content, indexes and vector data at rest, authenticate source binding, and reopen without data loss. | 2 | `SEM-002`, `CHAT-001` | Vector crypto and chat persistence; explicit source ciphertext inspection, wrong key/lock/reopen and graph/gap key lifecycle untested. |
| REQ-023 | Lexical source retrieval — Use BM25/exact source passages with verifiable source identifiers; do not invent evidence. | 3 | `RAG-001`, `POL-006`, `CUR-001` | Source provenance and annotation validation; broad real query corpus and final answer citation UI untested. |
| REQ-024 | Semantic retrieval — Use verified local MiniLM embeddings and hybrid lexical/vector retrieval with source provenance. | 2 | `SEM-001`, `SEM-004` | Synthetic repeatability and hybrid lookup; varied queries, scale and full pipeline untested. |
| REQ-025 | GraphRAG traversal — Extract source-supported entities/relationships and return multi-hop cross-source passages without inventing links. | 3 | `RAG-005`, `TUT-006`, `POL-006` | Fixture traversal and source validation; broader domains, four/eight-hop limits and contradictory links untested. |
| REQ-026 | Entity resolution and review — Keep ambiguous identities separate until review, allow confirmed merge, undo and persistent aliases. | 2 | `RAG-007`, `RAG-008` | Fixture decisions and alias persistence; review inbox UI, voice responses and ambiguous real corpus untested. |
| REQ-027 | Temporal knowledge — Preserve evidence for changing/conflicting claims and effective dates; distinguish old/new facts. | 3 | `RAG-006`, `TUT-007`, `LLM-003` | Timeline, price replacement and model date fixtures; conflicting real-source adjudication UI untested. |
| REQ-028 | Knowledge-gap inbox — Detect source-linked uncertainty and insufficient coverage, deduplicate and scope questions, resolve/dismiss/undo. | 2 | `GAP-001`, `GAP-002` | Fixture scan/review and retrieval-gap dedup; genuine model-generated gap and inbox interaction untested. |
| REQ-029 | Scope isolation and competing retrieval — Keep fictional and personal evidence separate at candidate ranking and answer retrieval, even with many competing records. | 6 | `RAG-004`, `RAG-009`, `TUT-002`, `TUT-009`, `GAP-002`, `CUR-003` | Positive/negative scoped fixture results; real UI scope switching, vector stress and large personal data untested. |
| REQ-030 | Encyclopedia access and exploration — Open encyclopedia even when background work is active; explore sources, graph, citations, progress and review. | 0 | — | Instrument navigation, search, graph viewer and actual answer/source-drilldown under load. |
| REQ-031 | Maison Ridicule tutorial — Import current fictional meetings and references idempotently, query coffee supplier, demonstrate GraphRAG, documents and synthetic voice; remove tutorial data safely. | 9 | `TUT-001`, `TUT-002`, `TUT-003`, `TUT-004`, `TUT-005`, `TUT-006`, `TUT-007`, `TUT-008`, `TUT-009` | Nine fixture checks; real guided UI, network download, audio capture and full tutorial completion untested. |
| REQ-032 | Encrypted portable backup — Round-trip password-protected archive; reject wrong password and tampering. | 3 | `BAK-001`, `BAK-002`, `BAK-003` | Isolated archive checks; full user dataset restore, scheduled backup and storage picker untested. |
| REQ-033 | Migration and preservation — Preserve documents, decisions and aliases during logical migration; retain knowledge across updates/package changes. | 1 | `MIG-001` | Logical transfer only; MIG-002 cross-package and UPD-001 actual replacement blocked. |
| REQ-034 | Updater selection — Find newest published compatible APK; avoid promotion of stale, draft or unsafe releases. | 1 | `UPD-002` | Release selection fixture; live GitHub fetch, download and green-arrow/version UI untested. |
| REQ-035 | Signed APK install and persistence — Install newer compatible signed APK and restart with data and scoped reporting credential intact. | 0 | — | UPD-001 blocked; two actual versions needed; credential generally lost after uninstall/clear data. |
| REQ-036 | Onboard schedule and self-test safety — Run smoke once per version and full regression once/version while charging and ready; keep isolated data out of personal vault; show progress/status. | 1 | `ISO-001` | Reset fixture check; cleanup also reported separately; automatic scheduling, cancellation, dashboard and personal-store noninterference untested. |
| REQ-037 | Automatic local defects and recovery — Capture failures durably, deduplicate, count recurrence, distinguish blocked and pass-after-failure. | 2 | `DEF-001`, `DEF-007` | Isolated journal fixtures, including 160 unique failure records; actual failure-observer to dashboard path and restart untested. |
| REQ-038 | Automatic GitHub reporting and credentials — With opt-in scoped token, submit failure/recurrence/recovery receipts automatically, retry without duplicate issues and preserve credentials across ordinary updates. | 3 | `DEF-004`, `DEF-005`, `DEF-006` | Production submission protocol via isolated no-network transport: creation, ambiguous response retry, recurrence and recovery. Real authorized HTTPS integration, automatic scheduler and actual credential lifecycle remain unverified. |
| REQ-039 | Voice and manual defect reporting — Recognize explicit dictated/typed commands, show editable public report preview, then submit only on explicit approval. | 1 | `DEF-003` | Command parser only; actual speech, preview, cancel, submission and error handling untested. |
| REQ-040 | Diagnostic privacy — Attach only bounded allowlisted operational evidence to automatic/manual reports; never submit private user data, raw logs, secrets or screenshots automatically. | 1 | `DEF-002` | Synthetic private markers, bounds and durable safe context; verify actual transmitted payload via controlled endpoint. |
| REQ-041 | Offline speech playback — Read assistant responses aloud through supported offline speech engine. | 0 | — | Test actual playback, stop, engine missing and airplane mode. |
| REQ-042 | General UI/accessibility and navigation — Provide accessible, discoverable navigation, menus, settings, sharing, labels and onboarding without obstructing use. | 0 | — | UI-001 blocked; real click/touch/accessibility, keyboard and system UI tests absent. |

## Test catalogue (reverse traceability)

| Test ID | Implemented check | Profile eligibility | Requirements |
|---|---|---|---|
| CHAT-003 | Independent chat identity and active selection survive reopen | Smoke + full | REQ-007 |
| CHAT-004 | Bulk encrypted chat deletion preserves saved meetings | Smoke + full | REQ-008 |
| CUR-001 | Completed encrypted chat to searchable source and notes | Smoke + full | REQ-009, REQ-023 |
| CUR-002 | Chat curation interruption and idempotent reopen | Smoke + full | REQ-009 |
| CUR-003 | Incremental completed turns and demo exclusion | Smoke + full | REQ-009, REQ-029 |
| EXP-001 | Pending meeting exports only original transcript | Smoke + full | REQ-017 |
| EXP-002 | Completed notes, action evidence and UTF-8 export | Smoke + full | REQ-017 |
| EXP-003 | Real Android multipage PDF export | Smoke + full | REQ-017 |
| MTG-008 | Targeted legacy demo cleanup preserves unrelated meetings | Smoke + full | REQ-018, REQ-016 |
| MTG-009 | Legacy cleanup remains effective after reopening | Smoke + full | REQ-018, REQ-016 |
| NOTE-001 | Meeting notes checkpoint and generated title persist | Smoke + full | REQ-014, REQ-015 |
| NOTE-002 | Invalid or empty meeting notes cannot advance receipt | Smoke + full | REQ-015 |
| NOTE-003 | Meeting notes resume from stored offset, preserve manual title | Smoke + full | REQ-014, REQ-015 |
| ASR-002 | Native two-speaker synthetic audio | Full only | REQ-012 |
| ASR-003 | Word error rate against reference | Full only | REQ-012 |
| ASR-004 | Speaker timing and decoder confidence | Full only | REQ-012 |
| ASR-005 | Transcription to encrypted meeting and retrieval | Full only | REQ-013 |
| BAK-001 | Encrypted backup round-trip | Full only | REQ-032 |
| BAK-002 | Wrong backup password rejected | Full only | REQ-032 |
| BAK-003 | Tampered archive rejected | Full only | REQ-032 |
| CHAT-001 | Encrypted conversation save and reopen | Smoke + full | REQ-007, REQ-022 |
| CHAT-002 | Delete conversation and prevent resurrection | Smoke + full | REQ-008 |
| DEF-001 | Defect journal failure capture and recurrence | Smoke + full | REQ-037 |
| DEF-002 | Public diagnostic privacy and bounds | Smoke + full | REQ-040 |
| DEF-003 | Explicit local voice defect routing | Smoke + full | REQ-039 |
| DEF-004 | Automatic report creation and receipt deduplication | Smoke + full | REQ-038 |
| DEF-005 | Automatic report retries ambiguous submission | Smoke + full | REQ-038 |
| DEF-006 | Automatic recurrence and recovery submission | Smoke + full | REQ-038 |
| DEF-007 | Defect journal retains expanded suite failures | Smoke + full | REQ-037 |
| DEV-001 | Android native engine payload | Smoke + full | REQ-001 |
| DEV-002 | TinyASR native library loading | Smoke + full | REQ-010 |
| GAP-001 | Source-linked gaps, receipt and review undo | Smoke + full | REQ-028 |
| GAP-002 | Encrypted retrieval coverage deduplication | Smoke + full | REQ-028, REQ-029 |
| ISO-001 | Reset isolated fixture stores | Smoke + full | REQ-036 |
| LLM-001 | Local inference exact arithmetic | Smoke + full | REQ-001 |
| LLM-002 | Long fictional meeting fact extraction | Full only | REQ-001 |
| LLM-003 | Temporal update in second meeting | Full only | REQ-001, REQ-027 |
| MIG-001 | Logical migration preserves documents and decisions | Full only | REQ-033 |
| MTG-001 | Saved meeting to production source queue | Smoke + full | REQ-013 |
| MTG-002 | Restart with no new meeting work | Smoke + full | REQ-013 |
| MTG-003 | New meetings and duplicate reconciliation | Smoke + full | REQ-013 |
| MTG-004 | AI notes are not required for retrieval | Smoke + full | REQ-013 |
| MTG-005 | Meeting deletion removes indexed evidence | Smoke + full | REQ-016 |
| MTG-006 | Interrupted save leaves no phantom queued source | Smoke + full | REQ-013 |
| MTG-007 | Legacy fictional meeting classification | Smoke + full | REQ-018 |
| POL-001 | Context budget | Smoke + full | REQ-002 |
| POL-002 | First output and idle timeout boundaries | Smoke + full | REQ-002 |
| POL-003 | Resumable download range validation | Smoke + full | REQ-004 |
| POL-004 | Model storage reserve and ranking | Smoke + full | REQ-004 |
| POL-005 | Meeting title sanitation | Smoke + full | REQ-014 |
| POL-006 | Source grounding rejects hallucinated evidence | Smoke + full | REQ-023, REQ-025 |
| RAG-001 | BM25 exact source provenance | Smoke + full | REQ-023 |
| RAG-002 | Entity and graph index saved meetings | Smoke + full | REQ-013 |
| RAG-003 | Graph and entity receipts survive reopening | Smoke + full | REQ-013 |
| RAG-004 | Fictional scope isolation | Smoke + full | REQ-029 |
| RAG-005 | Graph expansion returns source passages | Smoke + full | REQ-025 |
| RAG-006 | Temporal source evidence | Smoke + full | REQ-027 |
| RAG-007 | Cross-source review and undo | Smoke + full | REQ-026 |
| RAG-008 | Alias survives index reopening | Full only | REQ-026 |
| RAG-009 | Cross-scope retrieval under competing fixture load | Full only | REQ-029 |
| SEM-001 | Local MiniLM vector dimension and repeatability | Full only | REQ-024 |
| SEM-002 | Encrypted vector storage and authenticated source binding | Full only | REQ-022 |
| SEM-004 | Encrypted semantic index and hybrid retrieval | Full only | REQ-024 |
| TUT-001 | Tutorial source import and repeat safety | Smoke + full | REQ-031 |
| TUT-002 | Tutorial evidence and demo isolation | Smoke + full | REQ-029, REQ-031 |
| TUT-003 | Tutorial graph extraction and targeted cleanup | Smoke + full | REQ-031 |
| TUT-004 | PDF and UTF-8 sample extraction | Smoke + full | REQ-019, REQ-031 |
| TUT-005 | Wikipedia revision provenance (offline response fixture) | Smoke + full | REQ-021, REQ-031 |
| TUT-006 | Matching wording cross-source graph path | Smoke + full | REQ-025, REQ-031 |
| TUT-007 | Price replacement and effective date | Smoke + full | REQ-027, REQ-031 |
| TUT-008 | Maison Ridicule synthetic voice fixture | Full only | REQ-031 |
| TUT-009 | Actual tutorial meetings feed encyclopedia retrieval | Smoke + full | REQ-029, REQ-031 |
| UI-002 | Horizontal swipe gesture thresholds | Smoke + full | REQ-016 |
| UI-003 | Main looper scheduling latency | Smoke + full | REQ-003 |
| UPD-002 | Newest published compatible APK | Smoke + full | REQ-034 |

## Explicitly blocked-only (zero executable coverage)

| ID | Missing device acceptance path | Requirement |
|---|---|---|
| ASR-001 | Actual live microphone interaction | REQ-010, REQ-011 |
| UI-001 | Real touch and accessibility instrumentation | REQ-042 and other UI requirements |
| UPD-001 | Signed APK installation across versions and restart | REQ-033, REQ-035 |
| RES-001 | Process death during live recording | REQ-011 |
| MIG-002 | Cross-package install and explicit transfer | REQ-033 |

## Next verification backlog (proposed priorities; no new feature scope)

1. **P0 privacy and durability:** actual outbound allowlisted defect payload through a controlled endpoint; durable credential and data preservation across signed in-place updates; real recording interruption recovery; complete chat-to-curation and meeting-to-encyclopedia through public app workflows; deletion and non-resurrection of evidence.
2. **P1 everyday workflows:** real touch/gesture tests, meeting notes/actions/export, file picker and imports, progress/cancellation, real microphone and offline readiness. Automate smoke on actual installed build and capture blocked reason accurately; do not submit synthetic failures to the real tracker.
3. **P1 speed:** exercise actual foreground interaction during concurrent workloads; capture input-to-paint, first token, completion, cancellation and queue latency, including P50/P95; baseline on Poco F7 Ultra before agreeing numeric performance SLA. Separate real hardware measurements from isolated helper assertions.
4. **P1 retrieval quality:** varied real-like but synthetic domains, multi-hop and contradictory claims, source citation checks, synthetic load, update/restart persistence, and stricter speech accuracy targets agreed with David. No personal recordings or documents are needed for synthetic tests.
5. **P2 remaining capabilities:** offline speech playback, web cache controls, additional file formats, model catalogue and accessibility. Each requirement must have an executable check or explicit manual-device acceptance procedure; record why an automated test is blocked.

## Release evidence and maintenance

For every release, track requirement ID, test ID, profile, version, PASS/FAIL/BLOCKED/not-run, execution date, elapsed time and sanitized evidence or defect receipt. Keep the matrix synchronized when requirements or test IDs change. Do not close a device regression solely because source changed. Prioritize critical acceptance coverage above increasing the raw test count. Require device-generated evidence before claiming verified behavior. Actual microphone, touch, signed update, permissions and cross-package transfer may need a device-instrumented or explicitly user-initiated acceptance flow rather than unattended app self-tests. Never upload private data, raw logs, tokens or real user fixtures to GitHub.

## Sources and baseline limitations

- [Development handover](https://github.com/MonsterMunch/orak/blob/main/DEVELOPMENT-HANDOVER.md)
- [Open and historical issues](https://github.com/MonsterMunch/orak/issues?q=is%3Aissue), with emphasis on #123–140 and historical closed product defects.
- [PhoneSelfTest.java](https://github.com/MonsterMunch/orak/blob/main/app/src/main/java/ie/dory/pocket/PhoneSelfTest.java), exact blob above.
- Requirements consolidated into 42 capability-level acceptance statements rather than one per historical issue or cosmetic detail. Some historical requirements may need clarification; this is not a formal exhaustive contract. No inferred behavior is claimed to be device-verified. No developer-run tests or APK build requested by this document-only change.
