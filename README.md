# Mishkat Android

Native Android WebView wrapper for the Mishkat website.

## Current app behavior

- App name: Mishkat
- Website: https://mishkaat.framer.website/
- Brand color: #6e2033
- WebView with JavaScript, DOM storage, multi-file chooser, back navigation, and saved page position
- White in-app splash overlay with the Mishkat logo; it leaves after the page, fonts, and visible images are ready
- Background audio notification appears only while audio or video is actively playing; no MediaSession or playback action buttons
- Rotating Quran verse, hadith, and dhikr reminders every three hours
- Prayer logging reminders at 10:30, 16:30, and 21:30
- Friday Al-Kahf reminder at 10:00
- Notification scheduling is restored after reboot, app replacement, date/time changes, and timezone changes
- Legacy alarm identifiers are cancelled during schedule migration before the current schedule is installed

## Build

GitHub Actions builds a debug APK on pushes to main. Download the artifact from the latest successful workflow run.
