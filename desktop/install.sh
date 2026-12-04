#!/usr/bin/env bash
set -euo pipefail

RAW_BASE="https://raw.githubusercontent.com/manoj-9899/pocketcam/main/desktop"
BIN_DIR="${HOME}/.local/bin"
DATA_DIR="${HOME}/.local/share/pocketcam"
ICON_DIR="${HOME}/.local/share/icons/hicolor/scalable/apps"
APP_DIR="${HOME}/.local/share/applications"
WRAPPER_PATH="$BIN_DIR/pocketcam"

SKIP_DEPS=0
for arg in "$@"; do
    case "$arg" in
        --skip-deps) SKIP_DEPS=1 ;;
    esac
done

SCRIPT_DIR=""
if [[ -n "${BASH_SOURCE[0]:-}" && -f "${BASH_SOURCE[0]}" ]]; then
    SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
fi

download_file() {
    local url="$1"
    local dest="$2"
    if command -v curl >/dev/null 2>&1; then
        curl -fsSL "$url" -o "$dest"
    elif command -v wget >/dev/null 2>&1; then
        wget -qO "$dest" "$url"
    else
        echo "[!] Neither curl nor wget is installed. Install one and re-run." >&2
        exit 1
    fi
}

if [[ -n "$SCRIPT_DIR" && -f "$SCRIPT_DIR/pocketcam_desktop.py" && -f "$SCRIPT_DIR/pocketcam_gui.py" && -f "$SCRIPT_DIR/qr_pure.py" ]]; then
    TARGET_DIR="$SCRIPT_DIR"
else
    mkdir -p "$DATA_DIR"
    TARGET_DIR="$DATA_DIR"
    echo "[+] Downloading PocketCam desktop app from GitHub..."
    for f in pocketcam_desktop.py pocketcam_gui.py qr_pure.py pocketcam.svg; do
        download_file "$RAW_BASE/$f" "$TARGET_DIR/$f"
    done
fi

TARGET_SCRIPT="$TARGET_DIR/pocketcam_desktop.py"

has_modinfo_v4l2() {
    local modinfo_bin=""
    modinfo_bin="$(command -v modinfo 2>/dev/null || true)"
    if [[ -z "$modinfo_bin" && -x /sbin/modinfo ]]; then
        modinfo_bin="/sbin/modinfo"
    fi
    [[ -n "$modinfo_bin" ]] && "$modinfo_bin" v4l2loopback >/dev/null 2>&1
}

has_tkinter() {
    python3 -c "import tkinter" >/dev/null 2>&1
}

install_system_deps() {
    local need_deps=0
    command -v python3 >/dev/null 2>&1 || need_deps=1
    command -v ffmpeg >/dev/null 2>&1 || need_deps=1
    command -v adb >/dev/null 2>&1 || need_deps=1
    has_modinfo_v4l2 || need_deps=1
    has_tkinter || need_deps=1

    if [[ "$need_deps" -eq 0 ]]; then
        echo "[OK] System dependencies (python3, tkinter, ffmpeg, v4l2loopback, adb) already present."
        return 0
    fi

    if [[ "$SKIP_DEPS" -eq 1 ]]; then
        echo "[WARN] Skipping system dependency installation (--skip-deps)."
        return 0
    fi

    local os_id=""
    local os_like=""
    if [[ -f /etc/os-release ]]; then
        # shellcheck disable=SC1091
        source /etc/os-release
        os_id="${ID:-}"
        os_like="${ID_LIKE:-}"
    fi
    local tokens=" ${os_id,,} ${os_like,,} "

    local sudo_cmd=""
    if [[ "$(id -u)" -ne 0 ]] && command -v sudo >/dev/null 2>&1; then
        sudo_cmd="sudo"
    fi

    if [[ "$tokens" =~ (ubuntu|debian|pop|linuxmint|elementary|zorin) ]]; then
        echo "[+] Installing dependencies via apt..."
        $sudo_cmd apt-get update
        $sudo_cmd apt-get install -y python3 python3-tk ffmpeg v4l2loopback-dkms android-tools-adb
    elif [[ "$tokens" =~ (fedora|rhel|centos|rocky|almalinux) ]]; then
        echo "[+] Installing dependencies via dnf..."
        $sudo_cmd dnf install -y python3 python3-tkinter ffmpeg v4l2loopback android-tools
    elif [[ "$tokens" =~ (arch|manjaro|endeavouros|cachyos|garuda) ]]; then
        echo "[+] Installing dependencies via pacman..."
        $sudo_cmd pacman -S --needed --noconfirm python tk ffmpeg v4l2loopback-dkms android-tools
    elif [[ "$tokens" =~ (opensuse|suse|sles) ]]; then
        echo "[+] Installing dependencies via zypper..."
        $sudo_cmd zypper install -y python3 python3-tk ffmpeg v4l2loopback-kmp-default android-tools
    else
        echo "[WARN] Unrecognized Linux distribution (${os_id:-unknown})."
        echo "       Please install: python3, tkinter, ffmpeg, v4l2loopback, and adb via your package manager."
    fi
}

install_system_deps

if ! command -v python3 >/dev/null 2>&1; then
    echo "[!] python3 is required but not found in PATH." >&2
    exit 1
fi

chmod +x "$TARGET_SCRIPT"
[[ -f "$TARGET_DIR/pocketcam_gui.py" ]] && chmod +x "$TARGET_DIR/pocketcam_gui.py"
mkdir -p "$BIN_DIR" "$ICON_DIR" "$APP_DIR"

cat > "$WRAPPER_PATH" <<EOF
#!/usr/bin/env bash
exec python3 "$TARGET_SCRIPT" "\$@"
EOF
chmod +x "$WRAPPER_PATH"

if [[ -f "$TARGET_DIR/pocketcam.svg" ]]; then
    cp "$TARGET_DIR/pocketcam.svg" "$ICON_DIR/pocketcam.svg"
fi

cat > "$APP_DIR/pocketcam.desktop" <<EOF
[Desktop Entry]
Type=Application
Name=PocketCam
Comment=Turn your Android phone into a Linux webcam
Exec=$WRAPPER_PATH --gui
Icon=pocketcam
Terminal=false
Categories=Video;AudioVideo;Utility;
StartupNotify=true
EOF

if command -v update-desktop-database >/dev/null 2>&1; then
    update-desktop-database "$APP_DIR" >/dev/null 2>&1 || true
fi

echo "[OK] Installed PocketCam CLI at: $WRAPPER_PATH"
echo "[OK] Installed Desktop App shortcut at: $APP_DIR/pocketcam.desktop"

case ":$PATH:" in
    *":$BIN_DIR:"*)
        echo "[OK] $BIN_DIR is already in your PATH."
        ;;
    *)
        echo "[WARN] $BIN_DIR is not currently in your PATH."
        echo "       Run: echo 'export PATH=\"\$HOME/.local/bin:\$PATH\"' >> ~/.bashrc && source ~/.bashrc"
        ;;
esac

echo ""
echo "Ready! You can now:"
echo "  1. Open 'PocketCam' directly from your Ubuntu/Linux Applications menu (shows QR code!)"
echo "  2. Or run in terminal: pocketcam --gui | pocketcam | pocketcam --preview | pocketcam doctor"
