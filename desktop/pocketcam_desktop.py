#!/usr/bin/env python3
"""
PocketCam Linux Companion Daemon

Receives hardware-encoded H.264 video frames from the PocketCam Android app over
Wi-Fi (TCP) or USB (ADB reverse tunnel) and feeds them into a v4l2loopback
virtual webcam device (/dev/video20) via FFmpeg.

Uses a persistent V4L2 writer process so switching resolution (720p <-> 1080p),
flipping cameras (Front <-> Rear), or reconnecting the phone never causes V4L2
buffer-size mismatches in Zoom, Google Meet, OBS, or ffplay.
"""

from __future__ import annotations

import argparse
import json
import os
import platform
import shutil
import signal
import socket
import struct
import subprocess
import sys
import tempfile
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path
from typing import Callable, IO, Optional

GITHUB_REPO = "manoj-9899/pocketcam"
RAW_DESKTOP_BASE_URL = f"https://raw.githubusercontent.com/{GITHUB_REPO}/main/desktop"
RAW_DESKTOP_SCRIPT_URL = f"{RAW_DESKTOP_BASE_URL}/pocketcam_desktop.py"
GITHUB_LATEST_RELEASE_API = f"https://api.github.com/repos/{GITHUB_REPO}/releases/latest"

DEFAULT_PORT = 8080
DISCOVERY_UDP_PORT = 8081
DISCOVERY_MAGIC_REQUEST = b"POCKETCAM_DISCOVER_V1"
DISCOVERY_MAGIC_PREFIX = "POCKETCAM_HOST_V1:"

FLAG_KEYFRAME = 0x01
FLAG_CODEC_CONFIG = 0x02
FLAG_METADATA = 0x10

MAX_FRAME_SIZE = 16 * 1024 * 1024
HEADER_FORMAT = ">IBq"
HEADER_SIZE = struct.calcsize(HEADER_FORMAT)


def parse_frame_header(header_bytes: bytes) -> tuple[int, int, int]:
    """Unpack 13-byte frame header -> (payload_length, flags, timestamp_us)."""
    if len(header_bytes) != HEADER_SIZE:
        raise ValueError(f"Expected {HEADER_SIZE}-byte header, got {len(header_bytes)}")
    length, flags, timestamp_us = struct.unpack(HEADER_FORMAT, header_bytes)
    if length > MAX_FRAME_SIZE:
        raise ValueError(f"Frame payload too large: {length} bytes")
    return length, flags, timestamp_us


def parse_output_size(raw: str) -> Optional[tuple[int, int]]:
    """Parse 'auto' or 'WxH' (e.g. '1280x720') into even (width, height)."""
    cleaned = raw.strip().lower()
    if cleaned == "auto":
        return None
    if "x" not in cleaned:
        raise argparse.ArgumentTypeError(f"Invalid size '{raw}'. Use 'auto' or 'WIDTHxHEIGHT' (e.g. 1280x720).")
    parts = cleaned.split("x", 1)
    try:
        w = int(parts[0])
        h = int(parts[1])
    except ValueError as exc:
        raise argparse.ArgumentTypeError(f"Invalid size '{raw}': {exc}") from exc
    if w < 64 or h < 64 or w % 2 != 0 or h % 2 != 0:
        raise argparse.ArgumentTypeError(f"Size '{raw}' must be even integers >= 64.")
    return (w, h)


def compute_post_rotation_size(width: int, height: int, rotation: int) -> tuple[int, int]:
    """Compute even canvas dimensions after applying 0/90/180/270 degree rotation."""
    w = max(2, width - (width % 2))
    h = max(2, height - (height % 2))
    if rotation in (90, 270):
        return (h, w)
    return (w, h)


def build_pairing_uri(host: str, port: int, hostname: str) -> str:
    """Build pocketcam://connect QR pairing URI for the mobile app."""
    query = urllib.parse.urlencode(
        {
            "host": host,
            "port": str(port),
            "name": hostname,
        }
    )
    return f"pocketcam://connect?{query}"


def build_discovery_response(hostname: str, port: int, os_info: str) -> bytes:
    payload = json.dumps(
        {"hostname": hostname, "port": port, "osInfo": os_info},
        separators=(",", ":"),
    )
    return f"{DISCOVERY_MAGIC_PREFIX}{payload}".encode("utf-8")


def build_decoder_command(
    out_width: int,
    out_height: int,
    rotate: int = 0,
    mirror: bool = False,
) -> list[str]:
    """Build H.264 -> fixed-size YUV420P rawvideo decoder command."""
    cmd = [
        "ffmpeg",
        "-hide_banner",
        "-loglevel",
        "warning",
        "-flags",
        "low_delay",
        "-probesize",
        "16384",
        "-analyzeduration",
        "0",
        "-f",
        "h264",
        "-i",
        "pipe:0",
    ]

    filters: list[str] = []
    if rotate == 90:
        filters.append("transpose=1")
    elif rotate == 180:
        filters.append("transpose=1,transpose=1")
    elif rotate == 270:
        filters.append("transpose=2")
    if mirror:
        filters.append("hflip")

    # Always normalize to locked V4L2 canvas dimensions so consumers never hit buffer-size mismatches
    filters.append(f"scale={out_width}:{out_height}:force_original_aspect_ratio=decrease")
    filters.append(f"pad={out_width}:{out_height}:(ow-iw)/2:(oh-ih)/2")
    filters.append("setsar=1")

    cmd.extend(["-vf", ",".join(filters)])
    cmd.extend(["-pix_fmt", "yuv420p", "-flush_packets", "1", "-f", "rawvideo", "pipe:1"])
    return cmd


def build_v4l2_writer_command(
    device: str,
    width: int,
    height: int,
    output_file: Optional[str] = None,
) -> list[str]:
    """Build persistent rawvideo YUV420P -> V4L2 loopback writer command."""
    cmd = [
        "ffmpeg",
        "-hide_banner",
        "-loglevel",
        "warning",
        "-f",
        "rawvideo",
        "-pix_fmt",
        "yuv420p",
        "-s",
        f"{width}x{height}",
        "-r",
        "30",
        "-i",
        "pipe:0",
    ]
    if output_file:
        cmd.extend(["-c:v", "copy", "-f", "rawvideo", "-y", output_file])
    else:
        cmd.extend(["-pix_fmt", "yuv420p", "-flush_packets", "1", "-f", "v4l2", device])
    return cmd


def get_local_ips() -> list[str]:
    ips: list[str] = []
    ip_bin = shutil.which("ip")
    if ip_bin:
        try:
            out = subprocess.check_output([ip_bin, "-4", "-o", "addr", "show", "scope", "global"], text=True)
            for line in out.splitlines():
                parts = line.split()
                if len(parts) >= 4:
                    iface = parts[1]
                    if iface.startswith(("docker", "br-", "veth", "virbr")):
                        continue
                    cidr = parts[3]
                    ip = cidr.split("/", 1)[0]
                    if ip and not ip.startswith("127.") and ip not in ips:
                        ips.append(ip)
        except (OSError, subprocess.CalledProcessError):
            pass
    try:
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as s:
            s.connect(("8.8.8.8", 80))
            ip = s.getsockname()[0]
            if ip and not ip.startswith("127.") and ip not in ips:
                ips.append(ip)
    except OSError:
        pass
    try:
        for info in socket.getaddrinfo(socket.gethostname(), None, socket.AF_INET):
            ip = info[4][0]
            if ip and not ip.startswith("127.") and ip not in ips:
                ips.append(ip)
    except OSError:
        pass
    return ips


