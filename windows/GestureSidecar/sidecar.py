#!/usr/bin/env python3
"""
GripDrop Windows Gesture Sidecar
Captures local webcam frames via OpenCV + MediaPipe HandLandmarker and streams ONLY
21-landmark coordinates over a localhost WebSocket (127.0.0.1).
Raw camera pixels NEVER touch disk, logs, or network sockets (Rule 1).
Supports both MediaPipe Tasks API (mediapipe >= 0.10.14 / 1.x) and legacy mp.solutions.
Also supports --replay <fixture.json> for deterministic camera-free verification.
"""

import argparse
import asyncio
import json
import os
import sys
import time
from pathlib import Path

try:
    import websockets
except ImportError as exc:
    print(f"Missing websockets package: {exc}", file=sys.stderr, flush=True)
    sys.exit(2)


def make_landmark_frame(timestamp_ms: int, handedness: str, landmarks: list[dict], mirrored: bool = False) -> str:
    payload = {
        "timestampMs": timestamp_ms,
        "handedness": handedness,
        "landmarks": landmarks,
    }
    if mirrored:
        payload["mirrored"] = True
    return json.dumps(payload)


def find_task_model() -> Path:
    local = Path(__file__).with_name("hand_landmarker.task")
    if local.exists():
        return local
    android_fallback = Path(__file__).resolve().parents[2] / "android" / "app" / "src" / "main" / "assets" / "hand_landmarker.task"
    if android_fallback.exists():
        return android_fallback
    return local


async def stream_replay(websocket, replay_path: Path, interval_ms: float, crash_after: int | None):
    data = json.loads(replay_path.read_text(encoding="utf-8"))
    frames = data.get("frames", [])
    transfer_complete_ms = data.get("transferCompleteAtMs")
    sent_complete = False

    for idx, frame in enumerate(frames):
        if crash_after is not None and idx >= crash_after:
            print(f"Simulated sidecar crash at frame {idx}", file=sys.stderr, flush=True)
            os._exit(1)

        ts = int(frame["timestampMs"])
        if transfer_complete_ms is not None and not sent_complete and ts >= int(transfer_complete_ms):
            await websocket.send(json.dumps({
                "event": "transfer_complete",
                "timestampMs": ts,
            }))
            sent_complete = True

        await websocket.send(make_landmark_frame(
            ts,
            frame.get("handedness", "Right"),
            frame.get("landmarks", []),
        ))
        if interval_ms > 0:
            await asyncio.sleep(interval_ms / 1000.0)

    await websocket.send(json.dumps({"event": "replay_finished"}))


class _HandsAdapter:
    """Uniform wrapper around MediaPipe Tasks HandLandmarker (1.x+) or legacy mp.solutions.hands."""

    def __init__(self):
        import mediapipe as mp

        self._mode = None
        self._landmarker = None
        self._legacy_hands = None

        try:
            from mediapipe.tasks import python as mp_python
            from mediapipe.tasks.python import vision as mp_vision

            model_path = find_task_model()
            if not model_path.exists():
                raise FileNotFoundError(f"Missing MediaPipe hand model at {model_path}")

            options = mp_vision.HandLandmarkerOptions(
                base_options=mp_python.BaseOptions(model_asset_path=str(model_path)),
                running_mode=mp_vision.RunningMode.VIDEO,
                num_hands=1,
                min_hand_detection_confidence=0.45,
                min_hand_presence_confidence=0.45,
                min_tracking_confidence=0.45,
            )
            self._landmarker = mp_vision.HandLandmarker.create_from_options(options)
            self._mp = mp
            self._mode = "tasks"
        except ImportError:
            if hasattr(mp, "solutions") and hasattr(mp.solutions, "hands"):
                self._legacy_hands = mp.solutions.hands.Hands(
                    static_image_mode=False,
                    max_num_hands=1,
                    min_detection_confidence=0.5,
                    min_tracking_confidence=0.45,
                )
                self._mode = "legacy"
            else:
                raise RuntimeError(f"Unsupported mediapipe build ({getattr(mp, '__version__', 'unknown')})")

    def detect(self, rgb_frame, timestamp_ms: int) -> tuple[str, list[dict]]:
        if self._mode == "tasks":
            mp_image = self._mp.Image(image_format=self._mp.ImageFormat.SRGB, data=rgb_frame)
            result = self._landmarker.detect_for_video(mp_image, timestamp_ms)
            if result.hand_landmarks:
                lms = [
                    {"x": float(lm.x), "y": float(lm.y), "z": float(lm.z)}
                    for lm in result.hand_landmarks[0]
                ]
                handedness = "Right"
                if result.handedness and result.handedness[0]:
                    handedness = result.handedness[0][0].category_name or "Right"
                return handedness, lms
            return "Right", []

        result = self._legacy_hands.process(rgb_frame)
        if result.multi_hand_landmarks:
            lms = [
                {"x": float(lm.x), "y": float(lm.y), "z": float(lm.z)}
                for lm in result.multi_hand_landmarks[0].landmark
            ]
            handedness = "Right"
            if result.multi_handedness:
                handedness = result.multi_handedness[0].classification[0].label
            return handedness, lms
        return "Right", []

    def close(self):
        if self._landmarker is not None:
            self._landmarker.close()
        if self._legacy_hands is not None:
            self._legacy_hands.close()


