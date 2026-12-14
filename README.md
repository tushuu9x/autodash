# AutoDash
## Build
- Android Studio: open this folder (JDK 17, SDK 34), sync, then Build > Build APK(s).
- Or GitHub: upload these files (including .github) to a repo, open Actions > Build APK, download the `apk` artifact.
APK: app/build/outputs/apk/debug/app-debug.apk

## Install
Copy the APK to the phone, open it and allow "Install unknown apps". Or: adb install -r app-debug.apk

## Meta setup
1. Create an app at developers.facebook.com with Facebook Login and the permissions listed in MainActivity.
2. Set META_APP_ID and META_CLIENT_TOKEN in gradle.properties (or as GitHub repository variables).
3. Add the Android platform: package com.example.autodash, class com.example.autodash.MainActivity, and your key hash:
   keytool -exportcert -alias androiddebugkey -keystore ~/.android/debug.keystore -storepass android | openssl sha1 -binary | openssl base64
   GitHub builds use a new debug key each run, so use local builds for Meta login.
4. Link an Instagram Professional account to your Page. Public users need Meta App Review.

## Telegram
Create a bot with @BotFather. Message it, then read your chat id from https://api.telegram.org/bot<TOKEN>/getUpdates
(do this before saving the token in the app). Commands: /startauto /stop /pause /resume /status /logs

## Limits
- Posts go out only while the service runs; it does not restart after reboot, and battery saving can delay it.
- Text and single-image posts only (no video, reels or carousels).
- A post left at "publishing" after a crash is not retried, to avoid duplicates: check the account.