def recv_exact(sock: socket.socket, size: int) -> Optional[bytes]:
    buf = bytearray()
    while len(buf) < size:
        chunk = sock.recv(size - len(buf))
        if not chunk:
            return None
        buf.extend(chunk)
    return bytes(buf)


def read_exact_stream(stream: IO[bytes], size: int) -> Optional[bytes]:
    buf = bytearray()
    while len(buf) < size:
        chunk = stream.read(size - len(buf))
        if not chunk:
            return None
        buf.extend(chunk)
    return bytes(buf)


def parse_adb_devices(output: str) -> tuple[list[str], list[tuple[str, str]]]:
    """Parse 'adb devices' output into (authorized_serials, [(serial, non_ready_state)])."""
    authorized: list[str] = []
    other: list[tuple[str, str]] = []
    for raw_line in output.splitlines()[1:]:
        line = raw_line.strip()
        if not line:
            continue
        parts = line.split()
        if len(parts) < 2:
            continue
        serial, state = parts[0], parts[1]
        if state == "device":
            if serial not in authorized:
                authorized.append(serial)
        else:
            other.append((serial, state))
    return authorized, other


def setup_adb_reverse(
    port: int,
    serial: Optional[str] = None,
    quiet: bool = False,
) -> tuple[bool, list[str]]:
    """Configure ADB reverse tunnel for authorized USB Android device(s)."""
    adb_bin = shutil.which("adb")
    if not adb_bin:
        if not quiet:
            print("[USB] 'adb' not found in PATH (Wi-Fi mode still active).")
        return False, []
    try:
        devices_out = subprocess.check_output(
            [adb_bin, "devices"],
            text=True,
            stderr=subprocess.STDOUT,
            timeout=5,
        )
    except (OSError, subprocess.SubprocessError) as exc:
        if not quiet:
            print(f"[USB] Could not query adb devices: {exc}", file=sys.stderr)
        return False, []

    authorized, other = parse_adb_devices(devices_out)
    preferred_serial = serial or os.environ.get("ANDROID_SERIAL")

    if preferred_serial:
        if preferred_serial not in authorized:
            if not quiet:
                print(
                    f"[USB] Requested ADB device '{preferred_serial}' is not ready.",
                    file=sys.stderr,
                )
            return False, []
        targets = [preferred_serial]
    else:
        targets = authorized

    if not targets:
        if not quiet:
            unauth = [s for s, st in other if st == "unauthorized"]
            if unauth:
                print(
                    f"[USB] Device {', '.join(unauth)} is unauthorized. Accept the USB debugging prompt on the phone.",
                    file=sys.stderr,
                )
        return False, []

    configured: list[str] = []
    for dev_serial in targets:
        try:
            subprocess.check_call(
                [adb_bin, "-s", dev_serial, "reverse", f"tcp:{port}", f"tcp:{port}"],
                stdout=subprocess.DEVNULL,
                stderr=subprocess.STDOUT,
                timeout=5,
            )
            configured.append(dev_serial)
        except (OSError, subprocess.SubprocessError) as exc:
            if not quiet:
                print(f"[USB] adb reverse failed for {dev_serial}: {exc}", file=sys.stderr)

    if configured and not quiet:
        joined = ", ".join(configured)
        print(f"[USB] ADB reverse active ({joined}): phone 127.0.0.1:{port} -> laptop 127.0.0.1:{port}")
    return bool(configured), configured


class UsbReverseWatcher(threading.Thread):
    """Watches for newly attached USB phones and enables adb reverse automatically."""

    def __init__(
        self,
        port: int,
        serial: Optional[str] = None,
        interval_sec: float = 2.5,
        on_devices_changed: Optional[Callable[[list[str]], None]] = None,
    ) -> None:
        super().__init__(daemon=True)
        self.port = port
        self.serial = serial
        self.interval_sec = interval_sec
        self.on_devices_changed = on_devices_changed
        self._stop_event = threading.Event()
        self._known_serials: set[str] = set()

    def run(self) -> None:
        _, initial = setup_adb_reverse(self.port, serial=self.serial, quiet=False)
        self._known_serials = set(initial)
        if self.on_devices_changed is not None:
            self.on_devices_changed(sorted(self._known_serials))

        while not self._stop_event.wait(self.interval_sec):
            adb_bin = shutil.which("adb")
            if not adb_bin:
                continue
            try:
                devices_out = subprocess.check_output(
                    [adb_bin, "devices"],
                    text=True,
                    stderr=subprocess.STDOUT,
                    timeout=5,
                )
            except (OSError, subprocess.SubprocessError):
                continue

            authorized, _ = parse_adb_devices(devices_out)
            preferred = self.serial or os.environ.get("ANDROID_SERIAL")
            current = {preferred} if (preferred and preferred in authorized) else (set(authorized) if not preferred else set())

            new_serials = current - self._known_serials
            if new_serials:
                _, active = setup_adb_reverse(self.port, serial=self.serial, quiet=False)
                self._known_serials = set(active)
                if self.on_devices_changed is not None:
                    self.on_devices_changed(sorted(self._known_serials))
            elif current != self._known_serials:
                self._known_serials = current
                if self.on_devices_changed is not None:
                    self.on_devices_changed(sorted(self._known_serials))

    def stop(self) -> None:
        self._stop_event.set()


def find_modinfo_binary() -> Optional[str]:
    return shutil.which("modinfo") or (
        "/sbin/modinfo" if os.path.exists("/sbin/modinfo") else None
    )


def detect_distro_install_command(os_release_text: Optional[str] = None) -> tuple[str, str]:
    """Return (distro_id, single install command for ffmpeg + v4l2loopback + adb)."""
    if os_release_text is None:
        try:
            os_release_text = Path("/etc/os-release").read_text(encoding="utf-8", errors="ignore")
        except OSError:
            os_release_text = ""

    kv: dict[str, str] = {}
    for line in os_release_text.splitlines():
        if "=" in line and not line.lstrip().startswith("#"):
            k, v = line.split("=", 1)
            kv[k.strip().lower()] = v.strip().strip('"').lower()

    tokens = f"{kv.get('id', '')} {kv.get('id_like', '')}".split()
    if any(t in ("ubuntu", "debian", "pop", "linuxmint", "elementary", "zorin") for t in tokens):
        return (
            kv.get("id", "debian"),
            "sudo apt-get update && sudo apt-get install -y ffmpeg v4l2loopback-dkms android-tools-adb python3-tk",
        )
    if any(t in ("fedora", "rhel", "centos", "rocky", "almalinux") for t in tokens):
        return (
            kv.get("id", "fedora"),
            "sudo dnf install -y ffmpeg v4l2loopback android-tools python3-tkinter",
        )
    if any(t in ("arch", "manjaro", "endeavouros", "cachyos", "garuda") for t in tokens):
        return (
            kv.get("id", "arch"),
            "sudo pacman -S --needed ffmpeg v4l2loopback-dkms android-tools tk",
        )
    if any(t in ("opensuse", "opensuse-tumbleweed", "opensuse-leap", "suse", "sles") for t in tokens):
        return (
            kv.get("id", "opensuse"),
            "sudo zypper install -y ffmpeg v4l2loopback-kmp-default android-tools python3-tk",
        )
    return (
        kv.get("id", "linux"),
        "Install ffmpeg, v4l2loopback, adb, and tkinter using your distro package manager.",
    )


