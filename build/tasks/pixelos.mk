# Copyright (C) 2017 Unlegacy-Android
# Copyright (C) 2017,2020 The LineageOS Project
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#      http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.

# -----------------------------------------------------------------
# PixelOS OTA update package

MD5 := prebuilts/build-tools/path/$(HOST_PREBUILT_TAG)/md5sum

.PHONY: pixelos
pixelos: $(INTERNAL_OTA_PACKAGE_TARGET) $(DEFAULT_GOAL)
	$(hide) _cdate=$$(date -u -d @$$(cat $(BUILD_DATETIME_FILE)) +%Y%m%d-%H%M); \
		_pkg="$(PRODUCT_OUT)/PixelOS_$(CUSTOM_VERSION)-$${_cdate}.zip"; \
		rm -f "$(PRODUCT_OUT)"/PixelOS_$(CUSTOM_VERSION)-*.zip "$(PRODUCT_OUT)"/PixelOS_$(CUSTOM_VERSION)-*.zip.md5sum; \
		ln -f $(INTERNAL_OTA_PACKAGE_TARGET) "$$_pkg"; \
		$(MD5) "$$_pkg" | sed "s|$(PRODUCT_OUT)/||" > "$${_pkg}.md5sum"; \
		echo "Package Complete: $$_pkg" >&2
