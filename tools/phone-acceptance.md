# Physical phone acceptance runner

One-time setup on the Poco (or use an ADB-connected computer): install Termux from a trusted source, then `pkg install python android-tools curl`. Enable Developer options and Wireless debugging and pair your explicitly chosen device with `adb pair IP:PAIR_PORT`, then connect with `adb connect IP:CONNECT_PORT` (ports differ). Run `adb devices` and use the exact device serial. Device must be unlocked and MIUI may require permission to install through ADB. Keep the phone charging; do not interact with its UI while the runner is executing.

In Nemo, tap Logs → Link private diagnostics file and select a private Google Drive folder. The app will include fixed-format runner results in that report. The runner is not a remote access service.

Download:
```sh
curl -fL https://raw.githubusercontent.com/MonsterMunch/nemos-baby/main/tools/phone_acceptance.py -o phone_acceptance.py
python phone_acceptance.py --serial IP:CONNECT_PORT --install --watch
```

Without `--install` the runner never installs updates; without `--watch` it exits after one smoke run. Watch mode checks every ten minutes and runs on a newer release. Stop with Ctrl+C. ADB must stay connected; reconnect after a restart if Android disconnects it.

The runner verifies release SHA-256, requires monotonically increasing version codes and relies on Android's signing checks. Never uninstalls or clears app data. Tests add only built-in fictional demo fixtures and open screens without saving identity decisions. It checks demo idempotence, library question and voice UI, graph and fictional ambiguity review. BLOCKED means a prerequisite is unavailable, e.g. graph indexing not finished or phone locked. No audio injection, no private transcript or screenshot capture outside transient on-device UI hierarchy inspection. No private UI text is printed or uploaded. Test results are externally reported, not cryptographic proof. Full inference, recording and long-meeting timing still need targeted device acceptance.
