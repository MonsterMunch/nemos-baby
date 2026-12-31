## What's new
- Typed, exact-span entity extraction (people, organisations, projects, places, concepts), confidence indicators, and source-specific identity candidates. Existing decisions preserved during incremental re-indexing.
- Deduplicated ambiguity questions by source pair and spelling; type compatibility checks, decision timestamps, and improved evidence display.
- Encrypted directed relationship payloads and an encrypted, source-keyed temporal claim index. GraphRAG prioritises confirmed identities and directed edges, and includes genuinely expanded evidence alongside lexical/vector retrieval.
- Graph explorer filters by type, indexed date and demo scope, colour-coded node types and a source-linked knowledge timeline with provisional, historical and potentially conflicting assertions.
- Meeting checkpoints expose exact transcript evidence; explicit commitment wording creates source-linked action suggestions. Long-meeting retries retain successful smaller section sizes and retry truncated long sections.
- Live named entity extraction, resolution, graph projection and temporal evidence phases; Version 61 colour-coded live meeting list and duplicate-demo prevention/cleanup retained.

Limitations: extraction and temporal classification use conservative local patterns rather than an unrestricted general-purpose fact extractor. Source claims and action suggestions remain unverified. Inference reliability and the physical-device behaviour of this release require device evidence; no manual tests were run.