def build_modprobe_command(video_nr: str) -> list[str]:
    return [
        "modprobe",
        "v4l2loopback",
        "devices=1",
        f"video_nr={video_nr}",
        "card_label=PocketCam",
        "exclusive_caps=1",
    ]


def ensure_v4l2_device(
    device: str,
    auto_modprobe: bool = True,
    no_modprobe: bool = False,
    use_pkexec: bool = False,
) -> bool:
    if os.path.exists(device):
        if os.access(device, os.W_OK):
            return True
        print(f"\n[!] Virtual webcam device {device} exists, but current user lacks write permission.", file=sys.stderr)
        print(f"    Fix permissions with: sudo chmod a+rw {device}", file=sys.stderr)
        print("    Or add your user to the video group: sudo usermod -aG video $USER", file=sys.stderr)
        return False

    video_nr = "20"
    if device.startswith("/dev/video"):
        suffix = device.removeprefix("/dev/video")
        if suffix.isdigit():
            video_nr = suffix
        else:
            print(f"[!] Device '{device}' does not exist and is not a numbered /dev/videoN path.", file=sys.stderr)
            return False

    modinfo_bin = find_modinfo_binary()
    if modinfo_bin:
        probe = subprocess.run(
            [modinfo_bin, "v4l2loopback"],
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
        )
        if probe.returncode != 0:
            _distro, install_cmd = detect_distro_install_command()
            print("\n[!] Kernel module 'v4l2loopback' is not installed on this system.", file=sys.stderr)
            print(f"    Install prerequisites via: {install_cmd}", file=sys.stderr)
            return False

    modprobe_cmd = build_modprobe_command(video_nr)

    pkexec_bin = shutil.which("pkexec") if use_pkexec else None
    sudo_bin = shutil.which("sudo")
    can_prompt = sys.stdin.isatty() and sudo_bin is not None
    has_nopasswd_sudo = False
    if sudo_bin is not None and not can_prompt and auto_modprobe and not pkexec_bin:
        has_nopasswd_sudo = (
            subprocess.run(
                [sudo_bin, "-n", "true"],
                stdout=subprocess.DEVNULL,
                stderr=subprocess.DEVNULL,
            ).returncode
            == 0
        )
    should_try_modprobe = (not no_modprobe) and (
        os.geteuid() == 0 or pkexec_bin is not None or can_prompt or (auto_modprobe and has_nopasswd_sudo)
    )

    if should_try_modprobe:
        if os.geteuid() == 0:
            cmd = modprobe_cmd
        elif pkexec_bin is not None:
            cmd = [pkexec_bin, *modprobe_cmd]
        else:
            cmd = ["sudo", *modprobe_cmd]
        print(f"[V4L2] Virtual webcam {device} not found; loading module via: {' '.join(cmd)}")
        try:
            subprocess.check_call(cmd)
            for _ in range(15):
                if os.path.exists(device):
                    break
                time.sleep(0.1)
            if os.path.exists(device):
                if os.access(device, os.W_OK):
                    return True
                print(f"[!] {device} was created, but lacks write permission (run: sudo chmod a+rw {device}).", file=sys.stderr)
                return False
        except (OSError, subprocess.CalledProcessError) as exc:
            print(f"[V4L2] Failed to load v4l2loopback: {exc}", file=sys.stderr)
            print(
                "[V4L2] Hint: If Secure Boot is enabled on this PC, enroll the DKMS/MOK key or disable Secure Boot in BIOS.",
                file=sys.stderr,
            )

    print(f"\n[!] Virtual webcam device {device} does not exist yet.", file=sys.stderr)
    print("    Run this command once on your Linux laptop to create it:", file=sys.stderr)
    print(
        f"    sudo modprobe v4l2loopback devices=1 video_nr={video_nr} card_label=\"PocketCam\" exclusive_caps=1\n",
        file=sys.stderr,
    )
    return False


def install_persistent_v4l2_config(device: str = "/dev/video20", use_pkexec: bool = True) -> tuple[bool, str]:
    """Persist v4l2loopback auto-load across reboots via /etc/modules-load.d and /etc/modprobe.d."""
    video_nr = device.removeprefix("/dev/video") if device.startswith("/dev/video") else "20"
    if not video_nr.isdigit():
        return False, f"Invalid video device path: {device}"

    script = (
        "mkdir -p /etc/modules-load.d /etc/modprobe.d && "
        "printf 'v4l2loopback\\n' > /etc/modules-load.d/pocketcam.conf && "
        f"printf 'options v4l2loopback devices=1 video_nr={video_nr} card_label=\"PocketCam\" exclusive_caps=1\\n' "
        "> /etc/modprobe.d/pocketcam.conf && "
        f"modprobe v4l2loopback devices=1 video_nr={video_nr} card_label=PocketCam exclusive_caps=1"
    )
    if os.geteuid() == 0:
        cmd = ["sh", "-c", script]
    elif use_pkexec and shutil.which("pkexec"):
        cmd = ["pkexec", "sh", "-c", script]
    elif shutil.which("sudo"):
        cmd = ["sudo", "sh", "-c", script]
    else:
        return False, "Neither pkexec nor sudo is available."

    proc = subprocess.run(cmd, text=True, capture_output=True)
    if proc.returncode == 0:
        return True, f"{device} is now configured to load automatically on startup."
    err = (proc.stderr or proc.stdout).strip() or f"Command exited with {proc.returncode}"
    return False, err


class UdpDiscoveryResponder(threading.Thread):
    def __init__(self, tcp_port: int, discovery_port: int = DISCOVERY_UDP_PORT) -> None:
        super().__init__(daemon=True)
        self.tcp_port = tcp_port
        self.discovery_port = discovery_port
        self._stop_event = threading.Event()
        self._sock: Optional[socket.socket] = None

    def run(self) -> None:
        hostname = socket.gethostname() or "linux-desktop"
        os_info = f"{platform.system()} ({platform.machine()})"
        response = build_discovery_response(hostname, self.tcp_port, os_info)

        try:
            sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
            sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
            sock.bind(("0.0.0.0", self.discovery_port))
            sock.settimeout(1.0)
            self._sock = sock
        except OSError as exc:
            print(f"[Discovery] UDP responder unavailable on port {self.discovery_port}: {exc}", file=sys.stderr)
            return

        while not self._stop_event.is_set():
            try:
                data, addr = sock.recvfrom(512)
            except socket.timeout:
                continue
            except OSError:
                break

            if data.strip() == DISCOVERY_MAGIC_REQUEST:
                try:
                    sock.sendto(response, addr)
                except OSError:
                    pass

    def stop(self) -> None:
        self._stop_event.set()
        if self._sock:
            try:
                self._sock.close()
            except OSError:
                pass


