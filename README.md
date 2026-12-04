# PocketCam

Turn your Android smartphone into a low-latency, high-definition Linux webcam (`/dev/video20`) over **USB** or **Wi-Fi** — completely local, with zero cloud servers or telemetry.

PocketCam captures hardware video via Android **Camera2**, encodes hardware **H.264/AVC** frames with **MediaCodec**, and feeds a persistent **V4L2** (`v4l2loopback`) virtual webcam on Linux so apps like **Zoom, Google Meet, OBS Studio, Discord, and Chromium** never drop frames even when you switch lenses (`Rear ↔ Front`) or change resolution (`1080p ↔ 720p`).

---

## Quick Start

### 1. Install on Any Linux Machine (Single Command)

Run this in your terminal on **Ubuntu / Debian / Pop!\_OS, Fedora, Arch / Manjaro, or openSUSE**:

```bash
curl -fsSL https://raw.githubusercontent.com/manoj-9899/pocketcam/main/desktop/install.sh | bash
```

What this does automatically:
- Detects your Linux distro and installs `python3`, `tkinter`, `ffmpeg`, `v4l2loopback`, and `adb`.
- Installs the **PocketCam** app icon into your Linux Applications menu **and** the `pocketcam` CLI into `~/.local/bin/pocketcam`.

Verify everything is ready:

```bash
pocketcam doctor
```

<details>
<summary>Already cloned the repo? Install from local files</summary>

```bash
./desktop/install.sh
```

Or install system packages manually if you prefer:
| Distro | Command |
| :--- | :--- |
| **Ubuntu / Debian / Mint** | `sudo apt-get update && sudo apt-get install -y python3 ffmpeg v4l2loopback-dkms android-tools-adb` |
| **Fedora / RHEL** | `sudo dnf install -y python3 ffmpeg v4l2loopback android-tools` |
| **Arch / Manjaro** | `sudo pacman -S --needed python ffmpeg v4l2loopback-dkms android-tools` |
| **openSUSE** | `sudo zypper install -y python3 ffmpeg v4l2loopback-kmp-default android-tools` |

</details>

### 2. Install the Android App

