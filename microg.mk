# microG variant: de-Googled base plus microG's reimplementation of Play Services.
# Same arrangement as the NX809J tree.
#
# Used by evolution_madrid.mk when MADRID_MICROG := true. It does NOT inherit gms_core.mk:
# microG replaces GmsCore, GSF and the Play Store. com.android.vending here is microG
# Companion, which shares the Play Store's package name, so the two cannot coexist.
#
# The signature spoofing microG needs is already in Evolution X's package manager
# (MicrogUtils): only microG-signed com.google.android.gms / com.android.vending may present
# Google's certificate through their own "fake-signature" meta-data.
#
# Not provided by microG: Google Wallet tap-to-pay. Play Integrity is not met either.

# Privileged apps normally carry uncompressed dex. microG ships compressed dex, and letting
# the build uncompress it rewrites the zip and destroys the APK Signature Scheme v2 block, so
# the APK is rejected as tampered. Set here only, so the other variants keep the usual rule.
DONT_UNCOMPRESS_PRIV_APPS_DEXS := true

PRODUCT_PACKAGES += \
    MicroGGmsCore \
    MicroGCompanion \
    MicroGGsfProxy