class AvahiAdvertiser:
    def __init__(self, port: int) -> None:
        self.port = port
        self._proc: Optional[subprocess.Popen[bytes]] = None

    def start(self) -> None:
        avahi_bin = shutil.which("avahi-publish-service")
        if not avahi_bin:
            return
        hostname = socket.gethostname() or "PocketCam"
        try:
            self._proc = subprocess.Popen(
                [avahi_bin, f"PocketCam ({hostname})", "_pocketcam._tcp", str(self.port)],
                stdout=subprocess.DEVNULL,
                stderr=subprocess.DEVNULL,
            )
        except OSError:
            self._proc = None

    def stop(self) -> None:
        if self._proc and self._proc.poll() is None:
            self._proc.terminate()
            try:
                self._proc.wait(timeout=2)
            except subprocess.TimeoutExpired:
                self._proc.kill()


class PreviewPlayer:
    """Manages an optional ffplay preview window attached once /dev/video* producer starts."""

    def __init__(self, device: str) -> None:
        self.device = device
        self._lock = threading.Lock()
        self._proc: Optional[subprocess.Popen[bytes]] = None
        self._timer: Optional[threading.Timer] = None
        self._closed = False

    def schedule_start(self, delay_sec: float = 0.4) -> None:
        with self._lock:
            if self._closed:
                return
            if self._proc is not None and self._proc.poll() is None:
                return
            if self._timer is not None:
                return
            timer = threading.Timer(delay_sec, self._launch)
            timer.daemon = True
            self._timer = timer
            timer.start()

    def _launch(self) -> None:
        with self._lock:
            self._timer = None
            if self._closed:
                return
            if self._proc is not None and self._proc.poll() is None:
                return
            ffplay_bin = shutil.which("ffplay")
            if not ffplay_bin:
                print("[Preview] 'ffplay' not found in PATH; skipping preview window.", file=sys.stderr)
                return
            cmd = [
                ffplay_bin,
                "-hide_banner",
                "-loglevel",
                "warning",
                "-fflags",
                "nobuffer",
                "-flags",
                "low_delay",
                "-window_title",
                f"PocketCam ({self.device})",
                "-f",
                "v4l2",
                self.device,
            ]
            try:
                self._proc = subprocess.Popen(
                    cmd,
                    stdin=subprocess.DEVNULL,
                    stdout=subprocess.DEVNULL,
                    stderr=sys.stderr,
                )
                print(f"[Preview] Opened ffplay window for {self.device}")
            except OSError as exc:
                print(f"[Preview] Failed to start ffplay: {exc}", file=sys.stderr)

    def close(self) -> None:
        with self._lock:
            self._closed = True
            if self._timer is not None:
                self._timer.cancel()
                self._timer = None
            proc = self._proc
            self._proc = None
        if proc is None:
            return
        if proc.poll() is None:
            proc.terminate()
            try:
                proc.wait(timeout=2)
            except subprocess.TimeoutExpired:
                proc.kill()


class PersistentV4l2Writer:
    """
    Holds a single open FFmpeg writer to /dev/video20 (or output file) at locked dimensions
    so upstream H.264 resolution/lens/rotation changes never break V4L2 consumers.
    """

    def __init__(
        self,
        device: str,
        fixed_size: Optional[tuple[int, int]] = None,
        output_file: Optional[str] = None,
        on_started: Optional[Callable[[tuple[int, int]], None]] = None,
    ) -> None:
        self.device = device
        self.fixed_size = fixed_size
        self.output_file = output_file
        self.on_started = on_started
        self.output_size: Optional[tuple[int, int]] = fixed_size
        self._lock = threading.Lock()
        self._proc: Optional[subprocess.Popen[bytes]] = None

    def ensure_started(self, suggested_size: tuple[int, int]) -> tuple[int, int]:
        started_now = False
        with self._lock:
            if self.output_size is None:
                self.output_size = suggested_size
            w, h = self.output_size
            if self._proc is None or self._proc.poll() is not None:
                cmd = build_v4l2_writer_command(
                    device=self.device,
                    width=w,
                    height=h,
                    output_file=self.output_file,
                )
                self._proc = subprocess.Popen(
                    cmd,
                    stdin=subprocess.PIPE,
                    stdout=subprocess.DEVNULL,
                    stderr=sys.stderr,
                )
                started_now = True
                print(f"[V4L2] Output canvas locked at {w}x{h} -> {self.output_file or self.device}")
        if started_now and self.on_started is not None:
            self.on_started((w, h))
        return (w, h)

    def write_frame(self, frame_bytes: bytes) -> bool:
        with self._lock:
            proc = self._proc
            if proc is None or proc.stdin is None or proc.poll() is not None:
                return False
            try:
                proc.stdin.write(frame_bytes)
                proc.stdin.flush()
                return True
            except OSError:
                return False

    def close(self) -> None:
        with self._lock:
            proc = self._proc
            self._proc = None
            if proc is None:
                return
            try:
                if proc.stdin:
                    proc.stdin.close()
            except OSError:
                pass
            try:
                proc.wait(timeout=3)
            except subprocess.TimeoutExpired:
                proc.kill()


class DecoderWorker:
    """Runs an H.264 -> raw YUV420P FFmpeg decoder and pumps complete frames to PersistentV4l2Writer."""

    def __init__(
        self,
        writer: PersistentV4l2Writer,
        out_width: int,
        out_height: int,
        rotate: int,
        mirror: bool,
    ) -> None:
        self.writer = writer
        self.out_width = out_width
        self.out_height = out_height
        self.frame_size = out_width * out_height * 3 // 2
        cmd = build_decoder_command(
            out_width=out_width,
            out_height=out_height,
            rotate=rotate,
            mirror=mirror,
        )
        self.proc = subprocess.Popen(
            cmd,
            stdin=subprocess.PIPE,
            stdout=subprocess.PIPE,
            stderr=sys.stderr,
        )
        self.frames_decoded = 0
        self._pump_thread = threading.Thread(target=self._pump_frames, daemon=True)
        self._pump_thread.start()

    def _pump_frames(self) -> None:
        stdout = self.proc.stdout
        if stdout is None:
            return
        while True:
            frame = read_exact_stream(stdout, self.frame_size)
            if frame is None:
                break
            if self.writer.write_frame(frame):
                self.frames_decoded += 1

    def feed(self, payload: bytes) -> bool:
        if self.proc.stdin is None or self.proc.poll() is not None:
            return False
        try:
            self.proc.stdin.write(payload)
            self.proc.stdin.flush()
            return True
        except OSError:
            return False

    def stop(self) -> None:
        try:
            if self.proc.stdin:
                self.proc.stdin.close()
        except OSError:
            pass
        self._pump_thread.join(timeout=3)
        try:
            if self.proc.stdout:
                self.proc.stdout.close()
        except OSError:
            pass
        try:
            self.proc.wait(timeout=3)
        except subprocess.TimeoutExpired:
            self.proc.kill()


