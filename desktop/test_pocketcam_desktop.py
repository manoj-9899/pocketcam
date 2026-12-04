import io
import json
import os
import socket
import struct
import subprocess
import tempfile
import threading
import unittest
from contextlib import redirect_stderr, redirect_stdout
from pathlib import Path
from unittest.mock import patch

import qr_pure
from pocketcam_desktop import (
    DISCOVERY_MAGIC_PREFIX,
    FLAG_CODEC_CONFIG,
    FLAG_KEYFRAME,
    FLAG_METADATA,
    HEADER_FORMAT,
    PersistentV4l2Writer,
    PocketCamServer,
    PreviewPlayer,
    StreamSessionHandler,
    build_decoder_command,
    build_discovery_response,
    build_pairing_uri,
    build_v4l2_writer_command,
    compute_post_rotation_size,
    detect_distro_install_command,
    main,
    parse_adb_devices,
    parse_args,
    parse_frame_header,
    parse_output_size,
    run_doctor,
    run_self_update,
    run_update_phone,
    setup_adb_reverse,
)


def make_synthetic_h264(tmpdir: Path, name: str, width: int, height: int) -> bytes:
    path = tmpdir / name
    subprocess.check_call(
        [
            "ffmpeg",
            "-hide_banner",
            "-loglevel",
            "error",
            "-f",
            "lavfi",
            "-i",
            f"testsrc=size={width}x{height}:rate=10",
            "-t",
            "0.4",
            "-pix_fmt",
            "yuv420p",
            "-c:v",
            "libx264",
            "-tune",
            "zerolatency",
            "-f",
            "h264",
            str(path),
        ]
    )
    return path.read_bytes()


