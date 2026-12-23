# ريموت — IR remote for Android

A small, offline IR remote for a phone with an IR blaster. No accounts, no analytics, no tracking.
The only network use is the local network, for the Samsung TV's WiFi remote.

## Devices

- **Samsung TV** — IR (Samsung32, address 0x07) and, where the TV allows it, WiFi on the local network (Samsung websocket; the TV asks for permission on first connect).
- **Haier TV** — IR, NEC, address 0x04 (04 FB).
- **StarSat SR-X7 receiver** — NEC code sets, plus an auto-probe that walks candidate frames one at a time and saves the one that responds. The probe keeps its position per device and resumes a few codes back so nothing is skipped.

## Build

Requirements: JDK 17, Android build-tools 34.0.0, Android platform 34.

    KS_PW_FILE=/path/to/keystore-password ./build.sh 13 13.0

The script compiles the resources with aapt2, the sources with javac, dexes with d8, aligns and signs with apksigner.
Signing material (keystore, passwords) is deliberately not part of this repository.

## Layout

    AndroidManifest.xml
    res/                      launcher icon (adaptive, all densities)
    src/com/temzit/remote/
      MainActivity.java       all screens: home, device remotes, pairing, probe
      Probe.java              candidate frames for the auto-probe
      StarSets.java           StarSat NEC code sets
      Discovery.java          local network scan (SSDP / Roku ECP)
      SamsungWs.java          Samsung TV websocket remote

## Checks

    javac -d /tmp/chk src/com/temzit/remote/Probe.java src/com/temzit/remote/StarSets.java test/Checks.java
    java -cp /tmp/chk com.temzit.remote.Checks

Covers the NEC frame builder (every generated frame is decoded back to the bytes it was built from),
both probe candidate lists, and every key code in every StarSat set.