class StreamSessionHandler:
    def __init__(
        self,
        writer: PersistentV4l2Writer,
        rotate_mode: str = "auto",
        mirror: bool = False,
        on_event: Optional[Callable[[dict[str, object]], None]] = None,
    ) -> None:
        self.writer = writer
        self.rotate_mode = rotate_mode
        self.mirror = mirror
        self.on_event = on_event
        self.active_rotation = 0 if rotate_mode == "auto" else int(rotate_mode)
        self.decoder: Optional[DecoderWorker] = None
        self.codec_config: Optional[bytes] = None
        self.current_dimensions: Optional[tuple[int, int]] = None
        self.device_name = "Android"
        self.fps = 30
        self.frames_received = 0
        self.frames_decoded = 0
        self.bytes_received = 0

    def _emit(self, payload: dict[str, object]) -> None:
        if self.on_event is not None:
            try:
                self.on_event(payload)
            except Exception:
                pass

    def _start_decoder(self) -> None:
        self._stop_decoder()
        dims = self.current_dimensions or (1280, 720)
        suggested = compute_post_rotation_size(dims[0], dims[1], self.active_rotation)
        out_w, out_h = self.writer.ensure_started(suggested)
        self.decoder = DecoderWorker(
            writer=self.writer,
            out_width=out_w,
            out_height=out_h,
            rotate=self.active_rotation,
            mirror=self.mirror,
        )
        if self.codec_config:
            self.decoder.feed(self.codec_config)

    def _stop_decoder(self) -> None:
        if self.decoder is None:
            return
        self.decoder.stop()
        self.frames_decoded += self.decoder.frames_decoded
        self.decoder = None

    def handle_client(self, conn: socket.socket, addr: tuple[str, int]) -> None:
        print(f"\n[+] Phone connected from {addr[0]}:{addr[1]}")
        conn.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
        self._emit({"state": "connected", "peer": f"{addr[0]}:{addr[1]}"})

        try:
            while True:
                header = recv_exact(conn, HEADER_SIZE)
                if header is None:
                    break
                length, flags, _ts = parse_frame_header(header)
                payload = recv_exact(conn, length) if length > 0 else b""
                if payload is None:
                    break

                self.bytes_received += HEADER_SIZE + length

                if flags & FLAG_METADATA:
                    try:
                        meta = json.loads(payload.decode("utf-8"))
                        width = int(meta.get("width", 1280))
                        height = int(meta.get("height", 720))
                        fps = int(meta.get("fps", 30))
                        meta_rot = int(meta.get("rotation", 0)) % 360
                        desired_rot = meta_rot if self.rotate_mode == "auto" else int(self.rotate_mode)
                        device_name = str(meta.get("device", "Android"))
                        self.device_name = device_name
                        self.fps = fps
                        print(f"[Stream] {device_name}: {width}x{height} @ {fps} FPS (rotate={desired_rot}°)")
                        dims = (width, height)
                        if (
                            (self.current_dimensions is not None and dims != self.current_dimensions)
                            or desired_rot != self.active_rotation
                        ):
                            if self.decoder is not None:
                                print("[Stream] Geometry changed, switching decoder smoothly...")
                                self.codec_config = None
                                self._stop_decoder()
                        self.current_dimensions = dims
                        self.active_rotation = desired_rot
                        self._emit(
                            {
                                "state": "streaming",
                                "device_name": device_name,
                                "width": width,
                                "height": height,
                                "fps": fps,
                                "rotation": desired_rot,
                                "packets": self.frames_received,
                                "mb": self.bytes_received / (1024 * 1024),
                            }
                        )
                    except (ValueError, UnicodeDecodeError) as exc:
                        print(f"[Stream] Ignoring malformed metadata: {exc}", file=sys.stderr)
                    continue

                if flags & FLAG_CODEC_CONFIG:
                    self.codec_config = payload

                if self.decoder is None or self.decoder.proc.poll() is not None:
                    self._start_decoder()

                if self.decoder and self.decoder.feed(payload):
                    self.frames_received += 1
                    if self.frames_received % 30 == 0:
                        w, h = self.current_dimensions or (1280, 720)
                        self._emit(
                            {
                                "state": "streaming",
                                "device_name": self.device_name,
                                "width": w,
                                "height": h,
                                "fps": self.fps,
                                "rotation": self.active_rotation,
                                "packets": self.frames_received,
                                "mb": self.bytes_received / (1024 * 1024),
                            }
                        )
                else:
                    print("[FFmpeg] Decoder closed unexpectedly; restarting on next keyframe.", file=sys.stderr)
                    self._stop_decoder()
        except (OSError, ValueError) as exc:
            print(f"[Stream] Session ended: {exc}")
        finally:
            self._stop_decoder()
            try:
                conn.close()
            except OSError:
                pass
            mb = self.bytes_received / (1024 * 1024)
            print(f"[-] Disconnected ({self.frames_received} packets, {self.frames_decoded} frames out, {mb:.2f} MB)")
            self._emit({"state": "waiting", "packets": self.frames_received, "mb": mb})


