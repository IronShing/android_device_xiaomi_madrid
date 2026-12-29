# LineageOS 24.0 and Evolution X device tree: Xiaomi 18 Pro Max (`madrid`)

**Status: boots and is in daily-style use on one phone.** Unofficial. Tested on a single unit:
CN hardware carrying the Global firmware named below. Nothing here is endorsed by LineageOS or Xiaomi.

| | |
|---|---|
| Device | Xiaomi 18 Pro Max (CN `M154FF`; Global `2611FPNFAG`) |
| SoC | Snapdragon 8 Elite Extreme Gen 6 (SM8975), board platform `art` |
| Kernel | stock GKI `6.18.21-android17-5` (Xiaomi's `boot`, not rebuilt, not modified) |
| Required stock base | HyperOS 4 Global **`OS4.0.5.0.XEOMIXM`**, Android 17 (`CP2A.260605.016`), security patch 2026-10-01 |
| Target | LineageOS 24.0 (Android 17), release config `cp2a` |

## This branch: Evolution X (`evolution-cnb`)
This branch adds an **Evolution X** (Android 17, manifest branch `cnb`) product,
`evolution_madrid`, next to the LineageOS one. The LineageOS release state is the
[`lineage-24.0`](https://github.com/IronShing/android_device_xiaomi_madrid/tree/lineage-24.0)
branch; the text below this section still describes that build.

**Status: private test builds only, on one phone. No Evolution X image has been released.**
Unofficial; not endorsed by Evolution X.

```
repo init -u https://github.com/Evolution-X/manifest -b cnb --git-lfs
# add this repository at device/xiaomi/madrid (branch evolution-cnb), then:
repo sync -c -j8
bash device/xiaomi/madrid/patches-evolution/apply-patches.sh
bash device/xiaomi/madrid/scripts/import_stock_configs.sh <stock product dir>
bash device/xiaomi/madrid/scripts/import_stock_radio.sh   <stock system_ext dir> <stock system dir>
source build/envsetup.sh
lunch evolution_madrid-cp2a-user
export LINEAGE_BUILD=madrid      # lunch sets it only for lineage_* products
m systemimage systemextimage productimage
```
Use `patches-evolution/` on an Evolution X tree and `patches/` on a LineageOS tree, never both.
The Evolution X patches were made against the `cnb` sources of late December 2026.

Variants (environment variables), in `evolution_madrid.mk`, named as in the NX809J tree:
- **MinimalGApps** (default): Play Store, GMS Core and the Services Framework only
  (`gms_core.mk`), the rest AOSP. Despite the name it is not de-Googled.
- **microG** (`MADRID_MICROG=true`): no Google apps; microG Services, Companion and GsfProxy
  (`microg.mk`). Download the three upstream APKs named in `microg/prebuilt/README.md` first:
  they are not in this repository, and the build stops without them for every variant.
- **FullGApps** (`MADRID_MINIMAL=false`): Evolution X's full Google app set.
- `MADRID_NOGAPPS=true`: no Google components and no microG.
- `MADRID_PERSONAL=true`: the owner's variant. It needs a private `vendor/madrid-personal`
  that is not published, so it does not build from this repository alone.

The released images also carry three things that are not in this repository: Google's
swipe-typing library for the keyboard, a PDF viewer, and the Xiaomi stock camera. A build from
this repository alone has none of them (it keeps Lineage Camelot, and Aperture is the camera).

What `patches-evolution/` adds over the LineageOS set:

| Repo | Change |
|---|---|
| `frameworks/base` | per-app privacy guard hooks (camera, microphone, location; "only while touching"); screenshots copied to the clipboard; a clock on the home screen's status area; the lock-screen camera shortcut opens one camera activity instead of a chooser; `config_cameraWarmUpOnLaunch` (off here: the HAL warm-up made the stock camera fail to open from the lock screen); an app in a call keeps the audio mode; no marquee on the Dynamic Bar clipboard chip; `FORCE_STOP_PACKAGES` allowlisted for the launcher |
| `frameworks/av` | as LineageOS, plus `USAGE_UNKNOWN` in audio policy mixes and loudness/EQ effect handling (for call recording) |
| `packages/apps/Dialer` | call recording additions, answer on speaker, swipe to call (from the NX809J tree) |
| `packages/apps/Launcher3` | force stop from the app menu, bottom search, uncapped drawer search (from the NX809J tree) |
| `packages/inputmethods/LatinIME` | number row, clipboard history and chip, e-mail suggestions, refreshed dictionaries (from the NX809J tree). Swipe typing needs a library that is not in this repository |
| `packages/apps/Glimpse`, `packages/apps/LineageParts` | a photo opened from the camera thumbnail opens its album, so earlier shots can be swiped to; a `BLUETOOTH_PRIVILEGED` allowlist line |
| `vendor/lineage` | prebuilt-kernel defaults, `EVO_VERSION_SUFFIX` honoured in the version string, `TARGET_EXCLUDES_CAMELOT` |

The side "AI" key is mapped to `MACRO_1` (`configs/keylayout/gpio-keys.kl`); a double press
toggles the torch (`frameworks/base` patch, `ro.config.side_key_torch`). On the dozing lock
screen only the newest pulsing notification is drawn (two used to overlap). The Clock widget's
time is white on a dark wallpaper (`packages/apps/DeskClock`).

New in the tree itself: `VoipRecorder/` (records app calls on the user's choice, on the device
only) and Mi Control's Display and Privacy pages, camera offline switch, one-time-code copy and
home clock.

## Approach
Xiaomi has not published kernel source for madrid, and LineageOS has no CAF support for the `art`
platform. This tree builds only the **LineageOS userspace** (`system`, `system_ext`, `product`).
Everything else stays stock HyperOS 4:

- boot chain: `boot` (GKI), `init_boot`, `dtbo`, `vbmeta` — untouched
- `vendor_boot` — stock, except the first-stage `fstab.qcom` (see "Flashing")
- `super`: stock `vendor`, `odm`, `vendor_dlkm`, `system_dlkm`, `mi_product`; `mi_ext` is empty

## What works (tested on the one phone)
Calls, VoLTE, video calls, SMS, mobile data, Wi-Fi, fingerprint, the nine cameras (through
Aperture), Bluetooth audio, charge limit with the shield icon, SELinux enforcing, and the rear
screen through **Mi Control** (`MiControl/`): clock, camera viewfinder for photos, double tap to
wake and sleep, cover to turn off, camera and video buttons, media controls, and a new message
shown for a few seconds only while the phone lies face down with the back uncovered (app and
sender; the text only if switched on; the lock screen's privacy settings are followed).
"Capture log" in the power menu (unlocked only) saves logcat, masked properties and ANR traces to
`Download/MiControl-logs/`; nothing is sent anywhere.

## Known issues and limits
- Not tested: 5G, NFC, overnight battery drain, stock recovery with the patched `vendor_boot`.
- Written but not yet tried by hand: the viewfinder pausing while a keyboard is shown.
- aptX Adaptive is not offered (the codec is dropped; see `patches/packages_modules_Bluetooth`).
- A Bluetooth connect started from the phone after re-pairing is unconfirmed.
- The LineageOS Updater app is present, but there are no OTA updates.
- No custom recovery exists for this device.
- An unlocked bootloader means no Play Integrity device verdict. Nothing is spoofed.
- A plain `m` build signs the APEX modules with the public AOSP test keys. Set up your own APEX
  keys if that matters to you.
- Two inert files still name the Magic Rear package used by earlier test builds
  (`configs/sysconfig/magicrear.xml`, `rear/madrid-rear-default-permissions.xml`, and one
  `seapp_contexts` line). They are kept only so the tree reproduces the released image.

## What is in this tree
| Path | |
|---|---|
| `MiControl/` | the device's control app and rear-screen UI (platform signed, system uid) |
| `rear/input/` | reads the rear touch panel while that display is off, for Mi Control |
| `health/` | charging control (limit mode over the kernel's `smart_charge/soc_limit`) |
| `touch/` | touch mode helper |
| `radio.mk`, `radio/` | call audio and IMS: telephony libraries from source, a telephony stub copied from LineageOS `hardware/xiaomi`, and stock Qualcomm files that you import yourself |
| `sepolicy/` | policy for the above |
| `overlays/`, `overlay/` | resource overlays (screen, SystemUI, telephony, carrier config) |
| `patches/` | changes to repos that are not forked (below) |
| `scripts/` | import scripts, `build_super.sh`, `release_gate.sh` |

### Patches (`patches/apply-patches.sh`)
| Repo | Change |
|---|---|
| `hardware/qcom-caf/common` | treat `art` as the UM 6.12 family |
| `frameworks/base` | trust Xiaomi's platform certificate for platform signature permissions, only for apps on the stock `vendor`/`odm` partitions (digest in `ro.lineage.vendor_platform_cert`); no lock-screen clock on the rear panel; display layout configuration read from `/product`; a sleeping second display no longer delays transitions on the main one; charge-limit shield icon; "Capture log" power-menu action |
| `frameworks/av` | skip audio ports, routes, attributes and encodings of the stock audio HAL that this framework does not know instead of rejecting the whole configuration; read Xiaomi's 0..150 volume curves correctly |
| `packages/modules/Bluetooth` | A2DP provider codec fix; drop codecs whose capabilities overflow the AVDTP buffer |
| `system/sepolicy` | rules the stock vendor policy lacks (`madrid_vendor_fixes.cil`) |
| `packages/apps/Dialer` | video call surface size |
| `packages/apps/Aperture` | tells Mi Control the camera mode (photo or video) |

The `frameworks/base` certificate change widens trust on purpose: read it before you reuse it.

## Proprietary files
Xiaomi's and Qualcomm's files are **not** in this repository. Take them from your own copy of
Global `OS4.0.5.0.XEOMIXM` (unpack `super` from Xiaomi's fastboot ROM with `lpunpack`, then the
EROFS images with `fsck.erofs --extract`):

```
bash device/xiaomi/madrid/scripts/import_stock_configs.sh <stock product dir>
bash device/xiaomi/madrid/scripts/import_stock_radio.sh   <stock system_ext dir> <stock system dir>
```
The first copies the two panel brightness configs (`proprietary-files.txt`) and adds the rear
panel's auto-brightness curve. The second copies the telephony and IMS files
(`proprietary-files-radio.txt`) into `radio/blobs` and checks them against `radio/blobs.sha256`.

## Build
```
repo init -u https://github.com/LineageOS/android.git -b lineage-24.0 --git-lfs
mkdir -p .repo/local_manifests
curl -Lo .repo/local_manifests/madrid.xml \
  https://raw.githubusercontent.com/IronShing/android_device_xiaomi_madrid/lineage-24.0/manifest/madrid.xml
repo sync -c -j8
bash device/xiaomi/madrid/patches/apply-patches.sh
bash device/xiaomi/madrid/scripts/import_stock_configs.sh <stock product dir>
bash device/xiaomi/madrid/scripts/import_stock_radio.sh   <stock system_ext dir> <stock system dir>
source build/envsetup.sh
lunch lineage_madrid-cp2a-user
m systemimage systemextimage productimage
```
The patches were made against the LineageOS 24.0 sources of late December 2026; later sources
may need them rebased.

Switches (environment variables):
- `MADRID_GAPPS=true` — include MindTheGapps. Put
  <https://github.com/MindTheGapps/vendor_gapps> (branch `cinnamonbun`) in `vendor/gapps` first.
  Run `m installclean` as its own command when you switch variants.
- `MADRID_RELEASE=true` — marks a build meant for other people; refuses the test switch below.
- `MADRID_TEST_ADB_KEYS=<file inside the source tree>` — test builds only: pre-authorised adb.
  Never give such an image to anyone.

Sign with your own keys (`vendor/lineage-priv/keys`); a build signed with the public test keys
is not safe to use.

### Pack and check
```
bash device/xiaomi/madrid/scripts/build_super.sh out/target/product/madrid <dir with stock *_a.img> super.img
bash device/xiaomi/madrid/scripts/release_gate.sh out/target/product/madrid <private terms file>
```
`build_super.sh` packs our three images with the stock `vendor_a`, `odm_a`, `vendor_dlkm_a`,
`system_dlkm_a`, `mi_product_a` and a 4096-byte empty `mi_ext_a` (virtual A/B, 3 metadata slots,
group 18779996160 bytes, super 18790481920 bytes). `release_gate.sh` checks the build type, the
signing certificate, leftover adb keys, and that every privileged app has its permission
allowlist: a missing allowlist entry is a boot loop.

The gate also fails if any APEX module is still signed with a key from the source tree (their
private halves are public), or if no private terms file is given. A release build therefore needs
your own keys in `vendor/lineage-priv/keys/`: the usual app certificates, plus for every APEX a
payload key named as in its `apex_key` module (`<name>.pem` + `<name>.avbpubkey`, found there by
name) and a container certificate set through `PRODUCT_CERTIFICATE_OVERRIDES`. Prebuilt APEXes
(Google's GMS module in the GApps variant, the CTS shim) keep their makers' signatures. The terms
file lists strings that must not be in the images (home path, host name, serial, email), one per
line; keep it out of the repository.

Validate the combined SELinux policy offline (`secilc`) against the stock vendor and odm policy
before you flash: the phone compiles it at every boot and a failure there is a boot loop too.

## Flashing
Read all of this first. A mistake here can leave the phone unbootable.

- Bootloader unlocked, phone on Global `OS4.0.5.0.XEOMIXM`. Other firmware versions are untested.
- `vendor_boot`: take the stock image and change only `first_stage_ramdisk/fstab.qcom`: remove
  `avb=…` from the `system`, `system_ext`, `product` and `mi_ext` lines, and change the `vendor`
  lines from `avb=vbmeta` to `avb=vbmeta_system`. Leave everything else as it is.
- From fastboot, slot `a`: flash `vendor_boot`, flash `super`, erase `metadata` and `userdata`,
  reboot. This erases the phone.
- **Never** flash a modified `vbmeta` or use `--disable-verity` / `--disable-verification`: this
  bootloader rejects it and marks the slot unbootable.
- **Never** relock the bootloader, and never run Xiaomi's `flash_all_lock` script.
- Back to stock: Xiaomi's fastboot ROM for the same or a newer version with `flash_all.sh`.
  Never an older or another region's ROM (anti-rollback).

## Credits
See [CREDITS.md](CREDITS.md).
