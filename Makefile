PACKAGE = de.markusfisch.android.pielauncher

all: debug install start

debug:
	./gradlew assembleDebug

lint:
	./gradlew lintDebug

test:
	./gradlew testDebugUnitTest

infer: clean
	infer -- ./gradlew assembleDebug

release: lint test
	./gradlew assembleRelease

bundle: lint test
	./gradlew bundleRelease

install:
	adb $(TARGET) install -r app/build/outputs/apk/debug/*.apk

start:
	adb $(TARGET) shell 'am start -n \
		$(PACKAGE).debug/$(PACKAGE).activity.HomeActivity'

uninstall:
	adb $(TARGET) uninstall $(PACKAGE).debug

clear:
	adb shell pm clear $(PACKAGE).debug

meminfo:
	adb shell dumpsys meminfo $(PACKAGE).debug

avocado:
	avocado $(shell fgrep -rl '<vector' app/src/main/res)

clean:
	./gradlew clean
