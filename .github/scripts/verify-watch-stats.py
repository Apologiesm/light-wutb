#!/usr/bin/env python3
"""Drives the live WebView page through Chrome DevTools Protocol (port 9222 forwarded
by the smoke-test script) to simulate SPA navigation to a watch page and a Shorts page,
so youtube_clean.js -> LightWutbTracker -> UsageStatsStore can be verified end to end."""
import json
import sys
import time
import urllib.request

import websocket


def get_target():
    last_err = None
    for _ in range(20):
        try:
            with urllib.request.urlopen("http://127.0.0.1:9222/json/list", timeout=3) as resp:
                targets = json.load(resp)
            pages = [t for t in targets if t.get("type") == "page" and t.get("webSocketDebuggerUrl")]
            pages.sort(key=lambda t: 0 if "youtube.com" in t.get("url", "") else 1)
            if pages:
                return pages[0]
        except Exception as exc:  # noqa: BLE001
            last_err = exc
        time.sleep(1)
    raise SystemExit(f"CDP target not found: {last_err}")


def evaluate(ws, expr, msg_id):
    ws.send(
        json.dumps(
            {
                "id": msg_id,
                "method": "Runtime.evaluate",
                "params": {"expression": expr, "returnByValue": True, "awaitPromise": False},
            }
        )
    )
    deadline = time.time() + 15
    while time.time() < deadline:
        msg = json.loads(ws.recv())
        if msg.get("id") == msg_id:
            result = msg.get("result", {}).get("result", {})
            if "exceptionDetails" in msg.get("result", {}):
                raise SystemExit(f"JS exception: {msg['result']['exceptionDetails']}")
            return result.get("value")
    raise SystemExit(f"timeout waiting for Runtime.evaluate id={msg_id}")


def main():
    target = get_target()
    print(f"CDP target: {target.get('url')} | {target.get('title')}")
    # WebView's DevTools socket rejects any Origin header (403); omit it entirely.
    ws = websocket.create_connection(
        target["webSocketDebuggerUrl"], timeout=15, suppress_origin=True
    )
    try:
        state = evaluate(
            ws,
            "JSON.stringify({url: location.href, injected: !!window.__lightWutbInjected, hasTracker: !!window.LightWutbTracker})",
            1,
        )
        print(f"page state: {state}")
        parsed = json.loads(state)
        if not parsed.get("injected") or not parsed.get("hasTracker"):
            raise SystemExit("youtube_clean.js was not injected or LightWutbTracker bridge is missing")

        evaluate(ws, "history.pushState({}, '', '/watch?v=smokevid0001'); 'ok'", 2)
        time.sleep(1.6)
        evaluate(ws, "history.pushState({}, '', '/shorts/smokeshort0002'); 'ok'", 3)
        time.sleep(1.6)
        evaluate(ws, "history.replaceState({}, '', '/'); 'ok'", 4)
        time.sleep(0.5)
    finally:
        ws.close()
    print("CDP navigation simulation complete")


if __name__ == "__main__":
    main()
