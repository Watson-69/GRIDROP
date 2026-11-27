#!/usr/bin/env python3
"""
GripDrop Windows Gesture Sidecar
Captures local webcam frames via OpenCV + MediaPipe Hands and streams ONLY
21-landmark coordinates over a localhost WebSocket (127.0.0.1).
Raw camera pixels NEVER touch disk, logs, or network sockets (Rule 1).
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


def make_landmark_frame(timestamp_ms: int, handedness: str, landmarks: list[dict]) -> str:
    return json.dumps({
        "timestampMs": timestamp_ms,
        "handedness": handedness,
        "landmarks": landmarks,
    })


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


async def stream_webcam(websocket, fps: int, crash_after: int | None):
    try:
        import cv2
        import mediapipe as mp
    except ImportError as exc:
        print(f"Vision dependency unavailable ({exc}); use button/drag-drop fallback.", file=sys.stderr, flush=True)
        sys.exit(2)

    cap = cv2.VideoCapture(0)
    if not cap.isOpened():
        print("Webcam not available; use button/drag-drop fallback.", file=sys.stderr, flush=True)
        sys.exit(3)

    mp_hands = mp.solutions.hands
    hands = mp_hands.Hands(
        static_image_mode=False,
        max_num_hands=1,
        min_detection_confidence=0.6,
        min_tracking_confidence=0.5,
    )

    frame_delay = 1.0 / max(1, fps)
    count = 0
    try:
        while True:
            if crash_after is not None and count >= crash_after:
                print(f"Simulated webcam sidecar crash at frame {count}", file=sys.stderr, flush=True)
                os._exit(1)

            ok, bgr_frame = cap.read()
            if not ok:
                await asyncio.sleep(frame_delay)
                continue

            # Mirror horizontally & convert BGR -> RGB strictly in RAM
            flipped = cv2.flip(bgr_frame, 1)
            rgb = cv2.cvtColor(flipped, cv2.COLOR_BGR2RGB)
            result = hands.process(rgb)

            ts = int(time.time() * 1000)
            landmarks = []
            handedness = "Right"

            if result.multi_hand_landmarks:
                hand_lm = result.multi_hand_landmarks[0]
                landmarks = [
                    {"x": float(lm.x), "y": float(lm.y), "z": float(lm.z)}
                    for lm in hand_lm.landmark
                ]
                if result.multi_handedness:
                    handedness = result.multi_handedness[0].classification[0].label

            await websocket.send(make_landmark_frame(ts, handedness, landmarks))
            count += 1
            await asyncio.sleep(frame_delay)
    finally:
        hands.close()
        cap.release()


async def run_server(port: int, replay: Path | None, interval_ms: float, fps: int, crash_after: int | None):
    if replay is None:
        # Fail fast before opening WS if cv2/mediapipe missing so WPF gets instant notice
        try:
            import cv2  # noqa: F401
            import mediapipe  # noqa: F401
        except ImportError as exc:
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

    async with websockets.serve(handler, "127.0.0.1", port):
        print(f"SIDECAR_READY ws://127.0.0.1:{port}", flush=True)
        await asyncio.Future()  # run until killed


def main():
    parser = argparse.ArgumentParser(description="GripDrop Windows MediaPipe Gesture Sidecar")
    parser.add_argument("--port", type=int, default=52822)
    parser.add_argument("--replay", type=Path, default=None, help="Path to recorded landmark log JSON")
    parser.add_argument("--interval-ms", type=float, default=33.0, help="Frame delay in replay mode (0 = max speed)")
    parser.add_argument("--fps", type=int, default=30, help="Target webcam FPS")
    parser.add_argument("--simulate-crash-after", type=int, default=None, help="Exit after N frames to test crash fallback")
    args = parser.parse_args()

    try:
        asyncio.run(run_server(args.port, args.replay, args.interval_ms, args.fps, args.simulate_crash_after))
    except KeyboardInterrupt:
        pass


if __name__ == "__main__":
    main()
