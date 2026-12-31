# What's new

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
