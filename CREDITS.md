# Credits

This port stands on other people's work. Keep this file up to date whenever something is taken,
adapted or learned from another project, and repeat the relevant lines in any public post.

## Code shipped in this build

- **Mi Control** (own work) — the rear display's clock, viewfinder, gestures and buttons.
  Its log capture and the power-menu "Capture log" action are ported from our own NX809J
  (RedMagic 11 Pro) work.
  It replaced Magic Rear, which test builds shipped until 2026-12-27 and which showed what the
  rear panel can do (see "References studied").
- **MindTheGapps** — the Google apps of the GApps variant, unmodified, as their own makefile
  lists them. <https://github.com/MindTheGapps/vendor_gapps> (branch `cinnamonbun`)
- **LineageOS** — the ROM itself, and `hardware/xiaomi` (the telephony stub in
  `radio/xiaomi-telephony-stub` is copied from it). <https://github.com/LineageOS>
- **Evolution X** — the ROM of the `evolution-cnb` branch. <https://github.com/Evolution-X>
- **NX809J port** (own work) — the Evolution X branch's Dialer, Launcher3, LatinIME, privacy
  guard, screenshot-to-clipboard and VoIP recorder changes are ported from our RedMagic 11 Pro
  tree. <https://github.com/IronShing>
- **microG** — the microG variant ships the project's unmodified release APKs (Apache-2.0),
  which are downloaded separately. <https://github.com/microg/GmsCore>
- **Shizuku** (RikkaApps) — the user-service pattern the built-in rear shell follows.
  <https://github.com/RikkaApps/Shizuku>
- **Qualcomm / Xiaomi** — proprietary telephony, IMS and vendor components taken unmodified from
  the stock HyperOS firmware.

## References studied (no code copied unless listed above)

- **Magic Rear** by **896kb**, MIT licence — the rear display app this port used first; the
  rear panel, touch and brightness groundwork was learned from it. Not shipped any more.
  <https://gitlab.com/896kb/ai-usage-companion> · <https://rear.896.ro>
  Its own credits: **u/Over_Squash3318** (panel working on the Xiaomi 17 Pro Max) and
  **migwynkriid** (AI button remapping for the Xiaomi 18 Pro, rear brightness profiles).
- **lolipuru** — sm8850-common and popsicle device trees; the Xiaomi camera integration approach.
- **SoftOS** (softos-rom) — LineageOS 24 for the Xiaomi 17 Pro Max; public device trees.
  <https://github.com/softos-rom>
- **Logic-Studio**, **Lafnaps / skyward** — madrid recovery profiles.
- XDA "pudding" LineageOS 24 thread (Xiaomi 17) — feature and known-issue notes.
- **MiCode/Xiaomi_Kernel_OpenSource** — Xiaomi's published kernel sources (`popsicle-w-oss`,
  `bsp-lhasa-x-oss`): touch-driver and fingerprint-driver headers.
- **mweinbach/lineage-os-xiaomi17u** (Xiaomi 17 Ultra "nezha") — `docs/telephony-fixes-20260912.md`:
  the cause of the `vendor.qmipriod` restart loop (it opens `log.txt` in its own data directory and
  the stock vendor policy has no rule for it) and the two allow rules that stop it. Confirmed live
  on madrid 2026-12-26; not yet shipped in this tree.
  <https://github.com/mweinbach/lineage-os-xiaomi17u>
- **LineageOS** `hardware/lineage/interfaces/health` — the charging-control service that
  `health/service.cpp` (limit mode over `smart_charge/soc_limit`) is modelled on.
- NX809J port (own work) — `pixel_pitch` for the lock-screen fingerprint icon and the
  BatteryService ADAPTIVE_LONGLIFE patch for the charge-limit icon.
