#!/usr/bin/env python3
"""生成灵津渡手机 App 的配对二维码。

二维码 payload（三行纯文本，\\n 分隔）:
    <Agent ID>
    <内网地址>|<外网地址>
    <Key>

- Agent ID：Hermes profile 名（默认 profile 写 default），同时是路由段 /p/<Agent ID>
- 地址行：**两个地址用 "|" 分隔**，第一个是内网地址（LAN IP），第二个是外网地址（frp 穿透）。
  外网地址没有时留空（`|host:port` 形式的空尾）。手机端两个至少有一个能用即可。
- Key：该 profile 自己的 API_SERVER_KEY

**探测顺序（2026-12-14 蒋老师要求）**：
  1. 先探测 agent 的 api server 设置：读根 .env 的 API_SERVER_PORT/HOST（多路复用下端口只在根 .env）
     + 本机 LAN IP → 内网地址。
  2. 再检测本机是否通过 frp 桥接了外网：读 frpc 配置里 multiplexer 那条 proxy（localPort == API_SERVER_PORT
     的 tcp 映射）+ frps 地址 → 外网地址；**再对两个候选地址各做一次真实探活**，探不通就不写进去。

手机 App 按三行顺序解析，把两个地址都存下来：默认用内网，连不到自动 fallback 外网。

密钥只从本机 Hermes 的 dotenv 读，绝不作为命令行参数传入，也绝不打印。

用法:
    python gen-pair-qr.py                          # 自动探测 LAN IP + frp 外网
    python gen-pair-qr.py --profile xiaokuku
    python gen-pair-qr.py --host 192.168.1.250 --port 20090
    python gen-pair-qr.py --server 119.45.133.88:20090 --profile xiaokuku --check
    python gen-pair-qr.py --terminal

选项:
    --profile   Hermes profile 名（默认取环境变量 HERMES_SESSION_PROFILE）
    --env       显式指定 dotenv 路径
    --host/--port  内网服务器地址（默认自动探测本机 LAN IP + 根 .env 的 API_SERVER_PORT）
    --server    完整服务器地址，覆盖 --host/--port（host[:port] 或 scheme://host[:port]）——外网地址
    --lan       内网地址（默认自动探测）
    --wan       外网地址（默认自动探测 frp 桥接）
    --no-wan    不带外网地址（只出内网）
    --out       输出 PNG 路径（默认 hermes-pair-qr.png）
    --terminal  打印 ASCII 二维码，不写 PNG
    --check     生成后真实探活 + 拉 /v1/models，验证这把 key 确实能用
"""
import argparse
import json
import os
import re
import socket
import urllib.error
import urllib.request
from pathlib import Path

# frpc 配置文件候选位置（多路复用下每个 profile 一份，这里全部扫一遍）
FRPC_TOML_GLOBS = [
    r"D:\AI\FRPC\frpc-*.toml",
    os.path.expanduser(r"~\frpc\*.toml"),
    r"C:\frp\frpc-*.toml",
]


def hermes_home() -> Path:
    home = os.environ.get("HERMES_HOME")
    if home:
        return Path(home)
    local = os.environ.get("LOCALAPPDATA")
    if local:
        return Path(local) / "hermes"
    return Path.home() / ".hermes"


def resolve_dirs(profile: str, explicit_env: str | None) -> tuple[Path, Path]:
    """返回 (profile dotenv 目录, 根 dotenv 目录)。

    多路复用下：HTTP 监听器归根 .env（端口/host 在那儿），各 profile 只提供自己的 key。
    HERMES_HOME 在 profile 会话里 = <hermes>/profiles/<name>，在默认会话里 = <hermes>。
    """
    home = hermes_home()
    if explicit_env:
        p = Path(explicit_env).parent
        return p, p
    # HERMES_HOME 可能是 <hermes> 或 <hermes>/profiles/<name>；根 = 往上跳过 "profiles" 那层
    root = home
    if root.parent.name == "profiles":
        root = root.parent.parent
    profiles_root = root / "profiles"
    if profile and (profiles_root / profile).is_dir():
        return profiles_root / profile, root
    return root, root


def read_env_value(env_file: Path, name: str) -> str:
    if not env_file.is_file():
        return ""
    for line in env_file.read_text(encoding="utf-8", errors="replace").splitlines():
        line = line.strip()
        if line.startswith("#") or "=" not in line:
            continue
        key, _, value = line.partition("=")
        if key.strip() == name:
            return value.strip().strip("\"'")
    return ""