class PocketCamDesktopTest(unittest.TestCase):
    def test_parse_frame_header_valid(self) -> None:
        raw = struct.pack(HEADER_FORMAT, 1024, FLAG_KEYFRAME | FLAG_CODEC_CONFIG, 987654321)
        length, flags, ts = parse_frame_header(raw)
        self.assertEqual(length, 1024)
        self.assertEqual(flags, FLAG_KEYFRAME | FLAG_CODEC_CONFIG)
        self.assertEqual(ts, 987654321)

    def test_parse_frame_header_rejects_oversized_payload(self) -> None:
        raw = struct.pack(HEADER_FORMAT, 32 * 1024 * 1024, 0, 0)
        with self.assertRaises(ValueError):
            parse_frame_header(raw)

    def test_parse_output_size_and_rotation_geometry(self) -> None:
        self.assertIsNone(parse_output_size("auto"))
        self.assertEqual(parse_output_size("1280x720"), (1280, 720))
        self.assertEqual(compute_post_rotation_size(1280, 720, 0), (1280, 720))
        self.assertEqual(compute_post_rotation_size(1280, 720, 90), (720, 1280))
        self.assertEqual(compute_post_rotation_size(1280, 720, 270), (720, 1280))

    def test_build_discovery_response(self) -> None:
        resp = build_discovery_response("my-laptop", 8080, "Linux").decode("utf-8")
        self.assertTrue(resp.startswith(DISCOVERY_MAGIC_PREFIX))
        parsed = json.loads(resp.removeprefix(DISCOVERY_MAGIC_PREFIX))
        self.assertEqual(parsed["hostname"], "my-laptop")
        self.assertEqual(parsed["port"], 8080)
        self.assertEqual(parsed["osInfo"], "Linux")

    def test_build_decoder_and_writer_commands(self) -> None:
        dec = build_decoder_command(720, 1280, rotate=90, mirror=True)
        vf = dec[dec.index("-vf") + 1]
        self.assertIn("transpose=1,hflip", vf)
        self.assertIn("scale=720:1280", vf)
        self.assertIn("pad=720:1280", vf)

        wr = build_v4l2_writer_command("/dev/video20", 720, 1280)
        self.assertEqual(wr[-5:], ["-flush_packets", "1", "-f", "v4l2", "/dev/video20"])

    def test_stream_session_locks_canvas_across_resolution_and_rotation_changes(self) -> None:
        with tempfile.TemporaryDirectory() as tmpdir_str:
            tmpdir = Path(tmpdir_str)
            h264_720 = make_synthetic_h264(tmpdir, "s1.h264", 160, 120)
            h264_1080 = make_synthetic_h264(tmpdir, "s2.h264", 320, 180)
            out_yuv = tmpdir / "locked_output.yuv"

            writer = PersistentV4l2Writer(
                device="/dev/video20",
                fixed_size=None,
                output_file=str(out_yuv),
            )
            handler = StreamSessionHandler(writer=writer, rotate_mode="auto")

            server = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
            server.bind(("127.0.0.1", 0))
            server.listen(1)
            port = server.getsockname()[1]

            def serve_one() -> None:
                conn, addr = server.accept()
                handler.handle_client(conn, addr)

            thread = threading.Thread(target=serve_one, daemon=True)
            thread.start()

            with socket.create_connection(("127.0.0.1", port), timeout=5) as client:
                # First stream: 160x120 rotated 90 -> locks output canvas at 120x160
                meta1 = json.dumps(
                    {"type": "hello", "width": 160, "height": 120, "fps": 10, "rotation": 90, "device": "Phone"}
                ).encode("utf-8")
                client.sendall(struct.pack(HEADER_FORMAT, len(meta1), FLAG_METADATA, 0) + meta1)
                client.sendall(struct.pack(HEADER_FORMAT, len(h264_720), FLAG_KEYFRAME, 1000) + h264_720)

                # Simulate switching resolution & camera orientation mid-stream -> 320x180 rotated 270
                meta2 = json.dumps(
                    {"type": "hello", "width": 320, "height": 180, "fps": 10, "rotation": 270, "device": "Phone"}
                ).encode("utf-8")
                client.sendall(struct.pack(HEADER_FORMAT, len(meta2), FLAG_METADATA, 0) + meta2)
                client.sendall(struct.pack(HEADER_FORMAT, len(h264_1080), FLAG_KEYFRAME, 2000) + h264_1080)

            thread.join(timeout=10)
            writer.close()
            server.close()

            self.assertEqual(writer.output_size, (120, 160))
            self.assertEqual(handler.frames_received, 2)
            self.assertGreater(handler.frames_decoded, 0)
            frame_bytes = 120 * 160 * 3 // 2
            total_bytes = out_yuv.stat().st_size
            self.assertGreater(total_bytes, 0)
            self.assertEqual(total_bytes % frame_bytes, 0)

    def test_parse_adb_devices_handles_multiple_and_unauthorized(self) -> None:
        raw = (
            "List of devices attached\n"
            "ZD222Q2TLZ\tdevice usb:3-1 product:vienna\n"
            "emulator-5554\tdevice\n"
            "ABC123\tunauthorized\n"
            "OFF999\toffline\n\n"
        )
        auth, other = parse_adb_devices(raw)
        self.assertEqual(auth, ["ZD222Q2TLZ", "emulator-5554"])
        self.assertEqual(other, [("ABC123", "unauthorized"), ("OFF999", "offline")])

    def test_setup_adb_reverse_multi_device_and_serial(self) -> None:
        adb_out = "List of devices attached\nDEV1\tdevice\nDEV2\tdevice\n"
        with (
            patch("pocketcam_desktop.shutil.which", return_value="/usr/bin/adb"),
            patch("pocketcam_desktop.subprocess.check_output", return_value=adb_out),
            patch("pocketcam_desktop.subprocess.check_call") as mock_call,
        ):
            ok, active = setup_adb_reverse(8080, quiet=True)
            self.assertTrue(ok)
            self.assertEqual(active, ["DEV1", "DEV2"])
            self.assertEqual(mock_call.call_count, 2)
            mock_call.assert_any_call(
                ["/usr/bin/adb", "-s", "DEV1", "reverse", "tcp:8080", "tcp:8080"],
                stdout=subprocess.DEVNULL,
                stderr=subprocess.STDOUT,
                timeout=5,
            )

            mock_call.reset_mock()
            ok_single, active_single = setup_adb_reverse(8080, serial="DEV2", quiet=True)
            self.assertTrue(ok_single)
            self.assertEqual(active_single, ["DEV2"])
            mock_call.assert_called_once()

    def test_parse_args_commands_and_flags(self) -> None:
        default_args = parse_args([])
        self.assertEqual(default_args.command, "run")
        self.assertFalse(default_args.preview)
        self.assertFalse(default_args.no_usb)

        preview_args = parse_args(["--preview", "--no-usb", "--port", "9001"])
        self.assertEqual(preview_args.command, "run")
        self.assertTrue(preview_args.preview)
        self.assertTrue(preview_args.no_usb)
        self.assertEqual(preview_args.port, 9001)

        doc_args = parse_args(["doctor", "--device", "/dev/video21"])
        self.assertEqual(doc_args.command, "doctor")
        self.assertEqual(doc_args.device, "/dev/video21")

        self_update_args = parse_args(["self-update"])
        self.assertEqual(self_update_args.command, "self-update")

        phone_args = parse_args(["update-phone", "--apk", "/tmp/test.apk"])
        self.assertEqual(phone_args.command, "update-phone")
        self.assertEqual(phone_args.apk, "/tmp/test.apk")

        gui_flag_args = parse_args(["--gui"])
        self.assertTrue(gui_flag_args.gui)

        gui_cmd_args = parse_args(["gui"])
        self.assertEqual(gui_cmd_args.command, "gui")

    def test_pairing_uri_and_pure_qr_matrix(self) -> None:
        uri = build_pairing_uri("192.168.1.129", 8080, "manoj-laptop")
        self.assertEqual(uri, "pocketcam://connect?host=192.168.1.129&port=8080&name=manoj-laptop")
        matrix = qr_pure.encode_qr_matrix(uri)
        size = len(matrix)
        self.assertIn(size, (21, 25, 29, 33, 37, 41, 45, 49))
        self.assertTrue(all(len(row) == size for row in matrix))
        self.assertTrue(all(matrix[0][c] for c in range(7)))
        self.assertTrue(all(matrix[6][c] for c in range(7)))
        self.assertTrue(matrix[3][3])
        self.assertTrue(all(not matrix[r][7] for r in range(7)))

    def test_pocketcam_server_emits_waiting_and_stopped_events(self) -> None:
        with tempfile.TemporaryDirectory() as tmpdir_str:
            out_file = str(Path(tmpdir_str) / "srv_out.yuv")
            events: list[dict[str, object]] = []
            sock = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
            sock.bind(("127.0.0.1", 0))
            free_port = sock.getsockname()[1]
            sock.close()

            srv = PocketCamServer(
                port=free_port,
                output_file=out_file,
                enable_usb=False,
                on_event=lambda ev: events.append(ev),
            )
            ok, err = srv.start(blocking=False)
            self.assertTrue(ok, err)
            self.assertTrue(srv.is_running)
            srv.stop()
            self.assertFalse(srv.is_running)
            states = [e.get("state") for e in events]
            self.assertIn("waiting", states)
            self.assertIn("stopped", states)

    def test_detect_distro_install_command(self) -> None:
        distro, cmd = detect_distro_install_command('ID=ubuntu\nID_LIKE=debian\n')
        self.assertEqual(distro, "ubuntu")
        self.assertIn("apt-get install", cmd)

        distro_f, cmd_f = detect_distro_install_command('ID=fedora\n')
        self.assertEqual(distro_f, "fedora")
        self.assertIn("dnf install", cmd_f)

        distro_a, cmd_a = detect_distro_install_command('ID=arch\n')
        self.assertEqual(distro_a, "arch")
        self.assertIn("pacman -S", cmd_a)

        distro_s, cmd_s = detect_distro_install_command('ID=opensuse-tumbleweed\n')
        self.assertEqual(distro_s, "opensuse-tumbleweed")
        self.assertIn("zypper install", cmd_s)

    def test_run_update_phone_with_local_apk(self) -> None:
        with tempfile.TemporaryDirectory() as tmpdir_str:
            apk = Path(tmpdir_str) / "PocketCam.apk"
            apk.write_bytes(b"PK\x03\x04dummy")
            with (
                patch("pocketcam_desktop.shutil.which", return_value="/usr/bin/adb"),
                patch(
                    "pocketcam_desktop.subprocess.check_output",
                    return_value="List of devices attached\nZD222Q2TLZ\tdevice\n",
                ),
                patch("pocketcam_desktop.subprocess.run") as mock_run,
            ):
                mock_run.return_value.returncode = 0
                mock_run.return_value.stdout = "Success"
                mock_run.return_value.stderr = ""
                code = run_update_phone(apk_path=str(apk))
                self.assertEqual(code, 0)
                mock_run.assert_called_once_with(
                    ["/usr/bin/adb", "-s", "ZD222Q2TLZ", "install", "-r", str(apk.resolve())],
                    text=True,
                    capture_output=True,
                )

    def test_run_self_update_rejects_invalid_script(self) -> None:
        class FakeResp:
            def __enter__(self) -> "FakeResp":
                return self

            def __exit__(self, *args: object) -> None:
                pass

            def read(self) -> bytes:
                return b"not valid pocketcam code"

        stderr_buf = io.StringIO()
        with (
            patch("pocketcam_desktop.urllib.request.urlopen", return_value=FakeResp()),
            redirect_stderr(stderr_buf),
        ):
            code = run_self_update("https://example.com/bad.py")
            self.assertEqual(code, 1)
            self.assertIn("did not look like a valid PocketCam CLI", stderr_buf.getvalue())

    def test_main_handles_busy_port_cleanly(self) -> None:
        blocker = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
        blocker.bind(("127.0.0.1", 0))
        blocker.listen(1)
        busy_port = blocker.getsockname()[1]

        with tempfile.TemporaryDirectory() as tmpdir_str:
            out_file = str(Path(tmpdir_str) / "dummy.yuv")
            stderr_buf = io.StringIO()
            try:
                with (
                    patch(
                        "pocketcam_desktop.shutil.which",
                        side_effect=lambda name: "/usr/bin/ffmpeg" if name == "ffmpeg" else None,
                    ),
                    redirect_stderr(stderr_buf),
                ):
                    code = main(["--port", str(busy_port), "--output-file", out_file])
                self.assertEqual(code, 1)
                self.assertIn(f":{busy_port}", stderr_buf.getvalue())
            finally:
                blocker.close()

    def test_writer_triggers_on_started_once_for_preview_hook(self) -> None:
        with tempfile.TemporaryDirectory() as tmpdir_str:
            out_yuv = Path(tmpdir_str) / "preview_hook.yuv"
            started_calls: list[tuple[int, int]] = []
            writer = PersistentV4l2Writer(
                device="/dev/video20",
                output_file=str(out_yuv),
                on_started=lambda size: started_calls.append(size),
            )
            try:
                writer.ensure_started((320, 240))
                writer.ensure_started((320, 240))
                self.assertEqual(started_calls, [(320, 240)])
            finally:
                writer.close()

    def test_preview_player_close_cancels_timer(self) -> None:
        player = PreviewPlayer(device="/dev/video20")
        player.schedule_start(delay_sec=10.0)
        player.close()
        self.assertIsNone(player._timer)

    def test_doctor_reports_ready_and_missing_ffmpeg(self) -> None:
        stdout_buf = io.StringIO()
        with (
            patch("pocketcam_desktop.shutil.which", return_value=None),
            patch("pocketcam_desktop.find_modinfo_binary", return_value=None),
            patch("pocketcam_desktop.check_port_available", return_value=(True, None)),
            redirect_stdout(stdout_buf),
        ):
            code = run_doctor(port=8080, device="/dev/nonexistent_video99")
            self.assertEqual(code, 1)
            self.assertIn("[FAIL] ffmpeg", stdout_buf.getvalue())

        stdout_ok = io.StringIO()
        with (
            patch("pocketcam_desktop.shutil.which", side_effect=lambda name: f"/usr/bin/{name}"),
            patch("pocketcam_desktop.find_modinfo_binary", return_value=None),
            patch("pocketcam_desktop.os.path.exists", return_value=True),
            patch("pocketcam_desktop.os.access", return_value=True),
            patch("pocketcam_desktop.subprocess.check_output", return_value="List of devices attached\nZD222Q2TLZ\tdevice\n"),
            patch("pocketcam_desktop.check_port_available", return_value=(True, None)),
            redirect_stdout(stdout_ok),
        ):
            code_ok = run_doctor(port=8080, device="/dev/video20")
            self.assertEqual(code_ok, 0)
            self.assertIn("Result: READY", stdout_ok.getvalue())


if __name__ == "__main__":
    unittest.main()