class PocketCamServer:
    """Reusable PocketCam daemon controller shared between CLI and Desktop GUI."""

    def __init__(
        self,
        port: int = DEFAULT_PORT,
        device: str = "/dev/video20",
        rotate_mode: str = "auto",
        mirror: bool = False,
        fixed_size: Optional[tuple[int, int]] = None,
        output_file: Optional[str] = None,
        enable_usb: bool = True,
        serial: Optional[str] = None,
        enable_preview: bool = False,
        on_event: Optional[Callable[[dict[str, object]], None]] = None,
    ) -> None:
        self.port = port
        self.device = device
        self.rotate_mode = rotate_mode
        self.mirror = mirror
        self.fixed_size = fixed_size
        self.output_file = output_file
        self.enable_usb = enable_usb
        self.serial = serial
        self.enable_preview = enable_preview
        self.on_event = on_event

        self._stop_requested = False
        self._server_sock: Optional[socket.socket] = None
        self._accept_thread: Optional[threading.Thread] = None
        self._writer: Optional[PersistentV4l2Writer] = None
        self._preview_player: Optional[PreviewPlayer] = None
        self._usb_watcher: Optional[UsbReverseWatcher] = None
        self._discovery_thread: Optional[UdpDiscoveryResponder] = None
        self._avahi: Optional[AvahiAdvertiser] = None
        self._active_conn: Optional[socket.socket] = None

    @property
    def is_running(self) -> bool:
        return self._accept_thread is not None and self._accept_thread.is_alive()

    def _emit(self, payload: dict[str, object]) -> None:
        if self.on_event is not None:
            try:
                self.on_event(payload)
            except Exception:
                pass

    def start(self, blocking: bool = False) -> tuple[bool, Optional[str]]:
        if self.is_running:
            return True, None

        server = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
        server.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        try:
            server.bind(("0.0.0.0", self.port))
            server.listen(2)
            server.settimeout(1.0)
        except OSError as exc:
            try:
                server.close()
            except OSError:
                pass
            return False, (
                f"Cannot listen on 0.0.0.0:{self.port} ({exc}). "
                "Stop any existing PocketCam instance or choose another port."
            )

        self._stop_requested = False
        self._server_sock = server
        if self.enable_preview and not self.output_file:
            self._preview_player = PreviewPlayer(device=self.device)
        self._writer = PersistentV4l2Writer(
            device=self.device,
            fixed_size=self.fixed_size,
            output_file=self.output_file,
            on_started=(lambda _size: self._preview_player.schedule_start()) if self._preview_player else None,
        )

        if self.enable_usb and not self.output_file:
            self._usb_watcher = UsbReverseWatcher(
                port=self.port,
                serial=self.serial,
                on_devices_changed=lambda devs: self._emit({"state": "usb", "usb_devices": devs}),
            )
            self._usb_watcher.start()

        self._discovery_thread = UdpDiscoveryResponder(tcp_port=self.port)
        self._discovery_thread.start()

        self._avahi = AvahiAdvertiser(port=self.port)
        self._avahi.start()

        ips = get_local_ips()
        self._emit({"state": "waiting", "ips": ips, "port": self.port})

        if blocking:
            self._accept_loop()
        else:
            self._accept_thread = threading.Thread(target=self._accept_loop, daemon=True)
            self._accept_thread.start()
        return True, None

    def _accept_loop(self) -> None:
        assert self._server_sock is not None
        assert self._writer is not None
        try:
            while not self._stop_requested:
                try:
                    conn, addr = self._server_sock.accept()
                except socket.timeout:
                    continue
                except OSError:
                    break
                self._active_conn = conn
                handler = StreamSessionHandler(
                    writer=self._writer,
                    rotate_mode=self.rotate_mode,
                    mirror=self.mirror,
                    on_event=self.on_event,
                )
                handler.handle_client(conn, addr)
                self._active_conn = None
        finally:
            self._cleanup()

    def open_preview(self) -> None:
        if self.output_file:
            return
        if self._preview_player is None:
            self._preview_player = PreviewPlayer(device=self.device)
        else:
            self._preview_player._closed = False
        if self._writer is not None and self._writer.output_size is not None:
            self._preview_player.schedule_start(delay_sec=0.1)

    def stop(self) -> None:
        self._stop_requested = True
        if self._active_conn is not None:
            try:
                self._active_conn.shutdown(socket.SHUT_RDWR)
            except OSError:
                pass
            try:
                self._active_conn.close()
            except OSError:
                pass
        if self._server_sock is not None:
            try:
                self._server_sock.close()
            except OSError:
                pass
        if self._accept_thread is not None and self._accept_thread.is_alive():
            self._accept_thread.join(timeout=3)
        self._cleanup()

    def _cleanup(self) -> None:
        if self._preview_player is not None:
            self._preview_player.close()
            self._preview_player = None
        if self._usb_watcher is not None:
            self._usb_watcher.stop()
            self._usb_watcher = None
        if self._writer is not None:
            self._writer.close()
            self._writer = None
        if self._discovery_thread is not None:
            self._discovery_thread.stop()
            self._discovery_thread = None
        if self._avahi is not None:
            self._avahi.stop()
            self._avahi = None
        if self._server_sock is not None:
            try:
                self._server_sock.close()
            except OSError:
                pass
            self._server_sock = None
        self._emit({"state": "stopped"})


def check_port_available(host: str, port: int, sock_type: int) -> tuple[bool, Optional[str]]:
    test_sock = socket.socket(socket.AF_INET, sock_type)
    try:
        test_sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        test_sock.bind((host, port))
        return True, None
    except OSError as exc:
        return False, str(exc)
    finally:
        try:
            test_sock.close()
        except OSError:
            pass


def run_doctor(port: int, device: str, serial: Optional[str] = None) -> int:
    print("=== PocketCam System Diagnostics ===")
    blockers = 0

    py_ver = platform.python_version()
    print(f"[OK]   Python        : {py_ver}")

    ffmpeg_path = shutil.which("ffmpeg")
    _distro, install_cmd = detect_distro_install_command()
    if ffmpeg_path:
        print(f"[OK]   ffmpeg        : {ffmpeg_path}")
    else:
        print(f"[FAIL] ffmpeg        : missing ({install_cmd})")
        blockers += 1

    ffplay_path = shutil.which("ffplay")
    if ffplay_path:
        print(f"[OK]   ffplay        : {ffplay_path} (--preview ready)")
    else:
        print("[WARN] ffplay        : missing (optional; install ffmpeg for --preview)")

    modinfo_bin = find_modinfo_binary()
    module_installed = True
    if modinfo_bin:
        module_installed = (
            subprocess.run(
                [modinfo_bin, "v4l2loopback"],
                stdout=subprocess.DEVNULL,
                stderr=subprocess.DEVNULL,
            ).returncode
            == 0
        )

    if not module_installed:
        print(f"[FAIL] v4l2loopback  : kernel module not installed ({install_cmd})")
        blockers += 1
    elif os.path.exists(device):
        if os.access(device, os.W_OK):
            print(f"[OK]   Webcam device : {device} exists and is writable")
        else:
            print(f"[FAIL] Webcam device : {device} exists but lacks write permission (sudo chmod a+rw {device})")
            blockers += 1
    else:
        video_nr = device.removeprefix("/dev/video") if device.startswith("/dev/video") else "20"
        print(
            f"[WARN] Webcam device : {device} not loaded yet (running 'pocketcam' will load it, or run: "
            f"sudo modprobe v4l2loopback devices=1 video_nr={video_nr} card_label=\"PocketCam\" exclusive_caps=1)"
        )

    adb_bin = shutil.which("adb")
    if adb_bin:
        try:
            out = subprocess.check_output([adb_bin, "devices"], text=True, stderr=subprocess.STDOUT, timeout=5)
            auth, other = parse_adb_devices(out)
            if auth:
                print(f"[OK]   ADB USB       : ready device(s): {', '.join(auth)}")
                if serial and serial not in auth:
                    print(f"[WARN] ADB USB       : requested serial '{serial}' not attached")
            elif other:
                desc = ", ".join(f"{s} ({st})" for s, st in other)
                print(f"[WARN] ADB USB       : attached but not ready: {desc}")
            else:
                print("[WARN] ADB USB       : no phone detected over USB (Wi-Fi mode works fine)")
        except (OSError, subprocess.SubprocessError) as exc:
            print(f"[WARN] ADB USB       : adb check failed ({exc})")
    else:
        print("[WARN] ADB USB       : 'adb' not installed (Wi-Fi mode works; USB needs android-tools-adb)")

    tcp_ok, tcp_err = check_port_available("0.0.0.0", port, socket.SOCK_STREAM)
    if tcp_ok:
        print(f"[OK]   TCP port      : {port} available")
    else:
        print(f"[FAIL] TCP port      : {port} unavailable ({tcp_err})")
        blockers += 1

    udp_ok, udp_err = check_port_available("0.0.0.0", DISCOVERY_UDP_PORT, socket.SOCK_DGRAM)
    if udp_ok:
        print(f"[OK]   UDP discovery : {DISCOVERY_UDP_PORT} available")
    else:
        print(f"[WARN] UDP discovery : {DISCOVERY_UDP_PORT} busy ({udp_err}); manual IP & USB still work")

    ips = get_local_ips()
    print(f"[INFO] Wi-Fi IPs     : {', '.join(ips) if ips else 'none detected'}")

    if blockers == 0:
        print("\nResult: READY. Run 'pocketcam' or 'pocketcam --preview' to start.")
        return 0
    print(f"\nResult: {blockers} blocking issue(s) found above.")
    return 1


