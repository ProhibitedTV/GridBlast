# GridBlast

**Place blocks. Clear lines. Beat your best.**

GridBlast is a free, open-source block puzzle for **Android 8.0 and up**. It plays entirely offline: no ads, accounts, subscriptions, or tracking.

**[Try the Android alpha](docs/ALPHA_PLAYTEST.md)** · [Share playtest feedback](https://github.com/ProhibitedTV/GridBlast/issues/new?template=alpha-playtest.yml) · [Build from source](#build-from-source)

![GridBlast promotional banner](docs/brand/gridblast-feature-1024x500.png)

## See it in action

<p align="center">
  <img src="docs/screenshots/android-title-moto.png" width="185" alt="GridBlast title screen with colored block mosaic, Play Classic, How to Play, and Options" />
  <img src="docs/screenshots/android-phone.png" width="200" alt="GridBlast on a standard phone: an empty 8 by 8 board, score, and three shapes" />
  <img src="docs/screenshots/compact-phone.png" width="185" alt="GridBlast on a compact 320dp phone with the board and tray visible" />
  <img src="docs/screenshots/android-tablet.png" width="220" alt="GridBlast on a tablet-sized viewport" />
</p>

*The [title screen](https://github.com/ProhibitedTV/GridBlast/pull/88) was captured on an Android 15 emulator with a 1080×2400 Moto-sized display. The standard, compact, and tablet boards are [earlier emulator captures](https://github.com/ProhibitedTV/GridBlast/actions/runs/42258584585), not mockups or physical-device tests.*

## Try the Android alpha

The game is **not on Google Play yet**. To try the development build:

1. Sign in to GitHub and open [Android CI](https://github.com/ProhibitedTV/GridBlast/actions/workflows/android.yml).
2. Pick a successful run on **`main`**. Under **Artifacts**, download **GridBlast-debug**.
3. Extract `app-debug.apk`, open it on your Android device, and follow the [playtest guide](docs/ALPHA_PLAYTEST.md).

**Already playing?** Debug APKs aren't a reliable upgrade channel. A differently signed build may require an uninstall, which erases your local game. See [the update and save-preservation checklist](https://github.com/ProhibitedTV/GridBlast/issues/50) before replacing an install you want to keep.

## How to play

From the title screen, choose **Play Classic**, **Continue Classic** if you have a saved round, or **How to Play** to read the guide before starting. **New Classic Game** asks before replacing an existing round. Classic is the current game mode.

1. **Place a shape.** Drag it onto the 8×8 board, or tap a piece and then a highlighted cell. Teal marks legal anchors; gold marks moves that clear a line.
2. **Clear a row or column.** Each block placed earns 1 point. Each cell cleared earns 10 more. When a row and column cross, their shared cell counts once.
3. **Make room for the next tray.** Use all three pieces to get three more. A fresh tray includes at least one legal placement if any shape can fit. The round ends when none of your available pieces fit.

- **Hint → Place:** Preview a suggested move and its points. The hint prefers a move that keeps the round going. It never places a piece until you confirm.
- **Undo:** Take back the last successful move, even after game over. Your all-time best score is never reduced.
- **Pick up where you left off:** The current board, best score, and one-move Undo are saved on your device. Use **Options → Main Menu** during a round to return to the title without resetting it. The offline guide also stays available under **Options → How to Play**.

## Accessibility and privacy

**Play without dragging.** GridBlast supports tap placement and screen-reader controls. TalkBack describes shape dimensions and occupied cells row by row, announces scoring placements, and can use **Hint → Place** without navigating the whole board. Sound, vibration, and line-clear animations can be set independently. Sound starts off and respects the device's silent and media-volume settings. [Report TalkBack issues](https://github.com/ProhibitedTV/GridBlast/issues/5).

**Your game stays on your device.** The app has no internet permission. Game progress and settings are excluded from Android backup and transfer on supported versions. [Read the privacy policy](PRIVACY.md).

## Build from source

GridBlast is built with Kotlin and Jetpack Compose. Open the repo in Android Studio, or use **JDK 17**, Android SDK **37.0**, and Build Tools **36.0.0**. The pinned Gradle wrapper is included; initial dependency downloads require internet access.

```bash
git clone https://github.com/ProhibitedTV/GridBlast.git
cd GridBlast
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

On Windows, use `gradlew.bat` with the same tasks. The debug APK is at `app/build/outputs/apk/debug/app-debug.apk`. To run UI tests on a dedicated emulator, use `./gradlew :app:connectedDebugAndroidTest`.

If your SDK installs the platform as `android-37.0` and Gradle cannot find `android-37`, see the compatibility step in [Android CI](.github/workflows/android.yml).

| Working on | Start here |
| --- | --- |
| Rules, placement geometry, and save format | [Game engine](app/src/main/java/tv/prohibited/gridblast/game) |
| Board, gestures, and scoring previews | [Compose UI](app/src/main/java/tv/prohibited/gridblast/ui) |
| Regression tests | [JVM tests](app/src/test) and [Android UI tests](app/src/androidTest) |
| Compatibility or release readiness | [Device QA](docs/DEVICE_QA_PLAYBOOK.md), [emulator CI](https://github.com/ProhibitedTV/GridBlast/actions/workflows/android-emulator.yml), and [Google Play checklist](docs/GOOGLE_PLAY_RELEASE_CHECKLIST.md) |

## Help make it better

Play a few rounds, then [send feedback](https://github.com/ProhibitedTV/GridBlast/issues/new?template=alpha-playtest.yml). A useful report includes your device model, Android version, build or CI run, and what you did before the problem. Please leave personal information and device identifiers out of public issues.

Emulator CI checks several Android versions and screen sizes, enlarged text, and offline play. Physical-device touch and TalkBack testing, progress-safe signed upgrades, and final store assets are still release gates. See the [changelog](CHANGELOG.md) and [launch roadmap](docs/LAUNCH_AUDIENCE_PLAN.md).

## Signed builds for maintainers

<details>
<summary>Release keys, beta distribution, and upgrade testing</summary>

The workflow at `.github/workflows/android-release.yml` is triggered by a `v*` tag or a manual dispatch. It **fails closed** until you configure these four GitHub Actions secrets:

| Secret | Meaning |
| --- | --- |
| `GRIDBLAST_RELEASE_KEYSTORE_B64` | Base64-encoded Android release signing keystore |
| `GRIDBLAST_RELEASE_STORE_PASSWORD` | Keystore password |
| `GRIDBLAST_RELEASE_KEY_ALIAS` | Signing key alias |
| `GRIDBLAST_RELEASE_KEY_PASSWORD` | Signing key password |

Keep an encrypted backup of your release keystore and passwords; losing your original signing identity can prevent future update distribution. **Do not commit a keystore or secrets.** After secrets exist and hardware QA is complete, you can create a version tag or run the release workflow manually. Successful runs produce signed APK and AAB artifacts with their APK signature verified. A build artifact is not automatically a public Play Store listing or GitHub Release.

Normal PR CI also checks unsigned release bundle compilation, validates the committed wrapper, and rejects APKs with internet/network/advertising permissions.

### Owner-signed beta APKs and progress-safe upgrades

For testers who want to keep their game when installing newer betas, use the separate **manually dispatched [owner-signed beta workflow](.github/workflows/android-beta.yml)** (after the owner configures it). This is distinct from the Google Play upload/release signing identity. It is **not** enabled simply by creating the workflow file.

Configure five **GitHub Actions repository secrets** before the first beta build: `GRIDBLAST_BETA_KEYSTORE_B64`, `GRIDBLAST_BETA_STORE_PASSWORD`, `GRIDBLAST_BETA_KEY_ALIAS`, `GRIDBLAST_BETA_KEY_PASSWORD`, and `GRIDBLAST_BETA_CERT_SHA256` (the 64-digit SHA-256 signing certificate fingerprint; colon-separated format also works). Back up the original beta keystore in an encrypted, offline location. Generate and inspect this signing identity locally; **never paste keystores, certificates with private keys or passwords into GitHub issues, chat, code or artifacts**.

A maintainer selects **Actions → Android owner-signed beta APK → Run workflow → main**. The workflow refuses other branches and missing secrets, verifies the certificate fingerprint before uploading, checks privacy/permissions and assigns an increasing `versionCode` from its workflow run number (starting above 10000). It uploads **only an APK** for controlled beta sideload testing—not an AAB, Play production release, or unsigned artifact. Do not redistribute a *rerun of an older workflow execution* as if it were a newer upgrade; reruns reuse that original run's version code.

As an automated safety check, `android-upgrade.yml` builds two debug APK versions with a newly generated key held only within the same GitHub Actions runner. It installs A, plays and changes settings, then installs B **over A** and tests board, Undo, best score and preferences on Android 8 and Android 16 emulators. The temporary APKs and keystore are **never uploaded**. This proves a constrained debug-app update path when CI passes; owner-signed release upgrades still require separate real-phone acceptance.

Test a real device with **two consecutive** owner-signed beta artifacts: install A, play and note board/score/Undo, then `adb install -r app-release.apk` for B *without uninstalling or clearing storage*. Confirm the exact game and settings survive. Both artifacts **must** use the same beta signing certificate and B must have the higher version code. A preexisting CI `GridBlast-debug` install, a different beta key, or the eventual Google Play identity may be incompatible; Android does not silently migrate app-private saves across a signing-key change. Tell those testers that uninstalling erases progress. Until this owner-key flow and real-device upgrade are completed, [issue #50](https://github.com/ProhibitedTV/GridBlast/issues/50) remains open.

**Signing smoke tests:** `.github/workflows/android-signing-smoke.yml` creates a **new disposable test key for every CI run**, compiles and verifies signed APK/AAB outputs, then deletes the test key. Those artifacts are **never uploaded** because they are not usable as a Play production signing identity. This validates the release signing code path without exposing or requiring your real upload keystore. Actual Google Play publishing still requires the four owner-configured signing secrets and a separately verified signed release.

</details>

## License

[MIT](LICENSE). GridBlast is an independent game and is not affiliated with Block Blast or its publisher.
