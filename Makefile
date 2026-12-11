SHELL := /bin/bash
PIO := .venv/bin/pio
export PLATFORMIO_CORE_DIR := $(CURDIR)/.platformio

.PHONY: setup build upload monitor devices clean telemetry-config backend-check android-open android-build android-check android-test android-devices android-install

setup:
	$(PIO) pkg install --environment esp32-s3-devkitc-1

build: telemetry-config
	$(PIO) run

upload: telemetry-config
	$(PIO) run --target upload

monitor:
	$(PIO) device monitor

devices:
	$(PIO) device list

clean:
	$(PIO) run --target clean

telemetry-config:
	.venv/bin/python tools/configure_telemetry.py

backend-check:
	node --test supabase/tests/telemetry_validation.test.ts

android-open:
	"$(HOME)/.local/bin/android-studio" "$(CURDIR)/android"

android-build: telemetry-config
	. "$(HOME)/.config/android/env.sh" && cd android && ./gradlew assembleDebug

android-check: telemetry-config
	. "$(HOME)/.config/android/env.sh" && cd android && ./gradlew lintDebug

android-test: telemetry-config
	. "$(HOME)/.config/android/env.sh" && cd android && ./gradlew testDebugUnitTest

android-devices:
	. "$(HOME)/.config/android/env.sh" && adb devices -l

android-install: telemetry-config
	. "$(HOME)/.config/android/env.sh" && cd android && ./gradlew installDebug

