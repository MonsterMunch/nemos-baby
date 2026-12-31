# ORAK on-device QA

Use **Logs → Device self-tests**, or tap the self-test status while a run is active.

- **Smoke**: automatic once per APK build, quick policy, payload, encrypted vault, production meeting source queue, no-new-work reopen, retrieval, graph, ambiguity and deletion checks.
- **Full regression**: manually started; additionally tests backup authentication and corruption rejection, isolated encrypted vector storage, identity/alias migration, cached MiniLM, local inference against reference facts, and the original synthetic two-speaker PCM fixture through TinyASR and the saved meeting index.
- **Stop**: requests cancellation and cancels active LLM HTTP work. Native ASR or embedding calls may finish their current operation before isolated fixture cleanup.
- **PASS** means the named assertion succeeded. **FAIL** includes a fixed diagnostic reason or exception type. **BLOCKED** means an unavailable prerequisite, cancellation, skipped profile, or functionality requiring separate instrumentation. A blocked run is not a complete acceptance pass.
- The QA stores use separate directories, preferences, and Keystore aliases. Speech is the repository's synthetic fixture, not microphone audio. Optional models must be already cached; QA does not fetch them. Model output and user source contents are not emitted in test reports.
- A persistent run receipt prevents interrupted tests repeatedly restarting on app launch. The dashboard exposes the partial report; manually rerun if interrupted. Same-profile previous results are retained for comparison.
- Failure IDs remain stable across releases. Draft defects are user-reviewed and not auto-posted. Real UI touches, microphone routing, actual APK update and cross-package migration, and lifecycle interruption require additional device instrumentation; the dashboard reports them blocked rather than claiming coverage.
- The WER ceiling (55%) and speaker overlap threshold (50%) are inherited from the existing synthetic fixture; they are regression floors, not claims of human-speech accuracy. All timing metrics are device-local and depend on thermal/model state.
