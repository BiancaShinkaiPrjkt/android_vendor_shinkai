# Common PixelOS stuff.

# Bootanimation
ifeq ($(strip $(TARGET_SCREEN_WIDTH)),)
    $(warning "TARGET_SCREEN_WIDTH is undefined, assuming 1080p")
else
    $(call soong_config_set,vendor_custom,bootanimation_res,$(TARGET_SCREEN_WIDTH))
endif

PRODUCT_PACKAGES += \
    bootanimation_pixelos

# Call Recording
TARGET_CALL_RECORDING_SUPPORTED ?= true

ifneq ($(TARGET_CALL_RECORDING_SUPPORTED),false)
PRODUCT_COPY_FILES += \
    vendor/custom/config/permissions/com.google.android.apps.dialer.call_recording_audio.features.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/permissions/com.google.android.apps.dialer.call_recording_audio.features.xml
endif

# Charger
WITH_LINEAGE_CHARGER := false
WITH_CUSTOM_CHARGER ?= true
ifneq ($(WITH_CUSTOM_CHARGER),false)
PRODUCT_SOONG_NAMESPACES += \
    vendor/custom/charger

PRODUCT_PACKAGES += \
    custom_charger_animation \
    custom_charger_animation_vendor
endif

# Enable Material Design 3 Expressive
PRODUCT_PRODUCT_PROPERTIES += is_expressive_design_enabled=true

# Face Unlock
TARGET_FACE_UNLOCK_SUPPORTED ?= $(TARGET_SUPPORTS_64_BIT_APPS)
TARGET_PROVIDES_FACE_UNLOCK_HAL ?= false

ifeq ($(TARGET_PROVIDES_FACE_UNLOCK_HAL), false)
ifeq ($(TARGET_FACE_UNLOCK_SUPPORTED),true)
PRODUCT_PACKAGES += \
    ParanoidSense

PRODUCT_SYSTEM_EXT_PROPERTIES += \
    ro.face.sense_service=true

PRODUCT_COPY_FILES += \
    frameworks/native/data/etc/android.hardware.biometrics.face.xml:$(TARGET_COPY_OUT_SYSTEM)/etc/permissions/android.hardware.biometrics.face.xml
endif
endif

# GMS
include vendor/custom/config/pixel.mk

# EPPE
ifneq ($(TARGET_DISABLE_EPPE),true)
# Require all requested packages to exist
$(call enforce-product-packages-exist-internal,$(wildcard device/*/$(CUSTOM_BUILD)/$(TARGET_PRODUCT).mk),product_manifest.xml rild Calendar android.hidl.memory@1.0-impl.vendor vndk_apex_snapshot_package vendor_supplemental_security_patches.xml)
endif

# LMOFreeform
PRODUCT_PACKAGES += \
      LMOFreeform \
      LMOFreeformSidebar

# GameSpace
PRODUCT_PACKAGES += \
        GameSpace

# ShinkaiWalls
PRODUCT_PACKAGES += \
        ShinkaiWalls

# AppDataBackup
PRODUCT_PACKAGES += \
    AppDataBackup

# PixelNowPlaying
PRODUCT_PACKAGES += \
    PixelNowPlaying

# Disable default frame rate limit for games
PRODUCT_PRODUCT_PROPERTIES += \
    debug.graphics.game_default_frame_rate.disabled=true

# Lineage-specific file
PRODUCT_COPY_FILES += \
    vendor/custom/config/permissions/privapp-permissions-lineagehw.xml:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/permissions/privapp-permissions-lineagehw.xml

# Google Photos Pixel Exclusive XML
PRODUCT_COPY_FILES += \
    vendor/custom/prebuilt/common/etc/sysconfig/pixel_2016_exclusive.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/sysconfig/pixel_2016_exclusive.xml

# Pixel Weather / At a Glance Doze whitelist
PRODUCT_COPY_FILES += \
    vendor/custom/prebuilt/common/etc/sysconfig/bianca_weather_power_whitelist.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/sysconfig/bianca_weather_power_whitelist.xml

# Overlay
PRODUCT_PACKAGE_OVERLAYS += \
    vendor/custom/overlay/common

ifeq ($(TARGET_IS_TABLET),true)
PRODUCT_PACKAGE_OVERLAYS += \
    vendor/custom/overlay/tablet
endif

PRODUCT_PACKAGES += \
    FrameworkOverlayCustom \
    GoogleDialerOverlayCustom \
    ImeNavBarSpaceOverlay \
    SettingsOverlayCustom

# Quick Tap
ifneq ($(TARGET_SUPPORTS_QUICK_TAP),false)
PRODUCT_PACKAGES += \
    ColumbusService
endif

# TouchGesture
PRODUCT_PACKAGES += \
    TouchGestures

# Updater
include vendor/custom/config/ota.mk

# Version
include vendor/custom/config/version.mk

# AppLock & Sandbox
PRODUCT_PACKAGES += \
    AppLocker \
    AxSandbox

# BiancaTools (NFC Access Card, Mock Location, Ethernet)
PRODUCT_PACKAGES += \
    BiancaNfcCard \
    BiancaMockLocation \
    BiancaEthernet

PRODUCT_DEXPREOPT_SPEED_APPS += \
    AppLocker

# BuildFingerprint override to fix Google Messages RCS and Google Wallet
# Applies to all devices except mainline Pixel targets
TARGET_ENABLE_FP_OVERRIDE ?= true
ifeq ($(TARGET_ENABLE_FP_OVERRIDE),true)
ifeq ($(filter $(or $(CUSTOM_BUILD),$(TARGET_DEVICE)), \
    cheetah panther lynx \
    husky shiba akita felix tangorpro \
    tokay caiman komodo comet tegu \
    mustang blazer frankel rango \
    stallion yogi kodiak grizzly cubs \
    ),)
PRODUCT_BUILD_PROP_OVERRIDES += \
    BuildFingerprint=google/bluejay_beta/bluejay:CANARY/ZP11.260918.007/16484274:user/release-keys
endif
endif

# Vanadium Browser
PRODUCT_PACKAGES += \
    TrichromeChrome