def find_key(profile_dir: Path, root_dir: Path, profile: str) -> str:
    """取该 profile 自己的 API_SERVER_KEY。

    命名 profile 只能用**自己** .env 里的那把 —— `/p/<profile>` 只认它，别的 key 一律 401
    (fail closed)。所以命名 profile 缺 key 时直接报错，**不回退根 .env**（回退会安静地产出
    一张扫不通的码）。只有 default profile 才用根 .env。
    """
    if profile and profile != "default":
        value = read_env_value(profile_dir / ".env", "API_SERVER_KEY")
        if value:
            return value
        raise SystemExit(
            f"No API_SERVER_KEY in {profile_dir / '.env'} (profile {profile!r}).\n"
            f"/p/{profile} only accepts that profile's own key - generate one with:\n"
            f"  python -c \"import secrets;print(secrets.token_hex(32))\""
        )
    candidates = [root_dir / ".env"]
    for candidate in candidates:
        value = read_env_value(candidate, "API_SERVER_KEY")
        if value:
            return value
    tried = ", ".join(str(c) for c in candidates)
    raise SystemExit(f"No API_SERVER_KEY found in: {tried}")


def find_port(root_dir: Path, profile_dir: Path) -> str:
    """端口/host 只在根 .env 生效（多路复用共用一个监听器）"""
    return (
        read_env_value(root_dir / ".env", "API_SERVER_PORT")
        or read_env_value(profile_dir / ".env", "API_SERVER_PORT")
        or "8642"
    )


def lan_ip() -> str:
    """探测本机在局域网里的 IP（不真正发包）。"""
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        s.connect(("8.8.8.8", 80))
        return s.getsockname()[0]
    except OSError:
        return "127.0.0.1"
    finally:
        s.close()


def build_lan(args, root_dir: Path, profile_dir: Path) -> str:
    """内网地址：host[:port] 或 scheme://host[:port]。不带路径。"""
    if args.lan:
        return args.lan.strip().rstrip("/")
    if args.server:
        return args.server.strip().rstrip("/")
    host = args.host or os.environ.get("HERMES_API_HOST") or lan_ip()
    port = args.port or find_port(root_dir, profile_dir)
    return f"{host}:{port}"


def _parse_toml_proxies(text: str) -> list[dict]:
    """极简 TOML 读取：只取 [[proxies]] 段里的 name/type/localPort/remotePort/enabled。"""
    out: list[dict] = []
    cur: dict | None = None
    for raw in text.splitlines():
        line = raw.strip()
        if line.startswith("#") or not line:
            continue
        if line == "[[proxies]]":
            cur = {}
            out.append(cur)
            continue
        if line.startswith("[") and cur is not None:
            cur = None
            continue
        if cur is None or "=" not in line:
            continue
        k, _, v = line.partition("=")
        k = k.strip()
        v = v.strip().strip('"')
        if k in ("name", "type", "localPort", "remotePort", "enabled", "localIP"):
            cur[k] = v
    return out


def _find_frpc_files() -> list[Path]:
    import glob
    files: list[Path] = []
    for pattern in FRPC_TOML_GLOBS:
        files.extend(Path(p) for p in glob.glob(pattern))
    return files


def detect_frp_wan(local_port: str) -> str:
    """检测本机是否通过 frp 把本机端口桥接到了外网 → 返回外网地址。

    做法：扫 frpc 配置，找 localPort == api server 端口的那条 **tcp** 映射（multiplexer），
    外网地址 = frps 的 serverAddr : remotePort。
    没找到 / 没启用 → 返回空（出码时只带内网）。
    """
    for path in _find_frpc_files():
        try:
            text = path.read_text(encoding="utf-8", errors="replace")
        except OSError:
            continue
        server_addr = ""
        m = re.search(r'^\s*serverAddr\s*=\s*"([^"]+)"', text, re.MULTILINE)
        if m:
            server_addr = m.group(1).strip()
        for p in _parse_toml_proxies(text):
            if p.get("localPort") != str(local_port):
                continue
            if p.get("type") != "tcp":
                continue
            if p.get("enabled", "true") == "false":
                continue
            remote_port = p.get("remotePort") or str(local_port)
            if not server_addr:
                continue
            return f"{server_addr}:{remote_port}"
    return ""