def run_self_update(url: str = RAW_DESKTOP_SCRIPT_URL) -> int:
    target = Path(__file__).resolve()
    target_dir = target.parent
    print(f"[Update] Fetching latest PocketCam CLI from {url}...")
    req = urllib.request.Request(url, headers={"User-Agent": "PocketCam-CLI"})
    try:
        with urllib.request.urlopen(req, timeout=20) as resp:
            content = resp.read().decode("utf-8")
    except (OSError, urllib.error.URLError, UnicodeDecodeError) as exc:
        print(f"[!] Failed to download update: {exc}", file=sys.stderr)
        return 1

    if "PocketCam Linux Companion" not in content or "def main(" not in content:
        print("[!] Downloaded file did not look like a valid PocketCam CLI script; aborting.", file=sys.stderr)
        return 1

    try:
        compile(content, str(target), "exec")
    except SyntaxError as exc:
        print(f"[!] Downloaded script failed syntax verification: {exc}", file=sys.stderr)
        return 1

    tmp_path = target.with_suffix(".py.tmp")
    tmp_path.write_text(content, encoding="utf-8")
    os.chmod(tmp_path, 0o755)
    os.replace(tmp_path, target)
    print(f"[OK] Updated {target}")

    base_url = url.rsplit("/", 1)[0]
    for helper_name, must_compile in (
        ("qr_pure.py", True),
        ("pocketcam_gui.py", True),
        ("pocketcam.svg", False),
    ):
        helper_url = f"{base_url}/{helper_name}"
        helper_dest = target_dir / helper_name
        try:
            h_req = urllib.request.Request(helper_url, headers={"User-Agent": "PocketCam-CLI"})
            with urllib.request.urlopen(h_req, timeout=15) as h_resp:
                helper_content = h_resp.read().decode("utf-8")
            if must_compile:
                compile(helper_content, str(helper_dest), "exec")
            helper_tmp = helper_dest.with_suffix(helper_dest.suffix + ".tmp")
            helper_tmp.write_text(helper_content, encoding="utf-8")
            os.replace(helper_tmp, helper_dest)
            print(f"[OK] Updated {helper_dest}")
        except (OSError, urllib.error.URLError, SyntaxError, UnicodeDecodeError):
            pass

    return 0


def run_update_phone(apk_path: Optional[str] = None, serial: Optional[str] = None) -> int:
    adb_bin = shutil.which("adb")
    if not adb_bin:
        print("[!] 'adb' is required to push APK updates over USB.", file=sys.stderr)
        return 1

    try:
        devices_out = subprocess.check_output([adb_bin, "devices"], text=True, stderr=subprocess.STDOUT, timeout=5)
    except (OSError, subprocess.SubprocessError) as exc:
        print(f"[!] Failed to query adb devices: {exc}", file=sys.stderr)
        return 1

    authorized, other = parse_adb_devices(devices_out)
    target_serial = serial or os.environ.get("ANDROID_SERIAL") or (authorized[0] if len(authorized) == 1 else None)
    if target_serial is None:
        if len(authorized) > 1:
            print(f"[!] Multiple phones attached ({', '.join(authorized)}). Pass --serial <id>.", file=sys.stderr)
        elif other:
            print(f"[!] Phone not ready: {', '.join(f'{s} ({st})' for s, st in other)}", file=sys.stderr)
        else:
            print("[!] No Android phone connected over USB. Plug in USB with USB Debugging enabled.", file=sys.stderr)
        return 1

    temp_dir: Optional[tempfile.TemporaryDirectory[str]] = None
    try:
        install_file: Path
        if apk_path:
            install_file = Path(apk_path).expanduser().resolve()
            if not install_file.is_file():
                print(f"[!] APK not found: {install_file}", file=sys.stderr)
                return 1
        else:
            print(f"[Update] Checking latest release from github.com/{GITHUB_REPO}...")
            tag: Optional[str] = None
            apk_name: Optional[str] = None
            apk_url: Optional[str] = None

            req = urllib.request.Request(
                GITHUB_LATEST_RELEASE_API,
                headers={"Accept": "application/vnd.github+json", "User-Agent": "PocketCam-CLI"},
            )
            try:
                with urllib.request.urlopen(req, timeout=20) as resp:
                    release = json.loads(resp.read().decode("utf-8"))
                assets = release.get("assets", [])
                apk_asset = next((a for a in assets if str(a.get("name", "")).endswith(".apk")), None)
                if apk_asset and apk_asset.get("browser_download_url"):
                    tag = str(release.get("tag_name", "latest"))
                    apk_name = str(apk_asset["name"])
                    apk_url = str(apk_asset["browser_download_url"])
            except (OSError, urllib.error.URLError, ValueError):
                # Fall back to github.com/releases/latest web redirect (no API rate limit)
                class _NoRedirect(urllib.request.HTTPRedirectHandler):
                    def redirect_request(self, req, fp, code, msg, headers, newurl):  # type: ignore[override]
                        return None

                opener = urllib.request.build_opener(_NoRedirect)
                web_req = urllib.request.Request(
                    f"https://github.com/{GITHUB_REPO}/releases/latest",
                    headers={"User-Agent": "PocketCam-CLI"},
                )
                try:
                    opener.open(web_req, timeout=15)
                except urllib.error.HTTPError as redirect_exc:
                    location = redirect_exc.headers.get("Location", "")
                    if "/releases/tag/" in location:
                        tag = location.split("/releases/tag/", 1)[1].strip("/")
                except (OSError, urllib.error.URLError):
                    pass

                if tag:
                    apk_name = f"PocketCam-{tag}.apk"
                    apk_url = f"https://github.com/{GITHUB_REPO}/releases/download/{tag}/{apk_name}"

            if not tag or not apk_name or not apk_url:
                print("[!] Could not resolve latest APK from GitHub Releases.", file=sys.stderr)
                return 1

            print(f"[Update] Downloading {apk_name} ({tag})...")
            temp_dir = tempfile.TemporaryDirectory()
            install_file = Path(temp_dir.name) / apk_name
            dl_req = urllib.request.Request(apk_url, headers={"User-Agent": "PocketCam-CLI"})
            try:
                with urllib.request.urlopen(dl_req, timeout=60) as dl_resp:
                    install_file.write_bytes(dl_resp.read())
            except (OSError, urllib.error.URLError) as exc:
                print(f"[!] Failed to download APK: {exc}", file=sys.stderr)
                return 1

        print(f"[Update] Installing {install_file.name} onto {target_serial}...")
        proc = subprocess.run(
            [adb_bin, "-s", target_serial, "install", "-r", str(install_file)],
            text=True,
            capture_output=True,
        )
        if proc.returncode != 0:
            err = (proc.stderr or proc.stdout).strip()
            print(f"[!] adb install failed: {err}", file=sys.stderr)
            if "INSTALL_FAILED_UPDATE_INCOMPATIBLE" in err:
                print(
                    "[!] Signature mismatch (debug vs release keystore). Uninstall the old build once via:\n"
                    "    adb uninstall com.aistudio.pocketcam.kxmpzq",
                    file=sys.stderr,
                )
            return 1

        print("[OK] PocketCam Android app updated successfully.")
        return 0
    finally:
        if temp_dir is not None:
            temp_dir.cleanup()


