# ORAK — Requirements and onboard test traceability

**Baseline:** 1 January 2027. **Status:** reconstructed requirements baseline for David's review, not a previously approved specification.

## Product intent

ORAK is a fast, private, cumulative, offline-first Android knowledge vault. Recording, ingestion, indexing, evidence retrieval, knowledge review and diagnostics should work locally. Networking is opt-in for model or knowledge downloads, updates and explicitly configured GitHub reporting; private content must not leak. No daily briefing. Preserve user data and completed curation work across ordinary updates. Development changes are batched on main; regression is executed on the installed phone, not by the developer.

## Coverage snapshot

| Measure | Count |
|---|---:|
| Baseline product/operational requirements | 42 |
| Requirements with at least one executable onboard check | 42 (100.0%) |
| Requirements without an executable corresponding check | 0 (0.0%) |
| Distinct executable check IDs | 148 |
| Smoke-eligible check IDs (also in full) | 124 |
| Additional full-only check IDs | 24 |
| Distinct requirement-to-check links (many-to-many) | 213 |
| Always-blocked placeholder IDs (not counted as tests) | 0 |
| Full end-to-end device verification demonstrated by this audit | Not established |

This is **structural coverage, not pass rate or evidence of completed requirements**. Counts were extracted from the actual `check(id, name, ...)` calls in [PhoneSelfTest.java](https://github.com/MonsterMunch/orak/blob/main/app/src/main/java/ie/dory/pocket/PhoneSelfTest.java), main big-bang source. Smoke/full eligibility follows the source branches. Model, voice packs, MiniLM, cancellation or dependent fixture failures can cause eligible checks to be blocked; even smoke need not execute every check. One of the 148 checks is fixture reset ISO-001; 147 exercise product or operational behavior. Some checks exercise more than one requirement; each ID counts once per requirement and once in the global distinct count. Cleanup/reporting status IDs ISO-002, ISO-003 and SEM-003 are harness setup/cleanup records, not additional executable product checks. No unconditional blocked-only placeholders remain. Conditional acceptance may legitimately be BLOCKED, not PASS. ASR-001 requires a fresh user-confirmed synthetic microphone attempt on the installed version; no audio or recognized text persisted. UPD-001/006/007 are conditional actual in-place upgrade evidence; they cannot establish continuity without a prior build that prepares an acceptance receipt and a genuine update. The audit read source and historical issue titles/handover, not the phone's current execution report. No developer tests were run.

## Standing minimum coverage mandate (David, 1 January 2027)

[Coverage completion issue #141](https://github.com/MonsterMunch/orak/issues/141) is the continuing development priority. Each requirement needs at least **three distinct meaningful executable checks running on the actual phone**, normally normal behavior, negative/boundary behavior, and lifecycle/integration or performance as appropriate. Include real production paths, not merely helper checks; never inflate counts by splitting a single assertion, repeating a test or counting blocked placeholders. All observed failures must use the automatic local persistent journal and configured GitHub reporting pipeline with safe diagnostics, deduplication, retry and recurrence/recovery receipts. Do not send synthetic failures to GitHub. Device execution and successful reporting must be verified separately from structural coverage. Run automatically per installed version according to smoke/full scheduling; guided device prerequisites for microphone, actual touch, signed APK installation and migration cannot be counted as unattended coverage until implemented.

Current minimum-three structural coverage: **42/42** requirements (100.0%); **0/42** below three, including **0** with zero. Minimum **0** additional requirement-to-check links to reach three per requirement. Numerical minimum is not an acceptance gate on its own: actual microphone, live UI, native inference recovery, migration, signed update, real reporting and real foreground contention remain material gaps. Additional tests are required when risk warrants it. The hourly maintenance task will implement missing cases directly on main using [skip ci] until the consolidated release, maintain this matrix, and keep #141 open until relevant on-device evidence exists.

## Requirements-to-test matrix

Each requirement has a stable ID, acceptance intent, the number of distinct implemented phone checks directly exercising part of it, test IDs, and the material missing acceptance coverage. Zero means no mapped executable check, not necessarily missing implementation. A nonzero number means at least partial coverage, not full satisfaction. Fixture-level helpers are deliberately distinguished from actual touch, network and device workflows.

| Requirement | Acceptance intent | Phone checks | Existing IDs | Missing verification / next test |
|---|---|---:|---|---|
| REQ-001 | Local inference — Answer questions locally, offline; load and run a usable model with source-specific reasoning. | 7 | `DEV-001`, `LLM-001`, `LLM-002`, `LLM-003`, `LLM-005`, `LLM-006`, `LLM-007` | Native payload and limited prompt fixtures; verify airplane mode, streaming and varied model quality. |
| REQ-002 | Inference bounds and recovery — Respect context/output limits, timeouts and cancellation; visibly recover from stalls. | 4 | `POL-001`, `POL-002`, `LLM-004`, `LLM-005` | Actual in-flight isolated loopback cancellation, hard deadline, and streamed terminal fault rejection through production transport and policy boundaries; native engine reset/retry and real interrupted reply unverified. |
| REQ-003 | Interaction responsiveness — Keep composer, scrolling, navigation and foreground requests responsive during curation, indexing and tests. | 10 | `UI-003`, `ISO-005`, `UI-010`, `LLM-004`, `UI-011`, `CHAT-007`, `SEM-006`, `UI-012`, `DEF-012`, `LLM-005` | Background periodic immutable encrypted checkpoints and bounded waits at explicit save/deletion, native detached composer layout and dashboard reuse, semantic passage yield, local HTTP cancellation. Required request/completion checkpoints now ordered off-main. Actual foreground tap-to-paint/first-token, explicit save/rename/export latency and competing real workload unverified. |
| REQ-004 | Model downloads and selection — Download and resume safely across lifecycle/network changes; rank compatible models and manage disk space. | 3 | `POL-003`, `POL-004`, `MOD-003` | Range/storage policy and custom catalogue validation; actual background transfer, checksum, switch and resume untested. |
| REQ-005 | Model catalogue and settings — Expose compatible models, progress, CPU settings, model benchmark and offline readiness. | 3 | `MOD-001`, `MOD-002`, `MOD-003` | Live catalogue/settings coherence and pinned custom input validation; actual switching, benchmark, downloads and airplane-mode readiness untested. |
| REQ-006 | Chat interaction and rendering — Render streamed answers, Markdown, clickable links, timestamps, elapsed progress and accessible composer; retain scroll/focus. | 4 | `UI-004`, `UI-005`, `UI-006`, `UI-007` | Actual native Markdown/link rendering and live composer accessibility; real send/streaming, focus, scrolling and link launch unverified. |
| REQ-007 | Encrypted chat persistence — Persist and reopen chat history exactly and isolate session state. | 9 | `CHAT-001`, `CHAT-003`, `CHAT-005`, `CHAT-007`, `CHAT-008`, `CHAT-009`, `CHAT-010`, `UI-012`, `CHAT-011` | Encrypted independent selection, rename, interrupted reply/draft retry and immutable background snapshot ordering and durable required start/completion checkpoints; actual activity recreation/streaming navigation unverified. |
| REQ-008 | Chat deletion — Delete chats individually or in bulk, without restoring deleted records on restart. | 5 | `CHAT-002`, `CHAT-004`, `CHAT-006`, `CHAT-008`, `CHAT-011` | Shared production deletion plus checkpoint suppression after durable deletion request, with derived index and queue receipt cleanup; actual UI and active curation race unverified. |
| REQ-009 | Ordinary chat curation — Incrementally ingest everyday conversations into the encyclopedia without reprocessing or duplicate knowledge. | 4 | `CUR-001`, `CUR-002`, `CUR-003`, `CHAT-009` | Production turn processing with injected summary, real encrypted store and restart; ordered post-completion queue handoff; live model and queue scheduling remain unverified. |
| REQ-010 | Live voice dictation — Short microphone press records actual microphone audio and inserts local speech into composer; recover from permissions/engine errors. | 4 | `DEV-002`, `UI-007`, `ASR-006`, `ASR-001` | Actual user-confirmed guided TinyASR microphone receipt (synthetic phrase only, no recognized text/audio retained), draft merge and native load; production composer mic/touch/fallback and permission handling still need real acceptance. |
| REQ-011 | Live meeting recording — Long press records a meeting locally, with start/stop/progress, durable storage and safe interruption recovery. | 4 | `REC-001`, `REC-002`, `REC-003`, `RES-001` | Real encrypted recording checkpoints and interruption fixture; isolated Android secondary-process death after synthetic durable recording checkpoint; actual live meeting capture and main-app process death still unverified. |
| REQ-012 | Speech accuracy and diarization — Transcribe locally, with credible words, speaker labels, timestamps and uncertainty. | 3 | `ASR-002`, `ASR-003`, `ASR-004` | Synthetic two-voice only; 55% WER ceiling is a weak guardrail, not acceptable production accuracy; real noise and overlaps untested. |
| REQ-013 | Meeting ingestion and durable receipts — Every saved transcript enters searchable and graph-indexed evidence even before AI notes; avoid duplicate work and phantom queues after restart. | 14 | `MTG-001`, `MTG-002`, `MTG-003`, `MTG-004`, `MTG-006`, `ASR-005`, `RAG-002`, `RAG-003`, `REC-001`, `REC-003`, `RES-001`, `CHAT-011`, `MTG-010`, `MTG-011` | Production persistence, recording checkpoints and indexing fixtures; actual live recording and restart of user data unverified. |
| REQ-014 | Meeting titles — Generate short meaningful meeting titles and safe fallbacks. | 3 | `POL-005`, `NOTE-001`, `NOTE-003` | Title sanitation, generated-title checkpoint and manual title preservation; actual LLM generation and UI unverified. |
| REQ-015 | Meeting AI notes and actions — Produce source-backed notes, decisions, and action items; display pending/partial/completed states truthfully; allow immediate curation. | 3 | `NOTE-001`, `NOTE-002`, `NOTE-003` | Production checkpoint, source action spans and failure/reopen fixtures; actual model inference, notes completion and UI unverified. |
| REQ-016 | Meeting deletion — Delete from saved meeting vault, queue, encyclopedia and GraphRAG; no resurrection; confirm both swipe directions and accessible delete. | 7 | `MTG-005`, `UI-002`, `MTG-008`, `MTG-009`, `UI-009`, `CHAT-011`, `MTG-010` | Production deletion, cleanup and Android event dispatch on a detached production-wired row; actual list confirmation and busy/restart race unverified. |
| REQ-017 | Meeting interaction and export — Browse/search meetings; open, copy without dismissing, export transcript and available notes, show destination and open output. | 4 | `EXP-001`, `EXP-002`, `EXP-003`, `CHAT-010` | Production text/PDF output; picker, copy and actual open/share UI remain unverified. |
| REQ-018 | Legacy demo cleanup — Keep Project Lantern out of ordinary meetings; remove exact legacy demo records and their evidence without touching real meetings. | 4 | `MTG-007`, `MTG-008`, `MTG-009`, `MTG-011` | Exact cleanup against mixed isolated meeting/index/queue records and reopen; actual list visibility and confirm UI remain unverified. |
| REQ-019 | Document ingestion — Import PDF and UTF-8 text from device, preserve passages and deduplicate. | 5 | `TUT-004`, `DOC-001`, `DOC-002`, `DOC-003`, `DOC-006` | Actual Android content-provider import, dedup, invalid UTF-8 and 25-file fixture; system picker and downloaded/scanned PDF still unverified. |
| REQ-020 | Other document/vision formats — Import EPUB, scanned PDFs/OCR, clipboard screenshots, watched folders, and optional local vision where supported. | 4 | `DOC-004`, `DOC-005`, `DOC-006`, `UI-012` | Real EPUB, invalid format and 25-file library fixtures; OCR, screenshot, watched folder, actual picker and vision still unverified. |
| REQ-021 | Opt-in web knowledge — Retrieve web content only when enabled, preserve attribution, cache for offline use, and separately clear web data. | 4 | `TUT-005`, `WEB-001`, `WEB-002`, `WEB-003` | Synthetic parser, actual isolated cache, full page attribution and clearing; opt-in toggle and real network unverified. |
| REQ-022 | Encrypted local vault — Encrypt source content, indexes and vector data at rest, authenticate source binding, and reopen without data loss. | 4 | `SEM-002`, `CHAT-001`, `UPD-006`, `CHAT-011` | Vector crypto, chat reopen and conditional signed update sentinel; source ciphertext inspection, wrong-key and graph/gap key lifecycle untested. |
| REQ-023 | Lexical source retrieval — Use BM25/exact source passages with verifiable source identifiers; do not invent evidence. | 3 | `RAG-001`, `POL-006`, `CUR-001` | Source provenance and annotation validation; broad real query corpus and final answer citation UI untested. |
| REQ-024 | Semantic retrieval — Use verified local MiniLM embeddings and hybrid lexical/vector retrieval with source provenance. | 4 | `SEM-001`, `SEM-004`, `SEM-005`, `SEM-006` | Local semantic index, encrypted vectors, hybrid lookup, deleted-vector non-resurrection and real passage-boundary yield/resume; varied real queries and scale unverified. |
| REQ-025 | GraphRAG traversal — Extract source-supported entities/relationships and return multi-hop cross-source passages without inventing links. | 4 | `RAG-005`, `TUT-006`, `POL-006`, `RAG-011` | Fixture traversal and source validation; broader domains, four/eight-hop limits and contradictory links untested. |
| REQ-026 | Entity resolution and review — Keep ambiguous identities separate until review, allow confirmed merge, undo and persistent aliases. | 3 | `RAG-007`, `RAG-008`, `RAG-010` | Isolated merge/undo, alias and durable distinct-identity review; actual UI and voice decisions unverified. |
| REQ-027 | Temporal knowledge — Preserve evidence for changing/conflicting claims and effective dates; distinguish old/new facts. | 3 | `RAG-006`, `TUT-007`, `LLM-003` | Timeline, price replacement and model date fixtures; conflicting real-source adjudication UI untested. |
| REQ-028 | Knowledge-gap inbox — Detect source-linked uncertainty and insufficient coverage, deduplicate and scope questions, resolve/dismiss/undo. | 3 | `GAP-001`, `GAP-002`, `GAP-003` | Source-linked gap, retrieval dedup, durable dismissal and source deletion; actual model-generated gap and inbox interaction remain unverified. |
| REQ-029 | Scope isolation and competing retrieval — Keep fictional and personal evidence separate at candidate ranking and answer retrieval, even with many competing records. | 8 | `RAG-004`, `RAG-009`, `TUT-002`, `TUT-009`, `GAP-002`, `CUR-003`, `ENC-002`, `RAG-011` | Positive/negative scoped fixture results; real UI scope switching, vector stress and large personal data untested. |
| REQ-030 | Encyclopedia access and exploration — Open encyclopedia even when background work is active; explore sources, graph, citations, progress and review. | 4 | `UI-008`, `ENC-001`, `ENC-002`, `UI-001` | Live navigation metadata and production category pagination/source drilldown and related-scope checks; guided real screen navigation and graph browsing receipt; concurrent user interaction unverified. |
| REQ-031 | Maison Ridicule tutorial — Import current fictional meetings and references idempotently, query coffee supplier, demonstrate GraphRAG, documents and synthetic voice; remove tutorial data safely. | 9 | `TUT-001`, `TUT-002`, `TUT-003`, `TUT-004`, `TUT-005`, `TUT-006`, `TUT-007`, `TUT-008`, `TUT-009` | Nine fixture checks; real guided UI, network download, audio capture and full tutorial completion untested. |
| REQ-032 | Encrypted portable backup — Round-trip password-protected archive; reject wrong password and tampering. | 3 | `BAK-001`, `BAK-002`, `BAK-003` | Isolated archive checks; full user dataset restore, scheduled backup and storage picker untested. |
| REQ-033 | Migration and preservation — Preserve documents, decisions and aliases during logical migration; retain knowledge across updates/package changes. | 4 | `MIG-001`, `UPD-001`, `UPD-006`, `MIG-002` | Logical transfer plus conditional real signed update receipt and vault sentinel; first release may lack upgrade receipt; explicit synthetic archive acceptance between matching signed packages now available; actual user migration remains unverified. |
| REQ-034 | Updater selection — Find newest published compatible APK; avoid promotion of stale, draft or unsafe releases. | 6 | `UPD-002`, `UPD-003`, `UPD-004`, `UPD-005`, `UPD-008`, `UPD-010` | Release publication now stable rather than prerelease; release selection and non-regressing freshness checks, installed signed metadata and negative installer preflight; live GitHub download and green-arrow UI unverified. |
| REQ-035 | Signed APK install and persistence — Install newer compatible signed APK and restart with data and scoped reporting credential intact. | 9 | `UPD-001`, `UPD-004`, `UPD-005`, `UPD-006`, `UPD-007`, `UPD-008`, `UPD-009`, `UPD-010`, `UPD-011` | Signed installer preflight and conditional real upgrade/vault/credential receipts; needs a prior build containing receipt preparation and a genuine in-place upgrade, plus enrolled token for credential check. First release may report BLOCKED. |
| REQ-036 | Onboard schedule and self-test safety — Run smoke once per version and full regression once/version while charging and ready; keep isolated data out of personal vault; show progress/status. | 10 | `ISO-001`, `ISO-004`, `ISO-005`, `UI-010`, `DEF-013`, `DEF-014`, `UPD-009`, `UPD-011`, `ISO-006`, `DEF-015` | Isolated fixtures, production durable profile scheduling/yield, bounded verified asset retry per profile, and dashboard native row reuse; actual per-build automatic run and isolation after process death unverified. |
| REQ-037 | Automatic local defects and recovery — Capture failures durably, deduplicate, count recurrence, distinguish blocked and pass-after-failure. | 3 | `DEF-001`, `DEF-007`, `DEF-012` | Durable journal fixtures and concurrent reopened instance updates; actual failure observer and dashboard restart unverified. |
| REQ-038 | Automatic GitHub reporting and credentials — With opt-in scoped token, submit failure/recurrence/recovery receipts automatically, retry without duplicate issues and preserve credentials across ordinary updates. | 8 | `DEF-004`, `DEF-005`, `DEF-006`, `UPD-007`, `DEF-009`, `DEF-013`, `DEF-014`, `DEF-015` | Production no-network automatic and manual submission fixtures, mid-request opt-out/resume and conditional enrolled-token preservation; real credential HTTPS/scheduler evidence remains outstanding. |
| REQ-039 | Voice and manual defect reporting — Recognize explicit dictated/typed commands, show editable public report preview, then submit only on explicit approval. | 4 | `DEF-003`, `DEF-008`, `DEF-009`, `DEF-011` | Explicit routing, invalid draft rejects, approved/retried request and optional diagnostic attachment through fake transport; actual spoken command, UI cancel and real delivery unverified. |
| REQ-040 | Diagnostic privacy — Attach only bounded allowlisted operational evidence to automatic/manual reports; never submit private user data, raw logs, secrets or screenshots automatically. | 6 | `DEF-002`, `DEF-010`, `DEF-011`, `DEF-013`, `DEF-014`, `DEF-015` | Synthetic private markers, bounded safe context and exact automatic/manual outgoing JSON through isolated transport; real authorised HTTPS delivery unverified. |
| REQ-041 | Offline speech playback — Read assistant responses aloud through supported offline speech engine. | 3 | `TTS-001`, `TTS-002`, `TTS-003` | Offline voice selection/chunking and real installed-engine file synthesis; audible playback, stop and airplane mode unverified. |
| REQ-042 | General UI/accessibility and navigation — Provide accessible, discoverable navigation, menus, settings, sharing, labels and onboarding without obstructing use. | 4 | `UI-007`, `UI-008`, `UI-009`, `UI-001` | Live accessible controls and actual Android swipe dispatch on detached production-wired row; guided actual library/meeting/graph navigation receipt; real keyboard and other OS interactions remain unverified. |

## Test catalogue (reverse traceability)

| Test ID | Implemented check | Profile eligibility | Requirements |
|---|---|---|---|
| CHAT-003 | Independent chat identity and active selection survive reopen | Smoke + full | REQ-007 |
| CHAT-010 | Encrypted chat and meeting corruption isolation and strict restore | Smoke + full | REQ-007, REQ-017 |
| CHAT-011 | Concurrent encrypted vault read and delete serialize with staged commit | Smoke + full | REQ-007, REQ-008, REQ-013, REQ-016, REQ-022 |
| CHAT-004 | Bulk encrypted chat deletion preserves saved meetings | Smoke + full | REQ-008 |
| CUR-001 | Completed encrypted chat to searchable source and notes | Smoke + full | REQ-009, REQ-023 |
| CUR-002 | Chat curation interruption and idempotent reopen | Smoke + full | REQ-009 |
| CUR-003 | Incremental completed turns and demo exclusion | Smoke + full | REQ-009, REQ-029 |
| EXP-001 | Pending meeting exports only original transcript | Smoke + full | REQ-017 |
| EXP-002 | Completed notes, action evidence and UTF-8 export | Smoke + full | REQ-017 |
| EXP-003 | Real Android multipage PDF export | Smoke + full | REQ-017 |
| MTG-008 | Targeted legacy demo cleanup preserves unrelated meetings | Smoke + full | REQ-018, REQ-016 |
| MTG-011 | Unreadable meeting cannot block healthy indexing and cleanup | Smoke + full | REQ-013, REQ-018 |
| MTG-010 | Durable meeting deletion survives interruption and retry | Smoke + full | REQ-013, REQ-016 |
| MTG-009 | Legacy cleanup remains effective after reopening | Smoke + full | REQ-018, REQ-016 |
| NOTE-001 | Meeting notes checkpoint and generated title persist | Smoke + full | REQ-014, REQ-015 |
| NOTE-002 | Invalid or empty meeting notes cannot advance receipt | Smoke + full | REQ-015 |
| NOTE-003 | Meeting notes resume from stored offset, preserve manual title | Smoke + full | REQ-014, REQ-015 |
| DOC-001 | Actual Android content-provider UTF-8 document import | Smoke + full | REQ-019 |
| DOC-002 | Actual repeated file import deduplicates and retains alias | Smoke + full | REQ-019 |
| DOC-003 | Malformed UTF-8 rejected without vault mutation | Smoke + full | REQ-019 |
| DOC-004 | Actual EPUB content-provider extraction | Smoke + full | REQ-020 |
| DOC-005 | Unsupported and invalid document formats rejected | Smoke + full | REQ-020 |
| DOC-006 | Twenty-five document imports and last source retrieval | Full only | REQ-019, REQ-020 |
| MOD-001 | Live catalogue entries and selected picker are coherent | Smoke + full | REQ-005 |
| MOD-002 | Live settings and cached model label agree | Smoke + full | REQ-005 |
| MOD-003 | Pinned custom catalogue input refuses unsafe metadata | Smoke + full | REQ-005, REQ-004 |
| REC-001 | Recording checkpoint persists encrypted partial transcript and queues | Smoke + full | REQ-011, REQ-013 |
| REC-002 | Recording finalization replaces checkpoint and retains speaker evidence | Smoke + full | REQ-011 |
| REC-003 | Empty final recording preserves searchable interrupted checkpoint | Smoke + full | REQ-011, REQ-013 |
| TTS-001 | Offline English voice selection excludes network and unavailable voices | Smoke + full | REQ-041 |
| TTS-002 | Long offline speech utterances preserve all text and Unicode | Smoke + full | REQ-041 |
| TTS-003 | Actual installed offline engine synthesizes synthetic phrase | Full only | REQ-041 |
| UI-004 | Native Markdown heading, emphasis and link rendering | Smoke + full | REQ-006 |
| UI-005 | Plain URL turns into a clickable underlined native span | Smoke + full | REQ-006 |
| UI-006 | Repeated response rendering clears obsolete link spans | Smoke + full | REQ-006 |
| UI-007 | Live composer accessibility and microphone actions | Smoke + full | REQ-006, REQ-010, REQ-042 |
| UI-008 | Live knowledge and model navigation accessibility | Smoke + full | REQ-030, REQ-042 |
| UI-009 | Actual Android meeting swipe dispatch | Smoke + full | REQ-016, REQ-042 |
| UPD-001 | Real signed in-place upgrade receipt | Smoke + full | REQ-033, REQ-035 |
| UPD-003 | Installed signed APK metadata matches running package | Smoke + full | REQ-034 |
| UPD-004 | Wrong package or signer is rejected before installation | Smoke + full | REQ-034, REQ-035 |
| UPD-005 | Reinstall, downgrade and mismatched queued APK rejected | Smoke + full | REQ-034, REQ-035 |
| UPD-006 | Actual update preserves encrypted vault record and key | Smoke + full | REQ-033, REQ-035, REQ-022 |
| UPD-007 | Actual update preserves enrolled reporting credential | Smoke + full | REQ-035, REQ-038 |
| UPD-008 | Unattended update eligibility integrity and retry | Smoke + full | REQ-034, REQ-035 |
| UPD-009 | Actual unattended install and package-replaced checkpoint | Smoke + full | REQ-035, REQ-036 |
| UPD-010 | Independent update worker idle and release selection | Smoke + full | REQ-034, REQ-035 |
| UPD-011 | Actual independent installed-version acceptance | Smoke + full | REQ-035, REQ-036 |
| ISO-006 | Bounded independent acceptance and asset retry | Smoke + full | REQ-036 |
| WEB-001 | Web cache normalization, unsafe citation and refresh dedup | Smoke + full | REQ-021 |
| WEB-002 | Full webpage preserved offline with attribution | Smoke + full | REQ-021 |
| WEB-003 | Clear web entries and queue without deleting other sources | Smoke + full | REQ-021 |
| ASR-006 | Offline dictation preserves draft across partial and final callbacks | Smoke + full | REQ-010 |
| CHAT-005 | Interrupted encrypted reply and draft remain distinct after reopen | Smoke + full | REQ-007 |
| CHAT-006 | Production chat deletion removes derived evidence and receipts | Smoke + full | REQ-008 |
| DEF-008 | Invalid manual report cannot reach transport | Smoke + full | REQ-039 |
| DEF-009 | Reviewed manual report retry and optional diagnostics | Smoke + full | REQ-039, REQ-038 |
| DEF-010 | Automatic outbound payload filters persisted diagnostic fields | Smoke + full | REQ-040 |
| DEF-011 | Manual approved payload filters optional diagnostic attachment | Smoke + full | REQ-040, REQ-039 |
| DEF-012 | Concurrent reopened journals preserve failures and receipts | Smoke + full | REQ-037, REQ-003 |
| DEF-014 | Completed acceptance receipts survive upgrade and retry | Smoke + full | REQ-036, REQ-038, REQ-040 |
| DEF-015 | Intermediate lifecycle receipts are safe, durable and not acceptance | Smoke + full | REQ-036, REQ-038, REQ-040 |
| DEF-013 | Public acceptance receipt reports only stable check results and retries safely | Smoke + full | REQ-036, REQ-038, REQ-040 |
| ENC-001 | Encyclopedia category pagination and exact source detail | Smoke + full | REQ-030 |
| ENC-002 | Related source exploration keeps explicit source scope | Smoke + full | REQ-030, REQ-029 |
| GAP-003 | Dismissal survives reopen and source deletion removes gap | Smoke + full | REQ-028 |
| ISO-004 | Durable automatic profile scheduling and readiness | Smoke + full | REQ-036 |
| ISO-005 | Foreground yield preserves full and smoke retry eligibility | Smoke + full | REQ-036, REQ-003 |
| LLM-004 | Real inference transport cancellation, deadline and terminal fault rejection | Smoke + full | REQ-002, REQ-003 |
| RAG-010 | Explicit distinct-identity decision persists without merge | Full only | REQ-026 |
| SEM-005 | Semantic vector deletion and index reopen preserve unrelated source | Full only | REQ-024 |
| UI-010 | Dashboard progress retains completed result prefix and exact Pass/Fail/NoRun totals | Smoke + full | REQ-003, REQ-036 |
| UI-011 | Native composer rendering during real isolated encrypted indexing | Full only | REQ-003 |
| UI-012 | Paged native chat restoration from encrypted long history | Smoke + full | REQ-003, REQ-007, REQ-020 |
| CHAT-009 | Ordered durable request and completion commits | Smoke + full | REQ-007, REQ-009 |
| RES-001 | Actual isolated secondary process death after synthetic recording checkpoint | Full only | REQ-011, REQ-013 |
| UI-001 | Guided real library, meeting and graph navigation | Smoke + full | REQ-030, REQ-042 |
| MIG-002 | Signed peer synthetic archive transfer and restore | Smoke + full | REQ-033 |
| ASR-001 | Guided actual microphone transcription | Smoke + full | REQ-010 |
| CHAT-007 | Background checkpoint snapshots and explicit save ordering | Smoke + full | REQ-007, REQ-003 |
| CHAT-008 | Pending deletion suppresses delayed background chat checkpoint | Smoke + full | REQ-008, REQ-007 |
| SEM-006 | Semantic indexing yields at passage boundary and resumes | Full only | REQ-024, REQ-003 |
| ASR-002 | Native two-speaker synthetic audio | Full only | REQ-012 |
| ASR-003 | Word error rate against reference | Full only | REQ-012 |
| ASR-004 | Speaker timing and decoder confidence | Full only | REQ-012 |
| ASR-005 | Transcription to encrypted meeting and retrieval | Full only | REQ-013 |
| BAK-001 | Encrypted portable archive restores original source and searchable provenance | Full only | REQ-032 |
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
| LLM-006 | Local inference before isolated regression workload | Smoke + full | REQ-001 |
| LLM-007 | Consecutive independent native requests after workload | Smoke + full | REQ-001 |
| LLM-002 | Long fictional meeting fact extraction | Full only | REQ-001 |
| LLM-003 | Temporal update in second meeting | Full only | REQ-001, REQ-027 |
| LLM-005 | Real native model interruption and cached restart | Full only | REQ-001, REQ-002, REQ-003 |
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
| POL-003 | Real partial model transfer, resume, truncation, cancellation and ignored Range | Smoke + full | REQ-004 |
| POL-004 | Model storage reserve and ranking | Smoke + full | REQ-004 |
| POL-005 | Meeting title sanitation | Smoke + full | REQ-014 |
| POL-006 | Adversarial source grounding rejects fabricated, negated and partial evidence | Smoke + full | REQ-023, REQ-025 |
| RAG-001 | BM25 exact source provenance, original meeting vs false AI feedback | Smoke + full | REQ-023 |
| RAG-002 | Entity and graph index saved meetings | Smoke + full | REQ-013 |
| RAG-003 | Graph and entity receipts survive reopening | Smoke + full | REQ-013 |
| RAG-004 | Fictional scope isolation | Smoke + full | REQ-029 |
| RAG-011 | Graph source candidates resist competing AI mentions | Smoke + full | REQ-025, REQ-029 |
| RAG-005 | Graph expansion returns source passages | Smoke + full | REQ-025 |
| RAG-006 | Temporal source evidence | Smoke + full | REQ-027 |
| RAG-007 | Cross-source review and undo | Smoke + full | REQ-026 |
| RAG-008 | Alias survives index reopening | Full only | REQ-026 |
| RAG-009 | Cross-scope and original-source retrieval under 70 competing wrong answers | Full only | REQ-029 |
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
| UI-002 | Production meeting gesture cancellation, tap and scroll rejection | Smoke + full | REQ-016 |
| UI-003 | Main looper scheduling latency | Smoke + full | REQ-003 |
| UPD-002 | Newest published compatible APK | Smoke + full | REQ-034 |

## Conditional acceptance prerequisites

No unconditional blocked-only placeholder IDs remain. The phone must truthfully report BLOCKED when prerequisites are absent.

| ID | Actual device prerequisite |
|---|---|
| ASR-001 | Explicit guided synthetic microphone attempt on this installed build |
| UI-001 | Guided use of real library, meetings and graph screens |
| RES-001 | Full profile; separate Android process dies after writing an isolated synthetic recording checkpoint, not a live private recording |
| MIG-002 | Both matching signed package variants installed; explicit synthetic transfer and restore |
| UPD-001 / 006 / 007 | Actual signed in-place upgrade from a receipt-capable previous build; enrolled readable credential for UPD-007 |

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

### Test-depth audit after v92 device feedback (#142)

The structural denominator is unchanged (131 unique IDs). The prior RAG happy-path checks were insufficient: they did not place contradictory AI output and notes in competition with original transcripts. The answer path now applies keyed original-source eligibility before lexical/vector ranking, rejects derived graph passages, omits prior assistant output from grounded-answer inference and stops with an explicit no-evidence result. Conversation and generated notes remain browsable but are not independent evidence. RAG-001, RAG-009, CUR-001, and LLM-003 exercise original-source ranking, missing-source refusal, source-link identity, cross-scope contamination, 70 contradictory records and a real model's final-price decision. The isolated lexical tests do not certify native vector ranking; SEM-004/005 continue to exercise actual vector paths. No private screenshot, transcript or prompt is committed.

Additional upgraded checks: POL-003 real on-disk transfer and adverse resume path, POL-006 fabricated/negated/partial evidence, UI-002 actual motion events on a production-wired detached row, DEV-001 actual executable startup, DEV-002 native silent-audio hallucination check, BAK-001 actual encrypted archive restore and source retrieval, POL-001/002 budget and stream boundary cases. Some policy, accessibility and platform checks still need production-driven scenarios or guided hardware acceptance; count is not proof of depth. No developer-run tests; phone evidence is mandatory.

- Follow-up depth batch: SEM-004 now executes actual MiniLM vectors with a false generated source in the same scope and checks original-source deletion; TUT-007 exercises persisted temporal claims; TTS-003 validates actual synthesized WAV and nonzero audio data; UPD-002 covers mismatched asset filename and release-tag metadata. 131 IDs unchanged.

### v96 dashboard feedback: execution accounting and permanent release gate

The 76-pass/55-NoRun screenshot was an incomplete smoke run, not 55 operational failures. The catalogue now enumerates every registered test with explicit selected/pending/running/blocked reasons, independent of whether the runner has emitted a line. Smoke has 108 selected cases and 23 excluded full-only cases. The current-version view and copied report expose every row, profile, and per-requirement mapped-test result; use the Requirements filter to identify missing evidence. An all-mapped-checks pass is not proof of complete functional acceptance. UI-010 exercises empty, partial, excluded, cancelled, duplicate, adversarial reversal, filter and requirement rollup receipts. SYS-003 is a separate harness receipt for missing selected terminal results and is not counted as a product check. `scripts/check-onboard-traceability.py` enforces exact ID/name, profile, and bidirectional mapping consistency, three distinct checks per requirement, and no unmapped executable IDs before CI packaging.

### Risk-prioritised fault-injection matrix (#146, initial tranche)

These are controlled faults fed through production components, not claims of source-code mutation coverage or measured device results. A failing check must remain red; a passing check's metric reflects detected cases. A device result is required for every row. No synthetic public bug submissions or personal vault mutations.

| Priority area | Check | Seeded fault and observable detection | Device evidence |
|---|---|---|---|
| Retrieval provenance | RAG-001 | Two conflicting generated source records excluded; actual original transcript and citation retained | Pending |
| Encrypted persistence | CHAT-007 | Force isolated AtomicFile start-write and base-name replacement failures; reject durable receipt, retain original encrypted bytes, then verify healthy retry | Pending |
| Explicit scope | RAG-004 | Wording attempts to override explicit scope; source-only, lexical fallback and gap receipt must honor selection | Pending |
| Inference transport | LLM-004 | Real loopback EOF, bare terminator, abnormal/length/conflicting reasons and stalled-body timeout; positive control and cancellation | Pending |
| Native engine recovery | LLM-005 | Real app-owned child process killed after first synthetic output, active transport cancelled, incomplete response rejected, same cached model relaunched, arithmetic verified | Pending |
| Encrypted persistence | CHAT-011 | Four latch-controlled real staged AtomicFile races: read and deletion in both isolated chat and meeting vaults. Require successful commit, serialized competing operation, and final durable result. | Pending |
| Encrypted persistence | CHAT-010 | Damage real isolated ciphertext in each of chat/meeting vaults, healthy reads, strict rejection, all-unreadable, restore exact original encrypted bytes | Pending |
| Backup integrity | BAK-003 | Five mutated salt, nonce, authentication tag, magic and truncated archive inputs rejected by actual reader | Pending |
| Signed installer preflight | UPD-004 | Two mutated package/signer inputs plus an actual malformed APK rejected via production Android archive preflight; no installer launched | Pending |
| Diagnostic privacy | DEF-010 | Injected credential-like persisted event excluded from real production outbound JSON to synthetic transport | Pending |
| Reporting resilience | DEF-005/006 | Ambiguous creation/reopen/comment, closed recovery-only, wrong issue identity and independent queue; retry/no duplicate/pending assertions | Pending |
| Lifecycle recovery | ISO-004/005 | Simulated process ownership change, bounded cap, charging, stop, version rollover, native-engine readiness recovery, bounded same-profile engine/verified-asset retry, opt-out, and foreground yield in real persisted scheduling logic | Pending |

The next tranche requires observed physical-device mutation/fault results, native model interruption and stale-write replay under actual device conditions; isolated storage-failure scenarios are now implemented. Do not treat a finite seeded-fault matrix or positive test count as complete mutation coverage.

### Controlled fault receipt gate
Phone checks RAG-001 (2), CHAT-010 (2 vault types), CHAT-011 (4), CHAT-007 (2), CHAT-009 (2), BAK-003 (5), UPD-004 (3), UPD-005 (2), DEF-010 (1), DEF-005 (1), DEF-006 (7), DEF-013 (2), DEF-014 (3), MTG-010 (2), MTG-011 (2), ISO-004 (10), LLM-004 (6), LLM-005 (1), RAG-004 (3), RAG-011 (2) must emit their exact expected `FAULTS` detection receipt to pass. The dashboard separates detected, expected and unmeasured controlled faults; smoke excludes the five archive cases and real native restart case. Missing key ciphertext is a strict-load failure, and save cannot overwrite it. CHAT-010 now exercises this on both actual isolated encrypted vaults. The 62-scenario count is a bounded fault matrix, not a universal mutation score. Device results remain pending.

### Version 117 regression follow-up (implementation, device pending)
UI-010 reconciles current catalogue totals and rejects malformed, stale and excluded fault receipts. LLM-006 checks the native engine before the long isolated workload; LLM-001 retains its post-workload deadline without relaxation. RAG-004 distinguishes scoped lexical candidates from production top-three loss and validates verbatim provenance. TUT-009 adds a paraphrased coffee-supplier retrieval requirement. No device pass claimed.

Unattended loop (#156): UPD-008 rejects ineligible updates, unavailable consent/permission, unsafe state, wrong artifact digest, size, CI state, version and duplicate/bounded retries. UPD-009 is conditional on an actual automatic install and package replacement; it must never report PASS from a synthetic session. Durable WorkManager receipt delivery is independent of Activity visibility. Actual background-only complete suite execution after process replacement remains unimplemented.

UPD-010 exercises independent update policy for Activity/staging, recording, backup, battery, thermal and stale-version exclusion. Actual WorkManager download/install and post-replacement execution remain device-pending.