1. Download the latest `PocketCam-*.apk` from [**GitHub Releases**](https://github.com/manoj-9899/pocketcam/releases/latest) on your phone and tap to install.
   - *Or* if your phone is connected via USB with **USB Debugging** enabled, push the latest release directly from your laptop:
     ```bash
     pocketcam update-phone
     ```
2. Open **PocketCam** on your phone and grant **Camera** permission.

### 3. Start Streaming (No Terminal Required!)

1. Open **PocketCam** from your Linux Applications menu *(or run `pocketcam --gui` in terminal)*.
   - The **PocketCam Studio** window opens with a QR pairing code (and auto-detects USB if plugged in).
   - If `/dev/video20` isn't loaded yet, click **Enable Camera & Start** (or **Make `/dev/video20` Auto-Load on Boot** once so future launches start instantly without a password).
2. Connect from the **Connect** tab in the Android app:
   - **Wi-Fi (Easiest)**: Tap **Scan Laptop QR Code** and point your phone at the QR code on your laptop screen. *(Or tap your laptop under **Nearby Linux Computers**.)*
   - **USB (Lowest latency)**: Plug in your USB cable with **USB Debugging** enabled — PocketCam Studio sets up the tunnel automatically — then tap **USB (ADB) → Connect via USB (127.0.0.1:8080)**.

Select **`PocketCam`** as your camera in Zoom, Google Meet, OBS Studio, Discord, or Chromium.

---

## Linux Desktop App & CLI Reference

| Command | Description |
| :--- | :--- |
| `pocketcam --gui` | Open **PocketCam Studio** desktop window with QR pairing & live controls |
| `pocketcam` | Start terminal daemon (auto-loads `/dev/video20`, auto-watches USB ADB + Wi-Fi discovery) |
| `pocketcam --preview` | Start server and launch a low-latency `ffplay` window once streaming starts |
| `pocketcam doctor` | Check Python, `ffmpeg`, `ffplay`, `v4l2loopback`, `/dev/video20`, `adb`, and ports |
| `pocketcam self-update` | Update the `pocketcam` Linux CLI directly from GitHub |
| `pocketcam update-phone` | Download the latest GitHub APK release and push it to your USB phone via `adb` |

### Useful Options

```bash
pocketcam --mirror                 # Horizontally flip webcam image
pocketcam --rotate 90              # Force fixed rotation (auto|0|90|180|270)
pocketcam --size 1920x1080         # Lock V4L2 output canvas dimensions
pocketcam --device /dev/video21    # Use a custom V4L2 device number
pocketcam --port 9000              # Listen on a custom TCP port
pocketcam --no-usb                 # Wi-Fi only (skip adb reverse watcher)
pocketcam --serial <id>            # Target a specific phone when multiple USB devices are connected
```

---

## Updating PocketCam

- **Android App (Over-the-Air via GitHub Releases)**:
  1. Open **PocketCam** → **Settings** → **APP UPDATES**.
  2. Tap **Check for Updates**.
  3. If a newer version is available, tap **Download & Install** (downloads the APK, verifies SHA-256 checksum if provided, and opens Android's package installer).
- **Android App (From Laptop via USB)**:
  ```bash
  pocketcam update-phone
  ```
- **Linux CLI**:
  ```bash
  pocketcam self-update
  ```

---

## Features & Architecture

- **Hardware Camera2 + H.264 Pipeline**: Dual-surface Camera2 capture (`CameraEngine`) feeding hardware `MediaCodec` (`HardwareVideoEncoder`) over TCP (`TcpStreamingTransport`) and `PocketCamStreamService` foreground service with partial wake lock.
- **Zero-Glitch Persistent V4L2 Writer**: `desktop/pocketcam_desktop.py` decouples the H.264 decoder (`DecoderWorker`) from the `/dev/video20` writer (`PersistentV4l2Writer`), normalizing frames so browser/call apps never crash on mid-stream resolution or camera changes.
- **Adaptive Hardware Studio UI**:
  - Follows your phone's **Dark Theme** and **Auto-Rotate** settings out of the box (with manual **System / Light / Dark** override in **Settings**).
  - Real-time controls for lens switching (`Rear / Front`), resolution (`1080p` default), FPS (`30` default / `60` / `24`), tap-to-focus metering reticle, focus modes (`AF-C / AF-A / MF`), and pinch/slider zoom.

<details>
<summary>Project Structure</summary>

```text
pocketcam/
├── app/src/main/
│   ├── java/com/example/
│   │   ├── MainActivity.kt                         # Edge-to-edge host, theme & wake-lock controller
│   │   └── pocketcam/
│   │       ├── core/camera/                        # CameraEngine, CameraCapabilities, AutoFitTextureView
│   │       ├── core/streaming/                     # HardwareVideoEncoder, TcpStreamingTransport, ConnectionManager
│   │       ├── core/update/GitHubAppUpdater.kt     # GitHub Releases OTA checker, SHA-256 downloader & installer
│   │       ├── data/                               # PocketCamPreferences & DataStore SettingsRepository
│   │       ├── feature/                            # Camera, Connection, Settings, About Jetpack Compose screens
│   │       └── navigation/PocketCamApp.kt          # Adaptive bottom navigation & safe-drawing layout
│   └── res/                                        # Light/Dark launch themes & FileProvider paths
├── desktop/
│   ├── pocketcam_desktop.py                        # Zero-dependency Linux companion CLI & V4L2 bridge
│   ├── install.sh                                  # Cross-distro Linux single-command installer
│   └── test_pocketcam_desktop.py                   # Unit + FFmpeg pipeline tests
└── .github/workflows/
    ├── ci.yml                                      # Runs Python + Android tests on push/PR
    └── release.yml                                 # Builds & publishes APK + desktop script on v* tags
```

</details>

---

## Building From Source & Publishing Releases

### Prerequisites
- **Linux CLI tests**: Python 3.9+ and `ffmpeg`
- **Android build**: JDK 21, Android SDK (API 36), Gradle 9.3.1

### Run Tests & Build Locally

```bash
# 1. Linux companion unit tests
cd desktop && python3 -m unittest -v test_pocketcam_desktop.py

# 2. Android unit & Robolectric tests + Debug APK
gradle :app:testDebugUnitTest :app:assembleDebug --no-daemon --no-configuration-cache
```

Debug APK output: `app/build/outputs/apk/debug/app-debug.apk`.

### Publishing a GitHub Release (Automatic CI/CD)

1. Generate an Android upload keystore once (keep it safe, never commit it):
   ```bash
   keytool -genkeypair -v -keystore release.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000
   ```
2. Add these secrets in **GitHub → Settings → Secrets and variables → Actions**:
   - `ANDROID_KEYSTORE_BASE64`: output of `base64 -w0 release.jks`
   - `STORE_PASSWORD`: your keystore password
   - `KEY_PASSWORD`: your key password
3. Bump `versionCode` and `versionName` in `app/build.gradle.kts`, commit, and push a version tag:
   ```bash
   git tag v1.1.0
   git push origin v1.1.0
   ```
   GitHub Actions (`.github/workflows/release.yml`) automatically runs all tests, signs the release APK, and publishes the GitHub Release for `Settings → Check for Updates` and `pocketcam update-phone`.

---

## Troubleshooting

- **`modprobe: ERROR: could not insert 'v4l2loopback': Operation not permitted` / `Key was rejected`**:
  Secure Boot is enabled on your Linux machine and blocking unsigned DKMS kernel modules. Either enroll your MOK key (`sudo mokutil --import /var/lib/dkms/mok.pub` and reboot) or disable Secure Boot in UEFI/BIOS.
- **Permission denied on `/dev/video20`**:
  Run `sudo chmod a+rw /dev/video20`, or add your user permanently to the `video` group (`sudo usermod -aG video $USER` then log out and back in).
- **Avoid typing `sudo` for `/dev/video20` after every reboot**:
  ```bash
  echo v4l2loopback | sudo tee /etc/modules-load.d/pocketcam.conf
  echo 'options v4l2loopback devices=1 video_nr=20 card_label="PocketCam" exclusive_caps=1' | sudo tee /etc/modprobe.d/pocketcam.conf
  ```
- **USB mode says device is `unauthorized`**:
  Unlock your phone screen and tap **Allow** on the *Allow USB debugging?* prompt.
- **Installing a release APK fails with `App not installed as package appears to be invalid` / `INSTALL_FAILED_UPDATE_INCOMPATIBLE`**:
  You are switching between a debug-signed build and a release-signed build. Uninstall the previous build once (`adb uninstall com.aistudio.pocketcam.kxmpzq`), then install the release APK. Future release updates will install cleanly in-place.