def parse_args(argv: Optional[list[str]] = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        prog="pocketcam",
        description="PocketCam Linux Companion CLI (feeds Android H.264 stream into v4l2loopback)",
        epilog=(
            "Commands:\n"
            "  pocketcam               Start daemon (auto USB + Wi-Fi)\n"
            "  pocketcam --gui         Open PocketCam desktop window with QR pairing\n"
            "  pocketcam --preview     Start daemon and open ffplay preview\n"
            "  pocketcam doctor        Check ffmpeg, v4l2loopback, adb, and ports\n"
            "  pocketcam self-update   Update this Linux CLI from GitHub\n"
            "  pocketcam update-phone  Push latest GitHub APK release to USB phone"
        ),
        formatter_class=argparse.RawDescriptionHelpFormatter,
    )
    parser.add_argument(
        "command",
        nargs="?",
        choices=["run", "gui", "doctor", "self-update", "update-phone"],
        default="run",
        help="Optional command: 'run' (default), 'gui', 'doctor', 'self-update', or 'update-phone'",
    )
    parser.add_argument(
        "--gui",
        action="store_true",
        help="Launch the PocketCam graphical desktop app with QR code pairing",
    )
    parser.add_argument("--port", type=int, default=DEFAULT_PORT, help="TCP listen port (default: 8080)")
    parser.add_argument(
        "--device",
        default="/dev/video20",
        help="Target V4L2 loopback device (default: /dev/video20)",
    )
    parser.add_argument(
        "--usb",
        action="store_true",
        help="Enable ADB USB reverse tunnel (enabled by default; kept for compatibility)",
    )
    parser.add_argument(
        "--no-usb",
        action="store_true",
        help="Disable automatic ADB USB reverse setup and watcher",
    )
    parser.add_argument(
        "--serial",
        default=None,
        help="Optional ADB device serial when multiple Android phones are attached",
    )
    parser.add_argument(
        "--rotate",
        choices=["auto", "0", "90", "180", "270"],
        default="auto",
        help="Rotate incoming video in degrees or 'auto' from phone orientation (default: auto)",
    )
    parser.add_argument(
        "--size",
        type=parse_output_size,
        default=None,
        help="Fixed V4L2 output canvas size, e.g. 1280x720 or 720x1280 (default: auto from first stream)",
    )
    parser.add_argument("--mirror", action="store_true", help="Horizontally flip video")
    parser.add_argument(
        "--preview",
        action="store_true",
        help="Automatically open a low-latency ffplay preview window once streaming starts",
    )
    parser.add_argument(
        "--auto-modprobe",
        action="store_true",
        help="Automatically load v4l2loopback module via sudo if device is missing",
    )
    parser.add_argument(
        "--no-modprobe",
        action="store_true",
        help="Never attempt automatic 'sudo modprobe v4l2loopback'",
    )
    parser.add_argument(
        "--output-file",
        default=None,
        help="Optional output rawvideo file path instead of /dev/video* (useful for testing)",
    )
    parser.add_argument(
        "--apk",
        default=None,
        help="Local APK file path to install when running 'pocketcam update-phone'",
    )
    return parser.parse_args(argv)


def main(argv: Optional[list[str]] = None) -> int:
    args = parse_args(argv)

    if args.command == "gui" or args.gui:
        script_dir = str(Path(__file__).resolve().parent)
        if script_dir not in sys.path:
            sys.path.insert(0, script_dir)
        try:
            import pocketcam_gui
        except ImportError as exc:
            print(f"[!] Desktop GUI module missing ({exc}). Re-run install.sh to install pocketcam_gui.py.", file=sys.stderr)
            return 1
        return pocketcam_gui.launch_gui(port=args.port, device=args.device, serial=args.serial)

    if args.command == "doctor":
        return run_doctor(port=args.port, device=args.device, serial=args.serial)
    if args.command == "self-update":
        return run_self_update()
    if args.command == "update-phone":
        return run_update_phone(apk_path=args.apk, serial=args.serial)

    if not shutil.which("ffmpeg"):
        _distro, install_cmd = detect_distro_install_command()
        print(f"[!] ffmpeg is required but not installed. Install via: {install_cmd}", file=sys.stderr)
        return 1

    if args.preview and not args.output_file and not shutil.which("ffplay"):
        print("[!] --preview requested, but 'ffplay' was not found. Install via: sudo apt install ffmpeg", file=sys.stderr)

    if not args.output_file:
        if not ensure_v4l2_device(
            args.device,
            auto_modprobe=args.auto_modprobe,
            no_modprobe=args.no_modprobe,
        ):
            return 1

    ips = get_local_ips()
    def announce_ready(event: dict[str, object]) -> None:
        if event.get("state") == "waiting" and not hasattr(announce_ready, "printed"):
            setattr(announce_ready, "printed", True)
            print("=== PocketCam Linux Companion Ready ===")
            if args.output_file:
                print(f"Output target : {args.output_file}")
            else:
                print(f"Webcam device : {args.device}")
            print(f"Listening on  : 0.0.0.0:{args.port}")
            if ips:
                print(f"Wi-Fi connect : {', '.join(f'{ip}:{args.port}' for ip in ips)}")
            if not args.no_usb and not args.output_file:
                print(f"USB mode      : auto-watching adb devices (127.0.0.1:{args.port})")
            if args.preview and not args.output_file:
                print("Preview mode  : ffplay window opens automatically when stream starts")
            print("Waiting for PocketCam Android app to connect (Ctrl+C to quit)...")

    daemon = PocketCamServer(
        port=args.port,
        device=args.device,
        rotate_mode=args.rotate,
        mirror=args.mirror,
        fixed_size=args.size,
        output_file=args.output_file,
        enable_usb=not args.no_usb,
        serial=args.serial,
        enable_preview=args.preview,
        on_event=announce_ready,
    )

    def handle_signal(_sig: int, _frame: object) -> None:
        daemon.stop()

    signal.signal(signal.SIGINT, handle_signal)
    signal.signal(signal.SIGTERM, handle_signal)

    ok, err = daemon.start(blocking=True)
    if not ok:
        print(f"[!] {err}", file=sys.stderr)
        return 1

    print("\nPocketCam daemon stopped.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
