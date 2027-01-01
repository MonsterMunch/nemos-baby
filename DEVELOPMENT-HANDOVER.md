# ORAK — Development handover (1 January 2027)

Repository: https://github.com/MonsterMunch/orak · main. Android target: Poco F7 Ultra. User-facing build number comes from GitHub Actions run number; compiled and published versions are distinct. Update via normal app updater; preserve installed package identity unless user explicitly elects migration.

## Product objective
A private, cumulative offline knowledge vault. Local LLM + TinyASR + encrypted local source store + BM25/MiniLM/RRF + source-backed GraphRAG. It should become more valuable as knowledge accumulates, not endlessly reprocess unchanged input. No daily briefing requested. Keep original evidence, conflicting claims, reversible identity decisions, and fictional tutorial data separate.

## Latest development batch
- #127: generalized graph extraction through source-validated local model annotations, broader heuristic concepts/predicates, incremental model-evidence queue, four-hop retrieval, explicit eight-hop source paths, candidate matching wording distinct from confirmed identity. User can explicitly queue only previously unenriched passages. Existing completed work is not reset on update.
- #130: encrypted knowledge-gap inbox, incremental source scan receipts, source-linked explicit uncertainty, model-proposed questions, conflicting claims, identity ambiguity, and insufficient retrieval coverage; review, resolve/dismiss/undo and local query actions. Demo scope is separate.
- #129: persistent automatic isolated self-test failure journal, stable per-check signature, repeat counts, pass-after-failure status, optional direct GitHub submissions and recurrence comments with issue receipts. Requires an explicit fine-grained Issues read/write token provisioned in-app for automated transmission. If none is configured, local capture still works and drafts can be opened. No private data or raw logs are submitted. Smoke once/version; full once/version when charging, model ready, and idle.
- Maison Ridicule (#123–128): original fictional internal/public meetings; attributed real Gucci controversy and economics references; actual Wikipedia downloads, original PDF/TXT and two-voice synthetic speech; nine exercises, local evidence, graph paths, timeline and voice interaction. Download/record/import actions explicit, sample storage scoped and removable. Keep earlier Project Lantern data separate.

## Important implementation notes
MainActivity owns native Android UI and worker scheduling. LocalDocuments is the encrypted document/index/provenance implementation; per-source graph and gap payloads are AES-GCM encrypted, query tags HMAC keyed and decisions reversible. KnowledgeEvidence and EntityCandidates are bounded source-span heuristics, ModelEvidence validates local-model annotations against literal source wording. GuidedDemo and TutorialWikipedia define the tutorial fixtures. PhoneSelfTest exercises isolated vaults; DefectJournal/DefectReporter handle durable metadata and opt-in reporting. General knowledge extraction is probabilistic; evidence paths must distinguish candidate wording from identity confirmation. Never promise universal recall or factual certainty.

## Operating rules
- David wants implementation completed in batches (normally 5–10 issues) before publishing; no developer-run tests, no repeated builds for small edits, no request for him to validate unfinished functionality.
- Keep issues honest: distinguish code committed, CI compiled, APK published, and device-verified. GitHub Actions is the build source, not a claim of release success.
- No automatic migration re-curation: source and model evidence receipts survive updates and old work is only deliberately queued.
- Never send user prompts, private documents, transcripts, screenshots or raw logs in automatic diagnostics. GitHub reporting opt-in, narrowly scoped, token encrypted on device, never embedded in APK.
- New isolated checks are implemented but not executed by developer. After publication, rely on onboard device results and resulting defect reports; do not claim they passed until actual evidence exists.

## Next actions
1. Monitor the single CI build/publish resulting from the current batch, not individual feature builds.
2. Review onboard-generated failure receipts and fix actual reported regressions in the next batched release.
3. Do not add a daily briefing. Product scope remains trustworthy local cumulative intelligence.
