# sidemix

Per-app volume and an output switch, right under Android's volume bar. No root.

Press a volume key and a small button slides in with the bar. It opens a panel where you can:

- set the volume of each app on its own,
- move all sound between the phone and your headphones with one tap,
- give an app its own output, which is used whenever that app plays.

sidemix has no network permission, no ads and no tracking.

<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="45%" alt="The sidemix button under the HyperOS volume bar">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="45%" alt="The panel: a phone or earbuds switch, and a volume slider for Spotify">
</p>

## Setup

sidemix needs [Shizuku](https://shizuku.rikka.app/), which gives it the rights of Android's `shell` user. The app walks you through the steps:

1. **Shizuku**: start it and allow sidemix. Without root, Shizuku has to be started again after every restart of the phone.
2. **Accessibility service**: this shows the button. It is told only when a system window such as the volume bar opens or closes, and it reads neither your keys nor your screen.
3. **Battery**: remove the restriction for sidemix, or HyperOS freezes it and the button stops appearing.
4. **Autostart** (HyperOS only): turn it on for sidemix. HyperOS closes background apps when it needs memory, for example when a camera opens, and restarts only the ones that have this permission.

## Limits

- **One output at a time.** An app's output moves the sound of the whole phone while that app plays. If two playing apps have different outputs, the one that started last wins. When it stops, the sound goes back. Choosing the output for all sound also overrules the apps that are playing at that moment.
- **Written for HyperOS.** It is developed on a Xiaomi 17T with HyperOS 3 (Android 16). Android 13 or later should work, but the button's place is set for HyperOS and nothing else has been tested.
- **If Shizuku itself is killed**, for example when USB debugging is turned off, the service can die with it before it puts the sound back. Starting Shizuku again fixes that, and so does restarting the phone.
- **Calls, alarms and notifications are left alone.** Only media and game sound is moved.

## How it works

Shizuku starts one small process as `shell`. It calls Android's own audio service to set the preferred output device for media and the volume of each player. The process talks to the app over a pipe. When the app or Shizuku goes away the pipe closes, and the process puts every volume and the output back before it exits.

It is a plain process because Shizuku 13.6 cannot start user services on some HyperOS phones ([RikkaApps/Shizuku#2871](https://github.com/RikkaApps/Shizuku/issues/2871)).

## Build

With JDK 21 and the Android SDK (platform 36):

```
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

`debug.keystore` is a public test key, so that test builds install over each other. It never signs a release.

## Related work

- [splitaudio](https://github.com/monarchsofchaos004-gif/splitaudio) plays apps on different outputs at once, on phones that allow it.
- [VolumeManager](https://github.com/yume-chan/VolumeManager) sets per-app volume through Shizuku.

## License

See [LICENSE](LICENSE).
