## What's new
- Faster meeting curation: the raw transcript is indexed first; title and AI notes use one bounded inference pass per section.
- Local inference timeout recovery stops a stalled engine before reloading the cached model.
- Automatic retries are bounded, with a manual retry option after repeated failures. Existing checkpoints are retained.
- Enhanced diagnostics: source size, queue depth, stage timings, HTTP response time, first content latency, output activity, checkpoint progress, failure phase and retry decisions.
- Version 57 features remain: live curation progress, browse while curating, fictional demo meeting, single release numbering and update changelog.

Signed ARM64 APK. Physical-device behavior has not been verified.