def build_base(server: str, agent_id: str) -> str:
    """手机 App 的拼法：scheme://server/p/<agent_id>。"""
    s = server if "://" in server else "http://" + server
    return s.rstrip("/") + f"/p/{agent_id}"


def check(base: str, key: str, quiet: bool = False) -> bool:
    """真探活：/health 不带 key，/v1/models 带 key。"""
    # 本机常设 HTTP_PROXY，走代理探自己的 API server 会超时 -> 显式不走代理
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
    try:
        with opener.open(base + "/health", timeout=8) as r:
            if not quiet:
                print(f"health  HTTP {r.status}  {base}")
    except urllib.error.HTTPError as e:
        if not quiet:
            print(f"health  HTTP {e.code}  <- 地址/端口不对？  {base}")
        return False
    except Exception as e:  # noqa: BLE001
        if not quiet:
            print(f"health  FAILED: {e}  {base}")
        return False
    req = urllib.request.Request(base + "/v1/models", headers={"Authorization": "Bearer " + key})
    try:
        with opener.open(req, timeout=8) as r:
            data = json.loads(r.read().decode("utf-8", "replace"))
        ids = [m.get("id") for m in data.get("data", [])]
        if not quiet:
            print(f"models  HTTP 200  agent/model = {ids}  {base}")
        return True
    except urllib.error.HTTPError as e:
        if not quiet:
            print(f"models  HTTP {e.code}  <- key 不对？（/p/<profile> 只认该 profile 自己那把 key）  {base}")
        return False
    except Exception as e:  # noqa: BLE001
        if not quiet:
            print(f"models  FAILED: {e}  {base}")
        return False


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--profile", default=os.environ.get("HERMES_SESSION_PROFILE", ""))
    parser.add_argument("--env")
    parser.add_argument("--host")
    parser.add_argument("--port")
    parser.add_argument("--server")
    parser.add_argument("--lan", help="内网地址（默认自动探测）")
    parser.add_argument("--wan", help="外网地址（默认自动探测 frp 桥接）")
    parser.add_argument("--no-wan", action="store_true", help="只出内网地址")
    parser.add_argument("--out", default="hermes-pair-qr.png")
    parser.add_argument("--terminal", action="store_true")
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()

    profile = (args.profile or "").strip() or "default"
    profile_dir, root_dir = resolve_dirs(profile, args.env)
    key = find_key(profile_dir, root_dir, profile)

    # ① 先探测 agent 的 api server 设置 → 内网地址
    lan = build_lan(args, root_dir, profile_dir)
    local_port = lan.rsplit(":", 1)[-1] if ":" in lan else find_port(root_dir, profile_dir)

    # ② 再检测本机是否通过 frp 桥接了外网
    wan = "" if args.no_wan else (args.wan.strip().rstrip("/") if args.wan else detect_frp_wan(local_port))

    # 两个地址各自探活：探不通的不写进 payload（手机端至少要有一个能通）
    lan_ok = check(build_base(lan, profile), key, quiet=not args.check)
    wan_ok = False
    if wan:
        wan_ok = check(build_base(wan, profile), key, quiet=not args.check)
        if not wan_ok:
            print("frp 外网地址探不通 → 不写进 payload")
            wan = ""
    if not lan_ok:
        print("内网地址探不通 → 出码前请确认 api server 在跑、端口对")

    payload = f"{profile}\n{lan}|{wan}\n{key}"

    if args.check and not (lan_ok or wan_ok):
        raise SystemExit("check failed - 内网与外网都探不通，不出码")

    try:
        import qrcode
    except ImportError:
        raise SystemExit("Needs the qrcode module: pip install qrcode")

    if args.terminal:
        qr = qrcode.QRCode(border=1)
        qr.add_data(payload)
        qr.print_ascii(invert=True)
        print(f"\nAgent ID {profile}\nLAN      {lan}\nWAN      {wan or '(无)'}")
        return

    out = Path(args.out).resolve()
    out.parent.mkdir(parents=True, exist_ok=True)
    qrcode.make(payload).save(out)
    print(f"QR written to {out} ({out.stat().st_size} bytes)")
    print(f"Agent ID {profile}")
    print(f"LAN      {lan}")
    print(f"WAN      {wan or '(无)'}")
    print("Delete the file after the phone has scanned it (it contains the key).")


if __name__ == "__main__":
    main()
