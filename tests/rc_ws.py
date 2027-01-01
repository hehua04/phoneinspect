"""Optional WebSocket fixture. Requires websockets and adb reverse tcp:18781 tcp:18781."""
from time import sleep
from websockets.sync.server import serve


def echo(ws):
    if ws.recv(timeout=5) != "rc-test":
        return
    for n in range(200):
        ws.send(f"echo {n}")
        sleep(.05)


if __name__ == "__main__":
    with serve(echo, "127.0.0.1", 18781, origins=["http://127.0.0.1:18780"]) as server:
        server.serve_forever()
