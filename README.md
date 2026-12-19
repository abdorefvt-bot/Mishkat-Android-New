# Mishkat Android

Native Android wrapper for the Mishkat website.

- App name: Mishkat
- Website: https://mishkaatt.framer.website/
- Brand color: #6e2033
- WebView support: JavaScript, DOM storage, file chooser, back navigation
- App icon: adaptive icon with the burgundy background and Mishkat mark
- Launch screen: white background, logo, and "Powered by Abdulrahman Refaat"
- Playback: WebView audio/video event bridge, foreground media playback service, MediaSessionCompat notification controls
- Reminder engine: two-hour AlarmManager rotation, separate saved indexes for verses, hadiths, and adhkar; reschedules after reboot

## Notification data status

The ten hadith excerpts are stored exactly as supplied, including the intentionally incomplete second excerpt. Ten concise adhkar are included. The exact 41-verse list is not currently in the repository, so the reminder scheduler deliberately remains disabled until those 41 excerpts are restored. It will not send invented or substituted Quran text.

## Build

GitHub Actions builds a debug APK on every push to main. Download the artifact from the successful workflow run.
