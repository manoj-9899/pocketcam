#!/usr/bin/env python3
"""
PocketCam Studio — Lightweight Tkinter Desktop App with QR Code Pairing.

Wraps pocketcam_desktop.PocketCamServer with zero third-party dependencies.
"""

from __future__ import annotations

import os
import queue
import shutil
import socket
import sys
import threading
import tkinter as tk
from pathlib import Path
from tkinter import messagebox, ttk
from typing import Optional

_THIS_DIR = str(Path(__file__).resolve().parent)
if _THIS_DIR not in sys.path:
    sys.path.insert(0, _THIS_DIR)

import pocketcam_desktop as core
import qr_pure

CANVAS_BG = "#F4F5F8"
CARD_BG = "#FFFFFF"
BORDER_COLOR = "#D8DDE6"
RECESSED_BG = "#ECEFF4"
INK_PRIMARY = "#111827"
INK_SECONDARY = "#525B6C"
ACCENT_TEAL = "#0C7377"
ACCENT_TEAL_DARK = "#095B5E"
EMERALD = "#059669"
SIGNAL_ORANGE = "#E04F16"
ERROR_RED = "#DC2626"


class PocketCamGuiApp:
    def __init__(
        self,
        root: tk.Tk,
        port: int = core.DEFAULT_PORT,
        device: str = "/dev/video20",
        serial: Optional[str] = None,
    ) -> None:
        self.root = root
        self.port = port
        self.device = device
        self.serial = serial
        self.events: "queue.Queue[dict[str, object]]" = queue.Queue()
        self.server: Optional[core.PocketCamServer] = None
        self.busy_setup = False

        self.ips = core.get_local_ips()
        self.hostname = socket.gethostname() or "Linux-PC"

        self.root.title("PocketCam Studio")
        self.root.configure(bg=CANVAS_BG)
        self.root.geometry("470x740")
        self.root.minsize(420, 660)
        self.root.protocol("WM_DELETE_WINDOW", self._on_close)

        self.selected_ip_var = tk.StringVar(value=self.ips[0] if self.ips else "127.0.0.1")
        self.rotate_var = tk.StringVar(value="auto")
        self.mirror_var = tk.BooleanVar(value=False)
        self.auto_preview_var = tk.BooleanVar(value=False)

        self._build_ui()
        self._render_qr_code()
        self.root.after(120, self._poll_events)
        self.root.after(200, self._auto_start_if_ready)

    def _build_ui(self) -> None:
        style = ttk.Style()
        try:
            style.theme_use("clam")
        except tk.TclError:
            pass

        outer = tk.Frame(self.root, bg=CANVAS_BG, padx=18, pady=16)
        outer.pack(fill=tk.BOTH, expand=True)

        # Header
        header = tk.Frame(outer, bg=CANVAS_BG)
        header.pack(fill=tk.X, pady=(0, 12))
        tk.Label(
            header,
            text="POCKETCAM STUDIO",
            font=("TkDefaultFont", 9, "bold"),
            fg=ACCENT_TEAL,
            bg=CANVAS_BG,
        ).pack(anchor="w")
        tk.Label(
            header,
            text="Virtual Webcam Bridge",
            font=("TkDefaultFont", 18, "bold"),
            fg=INK_PRIMARY,
            bg=CANVAS_BG,
        ).pack(anchor="w")

        # 1. Status & Action Card
        status_card = tk.Frame(
            outer,
            bg=CARD_BG,
            highlightbackground=BORDER_COLOR,
            highlightthickness=1,
            padx=16,
            pady=14,
        )
        status_card.pack(fill=tk.X, pady=(0, 12))

        top_row = tk.Frame(status_card, bg=CARD_BG)
        top_row.pack(fill=tk.X)

        self.status_dot = tk.Canvas(top_row, width=12, height=12, bg=CARD_BG, highlightthickness=0)
        self.status_dot.pack(side=tk.LEFT, padx=(0, 8), pady=3)
        self.dot_id = self.status_dot.create_oval(2, 2, 10, 10, fill=INK_SECONDARY, outline="")

        self.status_title = tk.Label(
            top_row,
            text="Checking virtual camera...",
            font=("TkDefaultFont", 12, "bold"),
            fg=INK_PRIMARY,
            bg=CARD_BG,
        )
        self.status_title.pack(side=tk.LEFT)

        self.usb_badge = tk.Label(
            top_row,
            text="USB: idle",
            font=("TkFixedFont", 9, "bold"),
            fg=INK_SECONDARY,
            bg=RECESSED_BG,
            padx=8,
            pady=3,
        )
        self.usb_badge.pack(side=tk.RIGHT)

        self.status_detail = tk.Label(
            status_card,
            text=f"Device: {self.device}  •  Port: {self.port}",
            font=("TkDefaultFont", 10),
            fg=INK_SECONDARY,
            bg=CARD_BG,
            justify="left",
            wraplength=400,
        )
        self.status_detail.pack(anchor="w", pady=(6, 12))

        btn_row = tk.Frame(status_card, bg=CARD_BG)
        btn_row.pack(fill=tk.X)

        self.toggle_btn = tk.Button(
            btn_row,
            text="Start Camera Server",
            font=("TkDefaultFont", 10, "bold"),
            bg=ACCENT_TEAL,
            fg="#FFFFFF",
            activebackground=ACCENT_TEAL_DARK,
            activeforeground="#FFFFFF",
            relief=tk.FLAT,
            padx=14,
            pady=8,
            cursor="hand2",
            command=self._on_toggle_server,
        )
        self.toggle_btn.pack(side=tk.LEFT, fill=tk.X, expand=True, padx=(0, 8))

        self.preview_btn = tk.Button(
            btn_row,
            text="Open Preview",
            font=("TkDefaultFont", 10, "bold"),
            bg=RECESSED_BG,
            fg=INK_PRIMARY,
            activebackground=BORDER_COLOR,
            relief=tk.FLAT,
            padx=12,
            pady=8,
            cursor="hand2",
            command=self._on_open_preview,
        )
        self.preview_btn.pack(side=tk.RIGHT)

        # 2. QR Code Pairing Card
        qr_card = tk.Frame(
            outer,
            bg=CARD_BG,
            highlightbackground=BORDER_COLOR,
            highlightthickness=1,
            padx=16,
            pady=14,
        )
        qr_card.pack(fill=tk.X, pady=(0, 12))

        qr_header = tk.Frame(qr_card, bg=CARD_BG)
        qr_header.pack(fill=tk.X)
        tk.Label(
            qr_header,
            text="WI-FI QR PAIRING",
            font=("TkFixedFont", 9, "bold"),
            fg=INK_SECONDARY,
            bg=CARD_BG,
        ).pack(side=tk.LEFT)

        if len(self.ips) > 1:
            ip_menu = ttk.Combobox(
                qr_header,
                textvariable=self.selected_ip_var,
                values=self.ips,
                state="readonly",
                width=16,
            )
            ip_menu.pack(side=tk.RIGHT)
            ip_menu.bind("<<ComboboxSelected>>", lambda _e: self._render_qr_code())
        else:
            tk.Button(
                qr_header,
                text="Refresh IP",
                font=("TkDefaultFont", 8),
                bg=RECESSED_BG,
                fg=INK_SECONDARY,
                relief=tk.FLAT,
                padx=8,
                pady=2,
                command=self._refresh_ips,
            ).pack(side=tk.RIGHT)

        tk.Label(
            qr_card,
            text="Open PocketCam on phone → Connect → Scan Laptop QR",
            font=("TkDefaultFont", 10),
            fg=INK_SECONDARY,
            bg=CARD_BG,
        ).pack(anchor="w", pady=(4, 10))

        self.qr_canvas = tk.Canvas(
            qr_card,
            width=220,
            height=220,
            bg="#FFFFFF",
            highlightbackground=BORDER_COLOR,
            highlightthickness=1,
        )
        self.qr_canvas.pack(pady=(0, 8))

        self.endpoint_label = tk.Label(
            qr_card,
            text="",
            font=("TkFixedFont", 10, "bold"),
            fg=ACCENT_TEAL,
            bg=RECESSED_BG,
            padx=10,
            pady=5,
        )
        self.endpoint_label.pack(fill=tk.X)

        # 3. Video & Setup Controls Card
        ctrl_card = tk.Frame(
            outer,
            bg=CARD_BG,
            highlightbackground=BORDER_COLOR,
            highlightthickness=1,
            padx=16,
            pady=12,
        )
        ctrl_card.pack(fill=tk.X)

        tk.Label(
            ctrl_card,
            text="STREAM & DEVICE OPTIONS",
            font=("TkFixedFont", 9, "bold"),
            fg=INK_SECONDARY,
            bg=CARD_BG,
        ).pack(anchor="w", pady=(0, 8))

        opt_row = tk.Frame(ctrl_card, bg=CARD_BG)
        opt_row.pack(fill=tk.X, pady=(0, 8))

        tk.Label(opt_row, text="Rotate:", font=("TkDefaultFont", 10), fg=INK_PRIMARY, bg=CARD_BG).pack(
            side=tk.LEFT, padx=(0, 6)
        )
        rot_box = ttk.Combobox(
            opt_row,
            textvariable=self.rotate_var,
            values=("auto", "0", "90", "180", "270"),
            state="readonly",
            width=7,
        )
        rot_box.pack(side=tk.LEFT, padx=(0, 14))
        rot_box.bind("<<ComboboxSelected>>", lambda _e: self._sync_live_options())

        tk.Checkbutton(
            opt_row,
            text="Mirror",
            variable=self.mirror_var,
            bg=CARD_BG,
            fg=INK_PRIMARY,
            selectcolor=CARD_BG,
            activebackground=CARD_BG,
            command=self._sync_live_options,
        ).pack(side=tk.LEFT, padx=(0, 12))

        tk.Checkbutton(
            opt_row,
            text="Auto Preview",
            variable=self.auto_preview_var,
            bg=CARD_BG,
            fg=INK_PRIMARY,
            selectcolor=CARD_BG,
            activebackground=CARD_BG,
            command=self._sync_live_options,
        ).pack(side=tk.LEFT)

        footer_row = tk.Frame(ctrl_card, bg=CARD_BG)
        footer_row.pack(fill=tk.X, pady=(4, 0))

        self.persist_btn = tk.Button(
            footer_row,
            text="Make /dev/video20 Auto-Load on Boot",
            font=("TkDefaultFont", 9),
            bg=RECESSED_BG,
            fg=INK_SECONDARY,
            relief=tk.FLAT,
            padx=10,
            pady=5,
            cursor="hand2",
            command=self._on_make_persistent,
        )
        self.persist_btn.pack(side=tk.LEFT)

    def _current_pairing_uri(self) -> str:
        ip = self.selected_ip_var.get().strip() or "127.0.0.1"
        return core.build_pairing_uri(host=ip, port=self.port, hostname=self.hostname)

    def _render_qr_code(self) -> None:
        ip = self.selected_ip_var.get().strip()
        uri = self._current_pairing_uri()
        self.qr_canvas.delete("all")

        if not self.ips:
            self.qr_canvas.create_text(
                110,
                110,
                text="No LAN Wi-Fi IP found.\nUse USB cable or\nconnect to Wi-Fi.",
                fill=INK_SECONDARY,
                justify="center",
            )
            self.endpoint_label.config(text="USB ready: 127.0.0.1:" + str(self.port))
            return

        matrix = qr_pure.encode_qr_matrix(uri)
        n = len(matrix)
        canvas_px = 220
        quiet = 4
        total_modules = n + quiet * 2
        cell = max(2, canvas_px // total_modules)
        offset = (canvas_px - cell * n) // 2

        for r, row in enumerate(matrix):
            for c, is_dark in enumerate(row):
                if is_dark:
                    x0 = offset + c * cell
                    y0 = offset + r * cell
                    self.qr_canvas.create_rectangle(x0, y0, x0 + cell, y0 + cell, fill=INK_PRIMARY, outline="")

        self.endpoint_label.config(text=f"Wi-Fi: {ip}:{self.port}   ({self.hostname})")

    def _refresh_ips(self) -> None:
        self.ips = core.get_local_ips()
        self.selected_ip_var.set(self.ips[0] if self.ips else "127.0.0.1")
        self._render_qr_code()

    def _set_status_visual(self, dot_color: str, title: str, detail: str) -> None:
        self.status_dot.itemconfig(self.dot_id, fill=dot_color)
        self.status_title.config(text=title)
        self.status_detail.config(text=detail)

    def _auto_start_if_ready(self) -> None:
        if not shutil.which("ffmpeg"):
            _d, cmd = core.detect_distro_install_command()
            self._set_status_visual(ERROR_RED, "ffmpeg missing", f"Install dependencies first:\n{cmd}")
            self.toggle_btn.config(state=tk.DISABLED)
            return

        if os.path.exists(self.device) and os.access(self.device, os.W_OK):
            self._start_server()
        else:
            self._set_status_visual(
                SIGNAL_ORANGE,
                "Virtual camera needs permission",
                f"Click 'Start Camera Server' to load {self.device} (asks for system password once).",
            )
            self.toggle_btn.config(text="Enable Camera & Start")

    def _on_toggle_server(self) -> None:
        if self.busy_setup:
            return
        if self.server is not None and self.server.is_running:
            self.server.stop()
            self.server = None
            self.toggle_btn.config(text="Start Camera Server", bg=ACCENT_TEAL)
            self._set_status_visual(INK_SECONDARY, "Server stopped", f"Device: {self.device}  •  Port: {self.port}")
        else:
            self._start_server()

    def _start_server(self) -> None:
        if self.busy_setup:
            return
        self.busy_setup = True
        self.toggle_btn.config(state=tk.DISABLED, text="Starting...")

        def worker() -> None:
            ok_dev = core.ensure_v4l2_device(self.device, auto_modprobe=True, no_modprobe=False, use_pkexec=True)
            if not ok_dev:
                self.events.put({"state": "setup_error", "message": f"Could not enable {self.device}."})
                return

            srv = core.PocketCamServer(
                port=self.port,
                device=self.device,
                rotate_mode=self.rotate_var.get(),
                mirror=self.mirror_var.get(),
                enable_usb=True,
                serial=self.serial,
                enable_preview=self.auto_preview_var.get(),
                on_event=lambda ev: self.events.put(ev),
            )
            ok_bind, err = srv.start(blocking=False)
            if not ok_bind:
                self.events.put({"state": "setup_error", "message": err or "Port bind failed"})
                return
            self.server = srv
            self.events.put({"state": "started"})

        threading.Thread(target=worker, daemon=True).start()

    def _sync_live_options(self) -> None:
        if self.server is not None:
            self.server.rotate_mode = self.rotate_var.get()
            self.server.mirror = self.mirror_var.get()
            self.server.enable_preview = self.auto_preview_var.get()

    def _on_open_preview(self) -> None:
        if not shutil.which("ffplay"):
            messagebox.showwarning("Preview unavailable", "ffplay is not installed (install ffmpeg).")
            return
        if self.server is None or not self.server.is_running:
            messagebox.showinfo("Start server first", "Start PocketCam first, then connect your phone.")
            return
        self.server.open_preview()

    def _on_make_persistent(self) -> None:
        if self.busy_setup:
            return
        self.persist_btn.config(state=tk.DISABLED, text="Configuring...")

        def worker() -> None:
            ok, msg = core.install_persistent_v4l2_config(self.device, use_pkexec=True)
            self.events.put({"state": "persist_done", "ok": ok, "message": msg})

        threading.Thread(target=worker, daemon=True).start()

    def _poll_events(self) -> None:
        try:
            while True:
                ev = self.events.get_nowait()
                self._handle_event(ev)
        except queue.Empty:
            pass
        self.root.after(150, self._poll_events)

    def _handle_event(self, ev: dict[str, object]) -> None:
        state = ev.get("state")
        if state == "started":
            self.busy_setup = False
            self.toggle_btn.config(state=tk.NORMAL, text="Stop Server", bg=ERROR_RED)
        elif state == "setup_error":
            self.busy_setup = False
            self.toggle_btn.config(state=tk.NORMAL, text="Enable Camera & Start", bg=ACCENT_TEAL)
            self._set_status_visual(ERROR_RED, "Setup needed", str(ev.get("message", "")))
        elif state == "waiting":
            self.busy_setup = False
            self.toggle_btn.config(state=tk.NORMAL, text="Stop Server", bg=ERROR_RED)
            self._set_status_visual(
                EMERALD,
                "Waiting for phone",
                f"Virtual webcam ready at {self.device} — scan QR below or plug in USB.",
            )
        elif state == "connected":
            self._set_status_visual(ACCENT_TEAL, "Phone connected", f"Peer {ev.get('peer', '')} negotiating stream...")
        elif state == "streaming":
            dev_name = ev.get("device_name", "Android")
            w = ev.get("width", 1920)
            h = ev.get("height", 1080)
            fps = ev.get("fps", 30)
            mb = float(ev.get("mb", 0.0))
            pkts = ev.get("packets", 0)
            self._set_status_visual(
                SIGNAL_ORANGE,
                f"LIVE • {dev_name}",
                f"{w}x{h} @ {fps} FPS  •  {pkts} packets ({mb:.1f} MB) → {self.device}",
            )
        elif state == "usb":
            devs = ev.get("usb_devices") or []
            if devs:
                self.usb_badge.config(text=f"USB: {', '.join(devs)}", fg=EMERALD)
            else:
                self.usb_badge.config(text="USB: idle", fg=INK_SECONDARY)
        elif state == "stopped":
            self.busy_setup = False
            self.toggle_btn.config(state=tk.NORMAL, text="Start Camera Server", bg=ACCENT_TEAL)
            self._set_status_visual(INK_SECONDARY, "Server stopped", f"Device: {self.device}  •  Port: {self.port}")
        elif state == "persist_done":
            self.persist_btn.config(state=tk.NORMAL, text="Make /dev/video20 Auto-Load on Boot")
            if ev.get("ok"):
                messagebox.showinfo("Auto-load Enabled", str(ev.get("message", "")))
            else:
                messagebox.showerror("Configuration Failed", str(ev.get("message", "")))

    def _on_close(self) -> None:
        if self.server is not None:
            self.server.stop()
            self.server = None
        self.root.destroy()


def launch_gui(
    port: int = core.DEFAULT_PORT,
    device: str = "/dev/video20",
    serial: Optional[str] = None,
) -> int:
    root = tk.Tk()
    PocketCamGuiApp(root, port=port, device=device, serial=serial)
    root.mainloop()
    return 0


if __name__ == "__main__":
    raise SystemExit(launch_gui())
