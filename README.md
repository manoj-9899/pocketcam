# PocketCam — Native Android Application

PocketCam turns an Android smartphone into a high-performance webcam for Linux desktop computers (Ubuntu 22.04 / 24.04 LTS).

The application captures video footage directly from the device's camera hardware using the Android Camera2 API, applies hardware-level controls (resolution, target FPS, optical/digital zoom, continuous autofocus, tap-to-focus metering), persists user preferences locally, and exposes clean abstraction contracts for hardware video encoding (`MediaCodec`) and network transport (`WebRTC` / USB).

---

## 1. Architecture Overview

PocketCam follows a modular, feature-oriented MVVM (Model-View-ViewModel) architecture:

```text
com.example / com.pocketcam/
│
├── core/
│   ├── camera/
│   │   ├── CameraEngine.kt             # Camera2 lifecycle, session management & capture requests
│   │   ├── CameraCapabilities.kt       # Sensor characteristics, resolution & FPS discovery
│   │   └── AutoFitTextureView.kt       # True aspect ratio rendering with subtle letterboxing
│   │
│   ├── model/
│   │   └── CameraModels.kt             # LensFacing, CameraResolution, FpsRange, FocusMode, DeviceInfo
│   │
│   ├── streaming/                      # Abstractions for Milestone 2 streaming pipeline
│   │   ├── CameraFrameSource.kt        # Direct hardware surface feeding contract
│   │   ├── VideoEncoder.kt             # Hardware H.264/AVC MediaCodec contract
│   │   ├── StreamingTransport.kt       # WebRTC & USB ADB transport contracts
│   │   ├── DeviceDiscovery.kt          # mDNS / local companion discovery contract
│   │   └── ConnectionManager.kt        # Pipeline coordinator & milestone status
│   │
│   └── ui/theme/                       # Dark graphite, deep charcoal, electric cyan design tokens
│
├── feature/
│   ├── camera/
│   │   ├── CameraScreen.kt             # Full-bleed live viewfinder with floating translucent HUD
│   │   └── CameraViewModel.kt          # Camera session lifecycle & UI state management
│   │
│   ├── connection/
│   │   └── ConnectionScreen.kt         # Wi-Fi & USB connection tabs & desktop guide
│   │
│   ├── settings/
│   │   ├── SettingsScreen.kt           # Local preferences for default lens, resolution & FPS
│   │   └── SettingsViewModel.kt        # DataStore preference synchronization
│   │
│   └── about/
│       └── AboutScreen.kt              # Branding, version info, and zero-telemetry guarantee
│
├── data/
│   ├── model/PocketCamPreferences.kt   # Persistent user preferences model
│   └── preferences/SettingsRepository.kt # AndroidX DataStore Preferences repository
│
├── navigation/
│   └── PocketCamApp.kt                 # Jetpack Compose navigation scaffold & M3 bottom bar
│
└── MainActivity.kt                     # Edge-to-edge entry point & screen wake lock management
```

---

## 2. Implemented vs Deferred Functionality

### Implemented in Milestone 1:
- [x] **Camera2 Subsystem**: Direct `android.hardware.camera2` integration with dedicated background worker thread (`HandlerThread`).
- [x] **Hardware Capability Discovery**: Real-time extraction of supported resolutions, target AE FPS ranges, max digital/optical zoom, and AF modes from device `CameraCharacteristics`. No hardcoded dummy data.
- [x] **Lens Switching**: Seamless toggling between Rear and Front cameras with state preservation.
- [x] **True Aspect Ratio Viewfinder**: Custom `AutoFitTextureView` ensuring widescreen (16:9, 4:3) frames are rendered without distortion or stretching.
- [x] **Real-time Camera Controls**:
  - Resolution selector bottom sheet (e.g. 1080p, 720p, 480p).
  - Target FPS selector bottom sheet (e.g. 30 FPS, 60 FPS).
  - Zoom control via pinch-to-zoom and floating vertical slider overlay (1.0x to device max zoom).
  - Autofocus mode cycling (Continuous Video AF, Auto / Tap AF, Manual / Locked).
  - Tap-to-focus with animated electric cyan reticle and sensor metering rectangle calculations.
- [x] **Local Settings Persistence**: AndroidX DataStore Preferences storing default lens, resolution, frame rate, and display wake lock (`FLAG_KEEP_SCREEN_ON`).
- [x] **Truthful Connection UI**: Complete interface for Wi-Fi and USB connection modes, local IP display, and companion pairing guide without simulated devices.
- [x] **Streaming Abstractions**: Clean interface contracts for `CameraFrameSource`, `VideoEncoder` (`MediaCodec`), `StreamingTransport` (`WebRTC` / USB), and `DeviceDiscovery`.
- [x] **Test Suite**: Robolectric unit tests covering camera capability calculation, selection logic, DataStore settings persistence, and ViewModel state transitions.

### Deferred to Milestone 2:
- [ ] Hardware `MediaCodec` H.264/AVC surface encoder initialization.
- [ ] WebRTC peer connection and SDP signaling for Wi-Fi transmission.
- [ ] USB ADB TCP socket daemon client for wired zero-lag mode.
- [ ] Linux companion desktop application packaging (`pocketcam-desktop`).

---

## 3. Building and Installing the App

### Requirements:
- Android Studio Ladybug / Meerkat or command-line Gradle.
- Android SDK with API 36 / 35 (minimum supported: Android 7.0 / API 24).
- Java 17 or Java 21 JDK.

### Command-line Build:
To assemble the debug APK:
```bash
gradle :app:assembleDebug
```
The output APK will be located at:
`app/build/outputs/apk/debug/app-debug.apk`

### Running the Test Suite:
To execute the unit and Robolectric tests:
```bash
gradle :app:testDebugUnitTest
```

### Installing onto a Device or Emulator:
```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

---

## 4. Companion Ubuntu Desktop Setup (Preview Guide)

PocketCam is designed to feed video into standard Linux video loopback devices (`/dev/videoX`), making your Android phone appear as a standard UVC webcam in Zoom, Google Meet, OBS Studio, Discord, and Chromium.

### Installing the Linux Virtual Webcam Kernel Module:
```bash
sudo apt update
sudo apt install v4l2loopback-dkms
sudo modprobe v4l2loopback devices=1 video_nr=20 card_label="PocketCam" exclusive_caps=1
```

### USB Mode Port Forwarding (ADB Tunnel):
When running the companion daemon with USB cable:
```bash
adb forward tcp:8080 tcp:8080
```