def open_webcam():
    import cv2

    backends = [None]
    if sys.platform == "win32" and hasattr(cv2, "CAP_DSHOW"):
        backends.append(cv2.CAP_DSHOW)
    elif sys.platform == "darwin" and hasattr(cv2, "CAP_AVFOUNDATION"):
        backends.append(cv2.CAP_AVFOUNDATION)

    for attempt in range(3):
        for backend in backends:
            cap = cv2.VideoCapture(0) if backend is None else cv2.VideoCapture(0, backend)
            if cap is not None and cap.isOpened():
                return cap
            if cap is not None:
                cap.release()
        if attempt < 2:
            time.sleep(0.35)
    return None


def _is_parent_alive(parent_pid: int) -> bool:
    if parent_pid <= 0:
        return True
    if sys.platform == "win32":
        import ctypes
        SYNCHRONIZE = 0x00100000
        WAIT_TIMEOUT = 0x00000102
        kernel32 = ctypes.windll.kernel32
        handle = kernel32.OpenProcess(SYNCHRONIZE, False, parent_pid)
        if not handle:
            return False
        try:
            res = kernel32.WaitForSingleObject(handle, 0)
            return res == WAIT_TIMEOUT
        finally:
            kernel32.CloseHandle(handle)
    try:
        os.kill(parent_pid, 0)
        return True
    except OSError:
        return False


async def stream_webcam(websocket, fps: int, crash_after: int | None):
    try:
        import cv2
        import mediapipe  # noqa: F401
    except ImportError as exc:
        print(f"Vision dependency unavailable ({exc}); use button/drag-drop fallback.", file=sys.stderr, flush=True)
        sys.exit(2)

    cap = open_webcam()
    if cap is None or not cap.isOpened():
        print("Webcam not available or busy in another app; use button fallback.", file=sys.stderr, flush=True)
        sys.exit(3)

    adapter = _HandsAdapter()
    frame_delay = 1.0 / max(1, fps)
    count = 0
    last_ts = 0
    try:
        while True:
            if crash_after is not None and count >= crash_after:
                print(f"Simulated webcam sidecar crash at frame {count}", file=sys.stderr, flush=True)
                os._exit(1)

            ok, bgr_frame = cap.read()
            if not ok:
                await asyncio.sleep(frame_delay)
                continue

            # Downscale wide webcam frames to keep landmark inference crisp & ~30fps,
            # mirror horizontally & convert BGR -> RGB strictly in RAM
            h, w = bgr_frame.shape[:2]
            if w > 640:
                scale = 640.0 / w
                bgr_frame = cv2.resize(bgr_frame, (640, int(round(h * scale))), interpolation=cv2.INTER_AREA)
            flipped = cv2.flip(bgr_frame, 1)
            rgb = cv2.cvtColor(flipped, cv2.COLOR_BGR2RGB)

            ts = int(time.time() * 1000)
            if ts <= last_ts:
                ts = last_ts + 1
            last_ts = ts

            handedness, landmarks = adapter.detect(rgb, ts)
            await websocket.send(make_landmark_frame(ts, handedness, landmarks, mirrored=True))
            count += 1
            await asyncio.sleep(frame_delay)
    finally:
        adapter.close()
        cap.release()


async def run_server(port: int, replay: Path | None, interval_ms: float, fps: int, crash_after: int | None, parent_pid: int | None):
    if replay is None:
        try:
            import cv2  # noqa: F401
            import mediapipe  # noqa: F401
            try:
                from mediapipe.tasks.python import vision as _mp_vision  # noqa: F401
                if not find_task_model().exists():
                    raise FileNotFoundError("Missing hand_landmarker.task for MediaPipe Tasks")
            except ImportError:
                if not hasattr(mediapipe, "solutions"):
                    raise
        except Exception as exc:
            print(f"Webcam/MediaPipe unavailable ({exc})", file=sys.stderr, flush=True)
            sys.exit(2)

    async def handler(websocket):
        try:
            if replay is not None:
                await stream_replay(websocket, replay, interval_ms, crash_after)
            else:
                await stream_webcam(websocket, fps, crash_after)
        except websockets.exceptions.ConnectionClosed:
            pass

    stop_event = asyncio.Event()

    async def watch_parent():
        while not stop_event.is_set():
            if parent_pid is not None and not _is_parent_alive(parent_pid):
                stop_event.set()
                return
            await asyncio.sleep(0.8)

    async with websockets.serve(handler, "127.0.0.1", port) as server:
        bound_port = server.sockets[0].getsockname()[1] if server.sockets else port
        print(f"SIDECAR_READY ws://127.0.0.1:{bound_port}", flush=True)
        watcher = asyncio.create_task(watch_parent()) if parent_pid is not None else None
        try:
            await stop_event.wait()
        finally:
            if watcher is not None:
                watcher.cancel()


def main():
    parser = argparse.ArgumentParser(description="GripDrop Windows MediaPipe Gesture Sidecar")
    parser.add_argument("--port", type=int, default=52822)
    parser.add_argument("--replay", type=Path, default=None, help="Path to recorded landmark log JSON")
    parser.add_argument("--interval-ms", type=float, default=33.0, help="Frame delay in replay mode (0 = max speed)")
    parser.add_argument("--fps", type=int, default=30, help="Target webcam FPS")
    parser.add_argument("--simulate-crash-after", type=int, default=None, help="Exit after N frames to test crash fallback")
    parser.add_argument("--parent-pid", type=int, default=None, help="Auto-exit cleanly if parent GripDrop PID exits")
    args = parser.parse_args()

    try:
        asyncio.run(run_server(args.port, args.replay, args.interval_ms, args.fps, args.simulate_crash_after, args.parent_pid))
    except KeyboardInterrupt:
        pass


if __name__ == "__main__":
    main()
