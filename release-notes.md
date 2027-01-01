# What's new

- GraphRAG now offers an explicit source-linked path between two indexed concepts, with up to eight hops, candidate matching-words links and explicit identity decisions. New graph passages are automatically queued once for local-model evidence enrichment (when a model is loaded and idle); old unprocessed passages can be explicitly queued without replaying completed ones. Exact source quotes are validated and claims remain unverified.
- Knowledge gaps are incrementally detected from source questions, local-model uncertainty proposals, ambiguous identities, conflicting claims and insufficient local retrieval coverage. The encrypted inbox separates tutorial and personal data, links sources, suggests editable spoken or typed queries, and supports resolve/dismiss with reversible review history.
- Automatically capture isolated self-test failures in a persistent, deduplicated defect inbox. A later pass is retained without automatically closing the defect. Full regression can run once per version while charging with a model ready, in addition to automatic smoke checks. Blocked/cancelled tests are not defects.
- Optional direct GitHub reporting uses a user-configured encrypted fine-grained token restricted to the repository. It sends source-free failure metadata only, searches for existing defect markers, records issue receipts and retries pending reports. No embedded credentials or personal source uploads. Without a token, defects remain local and can be opened as GitHub drafts.
- Added isolated tests for knowledge gap receipts, review undo and scope, explicit graph paths, and failure deduplication. Tests not executed by the developer; device execution and CI publication remain unverified.

## Previous batch

## Maison Ridicule learning campaign — five-issue batch
- Optional, bounded Wikipedia downloads use the actual public API, preserve revision URL, date, contributor attribution and CC BY-SA 4.0 notice. Offline notes remain available without download; repeat loads reuse the saved revision.
- Original PDF and UTF-8 supplier fixtures use the production extraction routines. The synthetic two-voice sample is decoded by TinyASR when verified packs are installed, displaying actual transcript, speaker estimates and reference wording. No user microphone is involved.
- Graph retrieval traverses up to four hops and can follow same-spelling mentions across sources without merging identities. Explicit different-identity decisions are respected. Candidate paths and exact source wording are shown; broader concepts and source predicates remain heuristic. Price replacement extraction retains effective date and earlier value.
- Added isolated onboard checks for actual file extraction, Wikipedia response attribution, cross-source graph path, price replacement and synthetic speech. No developer-side tests or physical device tests were run.
- Existing installed sources are not automatically re-curated or re-indexed on upgrade; improved extraction applies to new sources. Wiki and file imports are opt-in. Full general-purpose relation extraction still requires device evaluation.

## Previous campaign release

- Learn ORAK opens a nine-exercise interactive campaign, Maison Ridicule / The Psychology of Luxury. Sample data includes 3 fictional meetings, fictional pricing and supplier records, and attributed original factual reference notes on economics, ownership, reported news and vanilla. The earlier Project Lantern fixtures remain separate.
- Each exercise offers an editable spoken or typed question, real local retrieval/inference, source inspection, revealable expected checkpoints and persistent self-reported review progress.
- Sample loading is opt-in and idempotent, indexes only campaign sources and does not queue model-generated summaries. Explicit removal targets campaign records only. Tutorial chat history can be deleted separately.
- Graph and timeline examples query the existing graph with demo scope; relation extraction remains heuristic with optional model-backed evidence, not a guarantee of complete arbitrary-topic relationships. Attributed reference notes are not downloaded Wikipedia pages. Live recording, web research and importing your own files are guided practice activities, not simulated successes.
- Added isolated tutorial import, scope, graph and cleanup checks (not run in this development pass).

## Prior release

- Saved meeting transcripts are indexed independently of optional AI notes. A one-time source-only reconciliation fills missing meeting entries, and new recordings enter a durable source queue. Graph and semantic indexing follow without re-running meeting summaries.
- Device self-tests open from the active status and show live colour-coded pass, fail, blocked and running results. The isolated meeting fixture uses the production source indexing helper.
- Local curation uses cancellable streaming HTTP calls, retaining phase-specific source-free failure diagnostics and existing checkpoints.
- A separate ORAK mobile APK (ie.orak.mobile) supports explicitly initiated password-encrypted transfer of source records, index documents, review decisions, aliases, model evidence and curation receipts. Original package remains installed; normal in-place updates continue separately. Transfer archives are limited to 32 MB and model weights require re-download. Do not uninstall the original until verification.
- All release assets use ORAK branding. No physical-device testing performed in this development pass.

## On-device regression

- Automatic smoke checks and manually selectable full regression; cancellation, durable interrupted-run reporting, and previous-run failure counts.
- Isolated encrypted chat/meeting/source/graph/vector storage; source queue recovery, no-work restart, duplicate indexing, deletion, provenance, identity/alias undo and logical migration checks.
- Full profile uses the existing synthetic two-speaker recording for native TinyASR WER, timing, speaker alignment and transcription-to-graph checks; optional cached MiniLM and local inference checks.
- Missing models, live microphone, real touch automation, process-death and physical APK migration are explicitly blocked rather than reported as passing. Stable failure IDs support defect drafts.
- Physical device execution pending.
