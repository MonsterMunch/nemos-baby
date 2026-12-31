## What's new
- Fixed the updater regression: the Android version code now uses the same increasing number as the displayed version. Version 61 can upgrade directly without uninstalling or losing local data. Release publication rejects mismatched version metadata.
- Optional local-model evidence enrichment with strict verbatim source validation. Typed entities, explicit directed relationships and dated/provisional/historical claims enter the encrypted graph and timeline only when source spans match. Enable it from the offline encyclopaedia, or enrich one passage manually. No extra model download.
- Manual comparison of any two source mentions, including unrelated spellings, with reversible, encrypted decisions and type-aware automatic candidate matching. Exact repeat candidates can be discovered across older sources. Canonical identifiers now distinguish overlapping spans.
- Curation deadlines distinguish a missing first useful token, a stalled stream, and a hard total ceiling. Healthy slow token streams are no longer interrupted by the previous fixed three-minute deadline; the bounded optional enrichment pass retains a short hard timeout.
- Retains Version 62 graph/temporal explorer, source evidence actions, live technology phases and Version 61 meeting colours and duplicate-demo cleanup.

No manual testing performed. The long-meeting socket timeout still requires physical-device evidence. All proposed annotations remain unverified, even when their exact source spans are validated. Automatic enrichment is opt-in to avoid competing with user chat and meeting curation.
