# Notes for Claude Code

- Keep it plain Java 8 syntax without lambdas, so tools/build-offline.sh keeps working.
- ML Kit is the only library, used only in OnDevice. The offline build compiles it against stubs and leaves it out.
- tools/stubs holds compile-only signatures for APIs newer than 23. Update them when using a new API.
- Read nodes, use the database and call the network only on the worker thread. Touch views only on main.
- Every scan carries a generation number. Never draw results whose number is out of date.
- Count usage before sending. Never log screen text or the API key.
- Works on an Android 9 phone as of version 0.3: overlay alignment, live mode. Not yet tried on a phone: screenshots, Quick Settings tile (0.4).
  Debug with: adb logcat -s Targum AndroidRuntime
- Main target is Android 9 (API 28). Guard newer calls with SDK_INT; keep API 30 classes inside ServiceScreenshot.
