#!/usr/bin/env bash
set -euo pipefail

RAW_URL="https://raw.githubusercontent.com/manoj-9899/pocketcam/main/desktop/pocketcam_desktop.py"
BIN_DIR="${HOME}/.local/bin"
DATA_DIR="${HOME}/.local/share/pocketcam"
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

if [[ -n "$SCRIPT_DIR" && -f "$SCRIPT_DIR/pocketcam_desktop.py" ]]; then
    TARGET_SCRIPT="$SCRIPT_DIR/pocketcam_desktop.py"
else
    mkdir -p "$DATA_DIR"
    TARGET_SCRIPT="$DATA_DIR/pocketcam_desktop.py"
    echo "[+] Downloading PocketCam CLI from GitHub..."
    if command -v curl >/dev/null 2>&1; then
        curl -fsSL "$RAW_URL" -o "$TARGET_SCRIPT"
    elif command -v wget >/dev/null 2>&1; then
        wget -qO "$TARGET_SCRIPT" "$RAW_URL"
    else
        echo "[!] Neither curl nor wget is installed. Install one and re-run." >&2
        exit 1
    fi
fi

has_modinfo_v4l2() {
    local modinfo_bin=""
    modinfo_bin="$(command -v modinfo 2>/dev/null || true)"
    if [[ -z "$modinfo_bin" && -x /sbin/modinfo ]]; then
        modinfo_bin="/sbin/modinfo"
    fi
    [[ -n "$modinfo_bin" ]] && "$modinfo_bin" v4l2loopback >/dev/null 2>&1
}

install_system_deps() {
    local need_deps=0
    command -v python3 >/dev/null 2>&1 || need_deps=1
    command -v ffmpeg >/dev/null 2>&1 || need_deps=1
    command -v adb >/dev/null 2>&1 || need_deps=1
    has_modinfo_v4l2 || need_deps=1

    if [[ "$need_deps" -eq 0 ]]; then
        echo "[OK] System dependencies (python3, ffmpeg, v4l2loopback, adb) already present."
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
        $sudo_cmd apt-get install -y python3 ffmpeg v4l2loopback-dkms android-tools-adb
    elif [[ "$tokens" =~ (fedora|rhel|centos|rocky|almalinux) ]]; then
        echo "[+] Installing dependencies via dnf..."
        $sudo_cmd dnf install -y python3 ffmpeg v4l2loopback android-tools
    elif [[ "$tokens" =~ (arch|manjaro|endeavouros|cachyos|garuda) ]]; then
        echo "[+] Installing dependencies via pacman..."
        $sudo_cmd pacman -S --needed --noconfirm python ffmpeg v4l2loopback-dkms android-tools
    elif [[ "$tokens" =~ (opensuse|suse|sles) ]]; then
        echo "[+] Installing dependencies via zypper..."
        $sudo_cmd zypper install -y python3 ffmpeg v4l2loopback-kmp-default android-tools
    else
        echo "[WARN] Unrecognized Linux distribution (${os_id:-unknown})."
        echo "       Please install: python3, ffmpeg, v4l2loopback, and adb via your package manager."
    fi
}

install_system_deps

if ! command -v python3 >/dev/null 2>&1; then
    echo "[!] python3 is required but not found in PATH." >&2
    exit 1
fi

chmod +x "$TARGET_SCRIPT"
mkdir -p "$BIN_DIR"

cat > "$WRAPPER_PATH" <<EOF
#!/usr/bin/env bash
exec python3 "$TARGET_SCRIPT" "\$@"
EOF
chmod +x "$WRAPPER_PATH"

echo "[OK] Installed PocketCam CLI at: $WRAPPER_PATH"
echo "     Target script: $TARGET_SCRIPT"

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
echo "Try:"
echo "  pocketcam doctor        # Verify ffmpeg, v4l2loopback, adb, and ports"
echo "  pocketcam               # Start streaming server (auto USB + Wi-Fi)"
echo "  pocketcam --preview     # Start server + auto ffplay preview window"
echo "  pocketcam self-update   # Update PocketCam CLI from GitHub"
