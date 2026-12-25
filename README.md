# nx2android-mobile

**Port Nintendo Switch games to Android directly from your phone.**

nx2android-mobile is an Android front end for [shirai91/nx2android](https://github.com/shirai91/nx2android). It brings the porting workflow onto the phone itself, so you do not need a PC or a separate Termux installation.

The app combines a lightweight Android shell with a WebView interface, a Linux environment running through proot, and an automatically updated payload containing the GUI and porter integration.

> **Important:** This is a game-porting tool, not a Switch emulator. A successful port does not guarantee that a game will run well, or at all, on every Android device. Compatibility depends on the game, its profile, Android device, GPU and driver.

## Download

Get the newest APK from **[Releases](https://github.com/mrcaddlr/nx2android-mobile/releases/tag/latest)**.

The latest release is an automated prerelease build. You can also find the APK as the `nx2android-apk` artifact in the repository's **Actions → build-apk** workflow.

Only install APKs from a source you trust. Android may ask you to allow installation from your browser or file manager.

## What it does

- Runs the Switch-to-Android porting workflow on an Android phone.
- Downloads and prepares the porter and its required tools.
- Uses upstream game profiles where available.
- Includes a small number of app-specific compatibility fixes.
- Checks for updated app payloads without requiring a new APK for every GUI or porter-integration change.
- Can install the generated APK and copy its game data to the correct Android location through wireless debugging.

The app does **not** include Switch game files, firmware, keys or copyrighted game content.

## Before you start

Make sure you have:

- An ARM64 Android phone with enough free storage.
- Your own legally obtained game dump and matching `prod.keys`.
- A reliable internet connection for the first setup and tool downloads.
- A GPU and driver compatible with the game's graphics requirements.

**GPU compatibility matters.** The current game notes identify Adreno and Xclipse GPUs as supporting the required BC-compressed textures. Mali GPUs, including those commonly found in MediaTek Dimensity devices, and PowerVR GPUs are not expected to work with games that require BC textures.

Plan for roughly **6 GB of free space**, plus additional room for the game and its working files. During a port, extracted game data and generated files can require substantially more space.

See [Supported games](docs/SUPPORTED_GAMES.md) for the current compatibility notes. A listed status is not a promise of performance on your particular phone.

## First-time setup

The first launch prepares the Linux environment and installs the initial tools. Keep the app open and connected to the internet while this runs.

1. Install and open the APK.
2. Let the first-run setup finish. The initial environment setup can take several minutes.
3. Open **Setup**.
4. Provide your own `prod.keys` file.
5. Tap **Download missing tools** and allow the downloads and installation checks to finish.
6. Open **Port**, choose the folder containing your game dump, and start the port.

The trimmed Android NDK and ready-made .NET tools are downloaded separately from the app's APK. The app checks and activates the tools it needs.

## Porting a game

1. Make sure the game dump, update and any required DLC match the version expected by its profile.
2. Select the game folder in the **Port** tab.
3. Start the port and keep the app running.
4. When the process completes, use **Install APK** to install the generated Android package.
5. Copy the generated game data to the location expected by the Android app.

Some games may need **Experimental** mode or an additional device-side step. Check the game's entry in [docs/SUPPORTED_GAMES.md](docs/SUPPORTED_GAMES.md) before attempting it.

### Copying game data

The generated APK and its data folder are separate. Installing the APK alone is not enough.

The easiest method is the app's **Copy data** button:

1. Enable **Wireless debugging** in Android Developer options.
2. Open the app's **Device** tab and pair with the phone's wireless debugging service.
3. Connect the device.
4. Use **Copy data**.

Android restricts normal apps from writing to another app's `Android/data` directory. The app uses the connected debugging session to perform the copy.

If you need to copy the data manually, see [docs/COPY_DATA.md](docs/COPY_DATA.md) for Shizuku, ADB and rooted-device methods.

## Android settings that may help

- **Android 14 and newer:** Enable Developer options → **Disable child process restrictions** if available. Android may otherwise terminate long-running porting processes.
- Set the app's battery usage to **Unrestricted** so Android is less likely to stop a long port.
- Keep the phone cool and avoid running other heavy tasks during a port.
- Do not force-stop the app or clear its data while a port is running.

The app targets an older Android API level for compatibility with executing programs from its app storage through proot. This is intentional and means it is not distributed through Google Play.

## Game compatibility

Compatibility is profile-based and varies by device. The project uses upstream profiles first and only adds app-specific changes where needed.

- **Playable** means the profile has been reported working on a particular tested setup. It does not guarantee the same result on another phone.
- **Boots** means the game starts, but full gameplay may not be working.
- **WIP** means work is still in progress.
- **Experimental** means the result is uncertain and may fail.

See the live project notes in **[Supported games](docs/SUPPORTED_GAMES.md)** for game versions, tested devices, requirements and app-specific additions.

## Updates and troubleshooting

The app checks this repository for an updated payload. The payload contains the Web GUI, porter integration scripts, setup scripts, profiles and a manifest of file hashes. Most changes to those files can be delivered without rebuilding the APK.

If an update is ready, the app asks you to restart to apply it. Downloads are checked against the manifest. If an update fails its checks or repeatedly fails during startup, the app falls back to its bundled payload.

If setup or porting fails:

1. Check that your game dump, update and keys are correct.
2. Check the free storage available on the phone.
3. Check the game's profile and GPU requirements.
4. Use the app's **Copy log** option.
5. Include the log, device model, Android version and game version when reporting the problem.

Please do not upload game dumps, title keys, `prod.keys` or other copyrighted or sensitive files to an issue.

## Known limitations

- Not every Switch game has a working Android profile.
- A profile tested on one device may behave differently on another device or driver.
- Some games need extra device-side shader work through ADB.
- Copying game data requires ADB, Shizuku or root access because of Android storage restrictions.
- First-run setup and tool downloads take time and require internet access.
- Some app-specific game support is experimental and has not been verified across multiple devices.

## For contributors and maintainers

### What lives in the APK and what updates separately

The Android shell, launcher, Java code, manifest, bundled proot build and Ubuntu root filesystem are part of the APK.

The remotely updated payload lives in:

`app/src/main/assets/nx2a/payload/`

It includes the Web GUI, patching and setup scripts, porter synchronization logic, profiles and `payload.json`.

### Updating the payload

After changing payload files, regenerate the manifest:

```bash
python3 tools/make_manifest.py --bump
```

Commit the changed files and push to `main`. The APK workflow validates the payload manifest and refuses to build if it is stale.

For changes to setup packages, use:

```bash
python3 tools/make_manifest.py --setup --bump
```

### GitHub Actions

The **build-apk** workflow:

- Validates the Python, shell and Web GUI scripts.
- Checks that the payload manifest matches the payload files.
- Builds the release APK.
- Uploads the APK as the `nx2android-apk` artifact.
- Publishes the latest APK to the `latest` prerelease.

The workflow also maintains the trimmed Android NDK and builds the porter's NativeAOT .NET tools. The .NET tools are refreshed on a schedule as well as on pushes.

For a stable signing identity across releases, configure these repository secrets:

- `KEYSTORE_B64`: base64-encoded keystore.
- `KEYSTORE_PASS`: keystore password.
- `KEYSTORE_ALIAS`: signing key alias.

Without a configured keystore, the workflow uses its fallback signing setup. Users may need to uninstall an APK signed with a different key before installing another build.

## Credits and upstream projects

This project builds on the work of:

- **[A2redweb/nx2android-android-port](https://github.com/A2redweb/nx2android-android-port)** — the Android porting app this fork is based on.
- **[shirai91/nx2android](https://github.com/shirai91/nx2android)** — the underlying Switch-to-Android porter and game profiles.

Credit for the underlying porter and its original game compatibility work belongs to its respective authors. This fork focuses on its Android app, integration, build pipeline and additional compatibility work.

---

**Use only game files and keys you are legally entitled to use.** This project does not distribute Nintendo Switch games, firmware, keys or other copyrighted game content.
