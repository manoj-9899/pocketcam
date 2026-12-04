# PocketCam

**Open-source Android-to-Linux virtual webcam — fast, private, and ready to use.**

Turn any Android phone into a high-definition Linux webcam (`/dev/video20`) over **Wi-Fi (QR scan)** or **USB cable**. Video is encoded using your phone's hardware **H.264** encoder and streamed locally directly to your laptop — **no accounts, no cloud servers, and zero telemetry**.

[![Latest Release](https://img.shields.io/github/v/release/manoj-9899/pocketcam?label=Download%20APK&color=0C7377)](https://github.com/manoj-9899/pocketcam/releases/latest)
[![CI](https://github.com/manoj-9899/pocketcam/actions/workflows/ci.yml/badge.svg)](https://github.com/manoj-9899/pocketcam/actions/workflows/ci.yml)

---

## Download the Android App

- **Latest Release Page**: [**Download PocketCam APK (GitHub Releases)**](https://github.com/manoj-9899/pocketcam/releases/latest)
- **Direct APK Download (`v1.2.0`)**: [**`PocketCam-v1.2.0.apk`**](https://github.com/manoj-9899/pocketcam/releases/download/v1.2.0/PocketCam-v1.2.0.apk)

**How to install on Android:**
1. Tap the download link above on your phone and open the `.apk` file.
2. If asked, allow **Install unknown apps** for your browser (and tap **Install anyway** if Play Protect asks).
3. Future updates install directly inside the app via **Settings → Check for Updates**.

*(Prefer USB from Linux? Once the desktop tool is installed below, plug in your phone with USB Debugging enabled and run `pocketcam update-phone`.)*

---

## Quick Start (3 Easy Steps)

### Step 1 — Install on Any Linux Laptop (1 Command)
Works on **Ubuntu / Debian / Pop!\_OS / Mint, Fedora, Arch / Manjaro, and openSUSE**:

```bash
curl -fsSL https://raw.githubusercontent.com/manoj-9899/pocketcam/main/desktop/install.sh | bash
```

This installs `python3`, `tkinter`, `ffmpeg`, `v4l2loopback`, and `adb`, adds the **PocketCam** app to your Applications menu, and installs the `pocketcam` CLI.

### Step 2 — Open PocketCam on Your Laptop
- Press **Super** (Windows key), search **PocketCam**, and open **PocketCam Studio** *(or run `pocketcam --gui` in terminal)*.
- If `/dev/video20` is not loaded yet, click **Enable Camera & Start** (enter your system password once).
  > **Tip:** Click **Make `/dev/video20` Auto-Load on Boot** once inside the app so it starts without asking for a password after reboots.

### Step 3 — Connect Your Phone
Open **PocketCam** on your phone → go to the **Connect** tab:
- **Wi-Fi (Easiest — QR Scan):** Tap **Scan Laptop QR Code** and point your phone at the QR code on your laptop screen.
- **USB (Lowest latency):** Plug in your USB cable (with **USB Debugging** enabled) and tap **USB (ADB) → Connect via USB (127.0.0.1:8080)**.

Now open **Zoom, Google Meet, OBS Studio, Discord, or Chrome** and choose **`PocketCam`** as your camera.

---

## Key Features

- **Zero-Glitch Camera Switching**: Uses a persistent `v4l2loopback` writer (`PersistentV4l2Writer`) so switching lenses (`Rear ↔ Front`) or resolution (`1080p ↔ 720p`) mid-call won't crash your meeting or browser.
- **Hardware Performance**: Captures directly via Android **Camera2** into hardware **MediaCodec H.264/AVC** surfaces with low-latency TCP streaming.
- **QR Code Pairing**: Offline pure-Python QR generator on Linux + offline ZXing QR scanner on Android (`pocketcam://connect?...`).
- **Live Controls**: Switch Rear/Front lens, 1080p/720p/480p resolution, 60/30/24 FPS, tap-to-focus metering, continuous/auto/manual focus, and pinch/slider zoom.
- **Adaptive Design**: Follows your phone's **Dark Theme** and **Auto-Rotate** settings automatically (plus manual **System / Light / Dark** override in Settings).
- **100% Local & Open Source**: No external relays, analytics, or tracking. Everything stays on your device, local Wi-Fi, or USB cable.

---

## Keeping PocketCam Up to Date

| What to Update | How |
| :--- | :--- |
| **Android App (Over-the-Air)** | Open **Settings → APP UPDATES → Check for Updates** inside PocketCam |
| **Android App (USB from Laptop)** | Run `pocketcam update-phone` |
| **Linux Desktop App & CLI** | Run `pocketcam self-update` |

---

## For Open-Source Developers

PocketCam is clean, modular, and ready to hack on, fork, or integrate. Contributions, bug reports, and pull requests are welcome!

### Tech Stack
- **Android (`app/`)**: Kotlin, Jetpack Compose, Material 3, Camera2 API, `MediaCodec` (H.264), DataStore Preferences, NSD/UDP discovery, ZXing Core (offline QR), Robolectric + JUnit4.
- **Linux (`desktop/`)**: 100% Python standard library (`tkinter` GUI, pure-Python ISO 18004 QR generator `qr_pure.py`, `ffmpeg` / `v4l2loopback` bridge, `adb` USB watcher) + `unittest`.

### Project Structure

```text
pocketcam/
├── app/                                      # Native Android app (minSdk 24, targetSdk 36)
│   └── src/main/java/com/example/
│       ├── MainActivity.kt                   # Edge-to-edge host, theme & wake-lock controller
│       └── pocketcam/
│           ├── core/camera/                  # CameraEngine, CameraCapabilities, AutoFitTextureView
│           ├── core/streaming/               # HardwareVideoEncoder, TcpStreamingTransport, ConnectionManager, PocketCamQrPayload
│           ├── core/update/                  # GitHubAppUpdater (OTA release check, SHA-256 verify, FileProvider install)
│           ├── data/                         # PocketCamPreferences & DataStore SettingsRepository
│           └── feature/                      # CameraScreen, ConnectionScreen (+ QrScannerDialog), SettingsScreen, AboutScreen
├── desktop/                                  # Linux companion & GUI
│   ├── pocketcam_desktop.py                  # Core streaming server, USB watcher, CLI & V4L2 bridge
│   ├── pocketcam_gui.py                      # Tkinter desktop app ("PocketCam Studio")
│   ├── qr_pure.py                            # Zero-dependency pure-Python QR encoder (Versions 1-8)
│   ├── install.sh                            # Cross-distro Linux installer + .desktop launcher
│   └── test_pocketcam_desktop.py             # Python unit + FFmpeg pipeline tests
└── .github/workflows/
    ├── ci.yml                                # Runs Python + Android tests & builds debug APK on push/PR
    └── release.yml                           # Auto-versions, signs, and publishes GitHub Releases on v* tags
```

### Build & Run Tests Locally

#### Prerequisites
- **Linux tests**: Python 3.9+ and `ffmpeg`
- **Android build**: JDK 21, Android SDK (API 36), Gradle 9.3.1

```bash
# Clone the repository
git clone https://github.com/manoj-9899/pocketcam.git
cd pocketcam

# Install local Linux CLI & GUI launcher
./desktop/install.sh

# Run Linux companion unit tests (18 tests)
cd desktop && python3 -m unittest -v test_pocketcam_desktop.py && cd ..

# Run Android unit & Robolectric tests (22 tests) and build debug APK
gradle :app:testDebugUnitTest :app:assembleDebug --no-daemon --no-configuration-cache
```

The assembled debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

### Publishing Your Own Fork / Release
1. Generate an Android upload keystore (`keytool -genkeypair -v -keystore release.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000`).
2. Add GitHub Actions secrets in **Settings → Secrets and variables → Actions**:
   - `ANDROID_KEYSTORE_BASE64` (`base64 -w0 release.jks`)
   - `STORE_PASSWORD`
   - `KEY_PASSWORD`
3. Push a version tag (`git tag v1.2.0 && git push origin v1.2.0`) — [release.yml](.github/workflows/release.yml) automatically calculates `versionCode` / `versionName`, runs all tests, signs the APK, and publishes the Release.

---

<details>
<summary>CLI Commands & Options Reference</summary>

| Command | Description |
| :--- | :--- |
| `pocketcam --gui` | Open **PocketCam Studio** desktop window with QR code pairing |
| `pocketcam` | Run in terminal (auto-loads `/dev/video20`, watches USB + Wi-Fi) |
| `pocketcam --preview` | Run in terminal and auto-open low-latency `ffplay` preview window |
| `pocketcam doctor` | Diagnose Python, `ffmpeg`, `ffplay`, `v4l2loopback`, `/dev/video20`, `adb`, and ports |
| `pocketcam self-update` | Update the Linux CLI & GUI directly from GitHub |
| `pocketcam update-phone` | Push the latest GitHub Release APK to a USB-connected phone via `adb` |

```bash
pocketcam --mirror                 # Flip image horizontally
pocketcam --rotate 90              # Lock rotation (auto|0|90|180|270)
pocketcam --size 1920x1080         # Lock V4L2 output dimensions
pocketcam --device /dev/video21    # Use custom V4L2 device
pocketcam --port 9000              # Use custom TCP port
pocketcam --no-usb                 # Wi-Fi only (skip adb reverse watcher)
pocketcam --serial <id>            # Choose specific phone when multiple USB devices are connected
```

</details>

<details>
<summary>Manual Distro Packages & Troubleshooting</summary>

| Distro | Package Install Command |
| :--- | :--- |
| **Ubuntu / Debian / Mint** | `sudo apt-get update && sudo apt-get install -y python3 python3-tk ffmpeg v4l2loopback-dkms android-tools-adb` |
| **Fedora / RHEL** | `sudo dnf install -y python3 python3-tkinter ffmpeg v4l2loopback android-tools` |
| **Arch / Manjaro** | `sudo pacman -S --needed python tk ffmpeg v4l2loopback-dkms android-tools` |
| **openSUSE** | `sudo zypper install -y python3 python3-tk ffmpeg v4l2loopback-kmp-default android-tools` |

- **Secure Boot blocks `v4l2loopback` (`Operation not permitted` / `Key was rejected`)**: Enroll your DKMS MOK key (`sudo mokutil --import /var/lib/dkms/mok.pub` and reboot) or disable Secure Boot in BIOS.
- **Permission denied on `/dev/video20`**: Run `sudo chmod a+rw /dev/video20`, or add yourself permanently to the `video` group (`sudo usermod -aG video $USER` then log out and back in).
- **USB shows `unauthorized`**: Unlock your phone and tap **Allow** on the *Allow USB debugging?* prompt.
- **Upgrading from a local debug build to a GitHub release build**: Uninstall the debug APK once (`adb uninstall com.aistudio.pocketcam.kxmpzq`), then install the GitHub release APK. Future GitHub releases update cleanly in-place.

</details>
