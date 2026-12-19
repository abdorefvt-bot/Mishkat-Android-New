# Mishkat Android

Native Android wrapper for the Mishkat website.

- App name: Mishkat
- Website: https://mishkaatt.framer.website/
- Brand color: #6e2033
- WebView: JavaScript, DOM storage, multi-file chooser, back navigation
- Adaptive launcher icon using the supplied Mishkat mark
- White splash screen with the supplied mark and "Powered by Abdulrahman Refaat"
- Foreground media playback service and MediaSession controls for WebView audio/video
- Two-hour reminders, aligned to even hours, rotating verses, adhkar and hadiths
- Independent persisted rotation indexes; the complete 41/10/10 text catalogue is included verbatim
- Reminder scheduling is restored after device reboot and app updates; exact-alarm access is requested on supported Android versions

## Build

GitHub Actions builds a debug APK on pushes to main. Download the artifact from the latest successful workflow run.
