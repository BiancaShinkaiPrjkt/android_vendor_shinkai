SHINKAI_BUILD_DATE := $(shell date -u +%Y%m%d-%H%M)

SHINKAI_PLATFORM_VERSION := heptakaideka

SHINKAI_VERSION := $(SHINKAI_BUILD)-$(SHINKAI_PLATFORM_VERSION)-$(SHINKAI_BUILD_DATE)
SHINKAI_VERSION_PROP := seventeen

# Shinkai Platform Version
PRODUCT_PRODUCT_PROPERTIES += \
    ro.shinkai.build.date=$(SHINKAI_BUILD_DATE) \
    ro.custom.device=$(CUSTOM_BUILD) \
    ro.shinkai.maintainer=$(SHINKAI_MAINTAINER) \
    ro.shinkai.version=$(SHINKAI_PLATFORM_VERSION)-$(CUSTOM_BUILD)-$(SHINKAI_BUILD_DATE)
    net.shinkai.version=$(SHINKAI_VERSION_PROP)

# Updater
ifeq ($(IS_OFFICIAL),true)
    PRODUCT_PRODUCT_PROPERTIES += \
        net.pixelos.build_type=ci
endif
