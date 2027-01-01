#!/usr/bin/env python3
"""Tests CouchPad on an Android TV emulator with simulated gamepads.

    tools/emulator.py start          create and start the emulator (leave it running)
    tools/emulator.py setup          build and install CouchPad and the test apps, and approve CouchPad
    tools/emulator.py test [name..]  run all tests, or the named ones
    tools/emulator.py shot FILE      take a picture of the screen
    tools/emulator.py stop           stop the emulator and delete it

Needs the Android SDK with emulator, platform-tools, an android-34 android-tv image, build-tools and a platform, and JDK 17.
Everything it makes is in build/emulator. It only talks to its own emulator, never to another device.
"""
import base64, glob, json, os, re, socket, struct, subprocess, sys, time, zlib
import xml.etree.ElementTree as ET

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__))); WORK = ROOT + "/build/emulator"
SDK = os.environ.get("ANDROID_HOME") or os.path.expanduser("~/Library/Android/sdk" if sys.platform == "darwin" else "~/Android/Sdk")
PORT, DEVICE, APP = 5590, "emulator-5590", "io.github.ronyeh2.couchpad"
IMAGE = "system-images;android-34;android-tv;" + ("arm64-v8a" if os.uname().machine in ("arm64", "aarch64") else "x86_64")
ENV = dict(os.environ, ANDROID_HOME=SDK, ANDROID_SDK_ROOT=SDK, ANDROID_AVD_HOME=WORK + "/avd")

# ---------- the device ----------
def sh(command, check=False):
    r = subprocess.run(["adb", "-s", DEVICE, "shell", command], capture_output=True, text=True)
    if check and r.returncode: sys.exit(f"{command}\n{r.stdout}{r.stderr}")
    return r.stdout.replace("\r", "")
def adb(*args): return subprocess.run(["adb", "-s", DEVICE, *args], capture_output=True, text=True)
def key(*codes):
    for c in codes: sh(f"input keyevent {c}"); time.sleep(.4)
HOME, BACK, UP, DOWN, LEFT, RIGHT, OK = 3, 4, 19, 20, 21, 22, 23
def screen(): m = re.findall(r"mCurrentFocus=.* (\S+)}", sh("dumpsys window")); return m[-1] if m else ""
def log(*tags): return sh("logcat -d -v raw -s " + " ".join(tags or ("TESTAPP", "CouchPad", "AndroidRuntime")))
def count(pattern): return len(re.findall(pattern, log(), re.M))
def until(what, seconds=8):
    end = time.time() + seconds
    while time.time() < end:
        r = what()
        if r: return r
        time.sleep(.25)
    return what()
def nodes():
    t = sh("uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; cat /sdcard/ui.xml"); i = t.find("<?xml")
    return list(ET.fromstring(t[i:t.rindex(">") + 1]).iter("node")) if i >= 0 else []
def tap(node): a, b, c, d = map(int, re.findall(r"\d+", node.get("bounds"))); sh(f"input tap {(a + c) // 2} {(b + d) // 2}"); time.sleep(.5)
def texts(): return [n.get("text") for n in nodes() if n.get("text")]

# ---------- simulated gamepads ----------
CONTROL = dict(a=(1, 304), b=(1, 305), x=(1, 307), y=(1, 308), l1=(1, 310), r1=(1, 311), select=(1, 314), start=(1, 315), l3=(1, 317), r3=(1, 318), play=(1, 164),
               lx=(3, 0), ly=(3, 1), rx=(3, 3), ry=(3, 4), dx=(3, 16), dy=(3, 17))
class Pads:
    """Two gamepads with an Xbox layout, and a third of an unknown make, which has a media button."""
    def __init__(self):
        self.p = subprocess.Popen(["adb", "-s", DEVICE, "shell", "uinput -"], stdin=subprocess.PIPE, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, text=True)
        axes = [(0, -32768, 32767), (1, -32768, 32767), (2, 0, 255), (3, -32768, 32767), (4, -32768, 32767), (5, 0, 255), (16, -1, 1), (17, -1, 1)]
        for i in (1, 2, 3):
            self.send(id=i, command="register", name=f"Test Pad {i}", vid=0x045e if i < 3 else 0x1234, pid=0x028e if i < 3 else 0x5678, bus="usb",
                      configuration=[dict(type=100, data=[1, 3]), dict(type=101, data=[304, 305, 307, 308, 310, 311, 314, 315, 316, 317, 318, 164]), dict(type=103, data=[a for a, _, _ in axes])],
                      abs_info=[dict(code=a, info=dict(value=0, minimum=lo, maximum=hi, fuzz=0, flat=0, resolution=0)) for a, lo, hi in axes])
        time.sleep(2.5)
    def send(self, **m): self.p.stdin.write(json.dumps(m) + "\n"); self.p.stdin.flush()
    def set(self, pad, control, value): t, n = CONTROL[control]; self.send(id=pad, command="inject", events=[t, n, int(value), 0, 0, 0])
    def press(self, pad, control, value=1, seconds=.12, after=.35): self.set(pad, control, value); time.sleep(seconds); self.set(pad, control, 0); time.sleep(after)
    def close(self): self.p.stdin.close(); self.p.wait()

class Touches:
    """Where CouchPad touches the screen, as "x,y" and "up"."""
    def __enter__(self):
        found = re.search(r"(/dev/input/event\d+)\s+name:\s+\"CouchPad touchscreen\"", sh("getevent -pl 2>/dev/null")); self.seen = []
        if found: self.p = subprocess.Popen(["adb", "-s", DEVICE, "shell", "getevent -lq " + found[1]], stdout=subprocess.PIPE, text=True); time.sleep(.6)
        else: self.p = None
        return self
    def __exit__(self, *_):
        if not self.p: return
        time.sleep(.3); self.p.kill(); x = y = None
        for l in self.p.stdout.read().splitlines():
            v = l.split()[-1]
            if "POSITION_X" in l: x = int(v, 16)
            elif "POSITION_Y" in l: y = int(v, 16)
            elif "TRACKING_ID" in l and v == "ffffffff": self.seen.append("up")
            elif "SYN_REPORT" in l and x is not None and (not self.seen or self.seen[-1] not in ("up", f"{x},{y}")): self.seen.append(f"{x},{y}")
            elif "TRACKING_ID" in l: self.seen.append("down")

# ---------- CouchPad ----------
def profile(app, text=""): subprocess.run(["adb", "-s", DEVICE, "shell", f"run-as {APP} sh -c 'umask 077; mkdir -p files/profiles; cat > files/profiles/{app}.conf'"], input=f"app {app}\n{text}", text=True, check=True)
def page(app):
    """Opens a game's own page, with Play selected."""
    sh(f"input keyevent {HOME}; am force-stop {app}; am start -n {APP}/.ui.OpenEditor --es edit {app}"); until(lambda: "EditActivity" in screen()); time.sleep(.8); key(BACK); until(lambda: "GameActivity" in screen()); time.sleep(.6); sh("logcat -c")
def page_again(app="test.plain"): sh(f"am start -n {APP}/.ui.OpenEditor --es edit {app}"); time.sleep(2.5); key(BACK); time.sleep(.8); sh("logcat -c")
def play(app, mapped=True): page(app); key(OK); until(lambda: app + "/" in screen()); time.sleep(1.2 if mapped else .5)
def approve(always=True):
    if not until(lambda: "UsbDebuggingActivity" in screen(), 6): return False
    for n in nodes():
        if always and n.get("checkable") == "true": tap(n)
    tap(next(n for n in nodes() if n.get("resource-id") == "android:id/button1")); return True
def helpers(): return len([l for l in sh("ps -A -o ARGS").splitlines() if "libcouchpad.so session" in l and not l.startswith("sh ") and "/sh " not in l])
def fresh():
    """As if just installed, with one test app in the list."""
    sh(f"pm clear {APP}"); sh(f"pm grant {APP} android.permission.POST_NOTIFICATIONS"); profile("test.plain")

# ---------- tests ----------
PADS = None
failures = []
def check(what, ok, got=""):
    print(("  ok    " if ok else "  FAIL  ") + what + ("" if ok else f"   {got}")); failures.extend([] if ok else [what])
BUTTON = "spot 1 x 300 800\nbind X spot x\n"

def test_launch():
    """An ordinary app opens once, is mapped, and isn't disturbed."""
    profile("test.plain", BUTTON); play("test.plain"); check("opened once", count("plain created") == 1, log()); check("mapped", count("^on$") == 1)
    PADS.press(1, "dx"); check("the app gets no raw buttons", count("plain key") == 0); PADS.press(3, "play"); check("media keys still reach it", count("KEYCODE_MEDIA_PLAY_PAUSE") == 1)
    sh("logcat -c; am force-stop test.process; am start -n test.process/test.app.Main"); time.sleep(2); key(BACK); time.sleep(1.5); check("another window on top and back: not started over, mapped again", count("plain created") == 0 and count("^on$") == 1, log())
def test_again():
    """Starting a game again right after leaving it."""
    profile("test.plain", BUTTON)
    for i in range(4): play("test.plain"); PADS.press(1, "dx"); PADS.press(2, "dy"); check(f"start {i + 1}: mapped", count("plain key") == 0 and count("^error") == 0, log())
    check("one helper", helpers() == 1, helpers())
def test_processes():
    """Apps whose screens run in another process."""
    for a in ("test.process", "test.renamed"): profile(a, BUTTON); play(a); PADS.press(1, "dx"); check(a + " is mapped", count("^on$") == 1 and count(" key ") == 0, log())
def test_refused():
    """Android doesn't let CouchPad open an app."""
    profile("test.private"); before = sh(f"pidof {APP}"); page("test.private"); key(OK); time.sleep(2.5); check("no crash", count("FATAL") == 0 and sh(f"pidof {APP}") == before); check("says so", count("failed: failed_open") == 1, log()); key(BACK)
def test_removed():
    """An app is removed while its page is open."""
    install("removed"); profile("test.removed"); page("test.removed"); adb("uninstall", "test.removed"); key(OK); time.sleep(2.5); check("says so", count("failed: gone") == 1 and count("FATAL") == 0, log()); key(BACK)
def test_killed():
    """The helper disappears in the middle of a game."""
    profile("test.plain", BUTTON); play("test.plain"); sh("pkill -9 -f 'libcouchpad.so session'"); time.sleep(1.5); PADS.press(1, "dy"); check("the app gets the gamepad back", count("plain key") >= 1 and count("FATAL") == 0, log())
def test_lowmemory():
    """Android ends CouchPad in the middle of a game, to free memory."""
    def die(): sh(f"run-as {APP} kill -9 $(pidof {APP})"); time.sleep(3); sh("logcat -c")
    def mapped(): PADS.press(1, "x"); return "300,800" in log("TESTAPP") and count("plain key") == 0
    profile("test.plain", "start play\n" + BUTTON); play("test.plain"); die(); check("the gamepads stay mapped", sh(f"pidof {APP}").strip() == "" and mapped() and helpers() == 1, log())
    play("test.plain"); sh("logcat -c"); check("Play again: mapped by one new helper", mapped() and helpers() == 1, f"{helpers()} helpers, {log()}")
    adb("install", "-r", ROOT + "/app/build/outputs/apk/debug/app-debug.apk"); time.sleep(6); sh("logcat -c"); check("an update doesn't interrupt the game", mapped() and helpers() == 1, f"{helpers()} helpers, {log()}")
    key(HOME); time.sleep(22); check("it ends by itself after the game", helpers() == 0, helpers())
def test_shortcut():
    """Select and Start together take a picture for editing, but not by accident."""
    def both(seconds): [PADS.set(1, b, 1) for b in ("select", "start")]; time.sleep(seconds); [PADS.set(1, b, 0) for b in ("select", "start")]; time.sleep(.4)
    profile("test.plain", "start play\n" + BUTTON); play("test.plain"); [both(.15) for _ in range(4)]; time.sleep(1.5); check("short presses do nothing", count("^picture$") == 0 and "test.plain/" in screen(), log())
    both(1.3); both(1.3); time.sleep(3); check("holding both opens one editor", count("^picture$") == 1 and "EditActivity" in screen(), log()); key(BACK); time.sleep(1); check("B closes it", "GameActivity" in screen(), screen())
    profile("test.plain", "start play\npicture off\n" + BUTTON); play("test.plain"); both(1.5); time.sleep(1); check("it can be switched off", count("^picture$") == 0 and "test.plain/" in screen(), log())
def test_drag():
    """A button that is the mouse button: held, it drags with the right stick."""
    dev = lambda: re.search(r"(/dev/input/event\d+)\s+name:\s+\"CouchPad pointer\"", sh("getevent -pl 2>/dev/null"))[1]
    profile("test.plain", "start play\nbind L1 click\n" + BUTTON); play("test.plain"); q = subprocess.Popen(["adb", "-s", DEVICE, "shell", "getevent -lq " + dev()], stdout=subprocess.PIPE, text=True); time.sleep(.6)
    PADS.set(1, "l1", 1); time.sleep(.2); PADS.press(1, "rx", 30000, .5); PADS.set(1, "l1", 0); time.sleep(.3); q.kill(); got = []
    for w in (l.split() for l in q.stdout.read().splitlines()):
        what = w[2] if w[1].startswith("BTN") else "move" if w[1].startswith("REL") else ""
        if what and got[-1:] != [what]: got.append(what)
    check("pressed, moved, let go", got == ["DOWN", "move", "UP"], got)
    sh("logcat -c"); PADS.press(1, "x"); check("the other buttons still work", "300,800" in log("TESTAPP"), log())
def test_independent():
    """Opened apps don't depend on CouchPad."""
    profile("test.plain", BUTTON); play("test.plain"); pid = sh("pidof test.plain").strip(); check("its parent is Android's zygote", sh(f"ps -o PPID= -p {pid}").strip() in sh("pidof zygote64 zygote").split())
    key(HOME); time.sleep(1.5); page_again(); key(OK); time.sleep(3); check("a running app is resumed", count("plain created") == 0 and "test.plain" in screen(), log()); key(BACK); time.sleep(1); check("Back leads to CouchPad", APP in screen(), screen())
    play("test.plain"); pid = sh("pidof test.plain").strip(); sh(f"am force-stop {APP}"); until(lambda: helpers() == 0, 6); check("it stays when CouchPad is stopped", "test.plain" in screen() and sh("pidof test.plain").strip() == pid and helpers() == 0, screen())
def test_home():
    """Leaving for the home screen and another app."""
    profile("test.plain", BUTTON); play("test.plain"); key(HOME); time.sleep(2); check("the touchscreen is gone at home", "CouchPad" not in sh("getevent -pl 2>/dev/null")); sh("logcat -c; am force-stop test.process; am start -n test.process/test.app.Main"); time.sleep(22); check("the next app isn't started over when the session ends", count("process created") == 1, log()); check("no helper left", helpers() == 0)
def test_options():
    """Every option does what it says."""
    profile("test.plain", "start play\nstick 1 left 300 800 100\nstick 1 right 1850 800 100\n"); play("test.plain"); check("starts with the buttons", count("^mode play") == 1)
    with Touches() as t: PADS.press(1, "lx", 32767, .25); PADS.press(1, "dx", -1, .25); PADS.press(1, "rx", 32767, .25)
    check("joysticks follow both sticks and the D-pad, inside the screen", all(p in t.seen for p in ("400,800", "200,800", "1919,800")) and t.seen.count("up") == 3, t.seen)
    profile("test.plain", "start play\nspot 1 a 700 700\nbind A spot a toggle\n"); play("test.plain")
    with Touches() as t: PADS.press(1, "a")
    with Touches() as u: PADS.press(1, "a")
    check("a button stays pressed until pressed again", "up" not in t.seen and "up" in u.seen, f"{t.seen} {u.seen}")
    profile("test.plain", "menu remote\n" + BUTTON); play("test.plain"); sh("logcat -c"); PADS.press(1, "dy"); PADS.press(1, "a"); check("the D-pad works like a remote", count("focus 1") == 1 and count("clicked 1") == 1, log())
    profile("test.plain", "start play\nplayers one\nspot 1 a 700 700\nspot 2 a 50 50\nbind A spot a\n"); play("test.plain")
    with Touches() as t: PADS.press(2, "a"); PADS.press(1, "a")
    check("everyone is player 1", "50,50" not in t.seen and t.seen.count("up") == 2, t.seen)
    profile("test.plain", "mapping off\n"); play("test.plain", mapped=False); PADS.press(1, "dy"); check("mapping off: the app gets the gamepad", count("plain key") == 1 and helpers() == 0, log())
def test_approval():
    """Android's approval window: refused, answered after a while, and answered for good."""
    fresh(); page("test.plain"); key(OK); check("Play brings it up", until(lambda: "UsbDebuggingActivity" in screen())); key(BACK); time.sleep(3); check("refused", count("failed: failed_refused") == 1, log()); key(BACK)
    page("test.plain"); key(OK); until(lambda: "UsbDebuggingActivity" in screen()); time.sleep(7); check("it waits for an answer", "UsbDebuggingActivity" in screen()); approve(always=False); check("the game opens", until(lambda: "test.plain" in screen()), log())
    setup_approval(); sh(f"am force-stop {APP}"); play("test.plain"); check("approved for good", "test.plain" in screen(), screen())
def test_unanswered():
    """Another device's request was never answered, so Android shows no window for CouchPad."""
    fresh(); other = ask_as_another_device(); until(lambda: "UsbDebuggingActivity" in screen())
    page_again(); key(OK); time.sleep(6.5); check("CouchPad notices and says so", count("failed: failed_unseen") == 1, log())
    key(DOWN, OK); check("the game can still be opened", until(lambda: "test.plain" in screen()), screen()); other.close()
    restart(); check("after a restart, the window comes up again", setup_approval(), screen())
def test_private():
    """Another app can't find out what is in CouchPad."""
    sh("logcat -c; am start -n test.snoop/test.app.Main"); time.sleep(2.5); t = log(); check("nothing leaks", "LEAK" not in t and t.count("kept out") == 8 and "sees other processes: 0" in t, t)
    sh(f"am start -n {APP}/.ui.MainActivity"); time.sleep(1.5); d = sh(f"dumpsys activity {APP}"); check("the log is there for adb", "CouchPad log:" in d); check("without gamepad addresses", "uinput" not in d.split("CouchPad log:")[-1])
def test_memory():
    """Opening and closing screens again and again."""
    def views(): sh(f"run-as {APP} kill -10 $(pidof {APP})"); time.sleep(1.5); m = sh(f"dumpsys meminfo {APP}"); return tuple(int(re.search(k + r":\s+(\d+)", m)[1]) for k in ("Activities", "Views"))
    profile("test.plain", BUTTON); page("test.plain"); walk = lambda: [(key(DOWN, DOWN, OK), time.sleep(.3), key(BACK, DOWN, OK), time.sleep(.3), key(BACK, UP, UP, UP)) for _ in range(6)]
    walk(); a = views(); walk(); b = views(); check("no screens are left behind", b <= a, f"activities and views {a}, then {b}")
def test_pictures():
    """An app with a very large icon, 16 MB in memory."""
    sh(f"input keyevent {HOME}; am force-stop {APP}; am start -n {APP}/.ui.MainActivity"); time.sleep(3); check("it draws without the graphics chip, whose driver takes 50 MB on a Shield", sh(f"ps -T -p $(pidof {APP}) | grep -c RenderThread").strip() == "0")
    def used(screen): sh(f"input keyevent {HOME}; am force-stop {APP}; am start -n {APP}/.ui.MainActivity"); time.sleep(2); [key(k) for k in screen]; time.sleep(3); return int(re.search(r"Native Heap:\s+(\d+)", sh(f"dumpsys meminfo {APP}"))[1]) / 1024
    profile("test.plain"); sh(f"run-as {APP} rm -f files/profiles/test.heavy.conf"); before = used(()); add = used((RIGHT, OK)); check("adding a game doesn't keep the icons of all apps", "AddGame" in screen() and add - before < 4, f"{before:.1f} MB, then {add:.1f} MB")
    profile("test.heavy"); after = used(()); check("the list keeps a small copy", after - before < 4, f"{before:.1f} MB, then {after:.1f} MB"); sh(f"run-as {APP} rm -f files/profiles/test.heavy.conf")
    adb("push", WORK + "/apps/res/drawable-nodpi/icon.png", "/data/local/tmp/picture.png"); sh(f"chmod 644 /data/local/tmp/picture.png; run-as {APP} mkdir -p files/pictures; run-as {APP} cp /data/local/tmp/picture.png files/pictures/test.plain.png; rm /data/local/tmp/picture.png")
    sh(f"input keyevent {HOME}; am force-stop {APP}; am start -n {APP}/.ui.OpenEditor --es edit test.plain"); time.sleep(5); edit = int(re.search(r"Native Heap:\s+(\d+)", sh(f"dumpsys meminfo {APP}"))[1]) / 1024; check("a picture larger than the screen is shrunk for editing", "EditActivity" in screen() and edit - before < 11, f"{before:.1f} MB, then {edit:.1f} MB"); sh(f"run-as {APP} rm -f files/pictures/test.plain.png")
TESTS = {n[5:]: f for n, f in list(globals().items()) if n.startswith("test_")}; TESTS["unanswered"] = TESTS.pop("unanswered")   # last, because it restarts the emulator

def ask_as_another_device():
    """A login with an unknown key, which makes Android ask. Returns the open connection."""
    adb("forward", "tcp:15590", "tcp:5555"); n = int.from_bytes(os.urandom(256), "big") | 1 | 1 << 2047; little = lambda v, k: (v % (1 << 8 * k)).to_bytes(k, "little")
    public = base64.b64encode(struct.pack("<II", 64, -pow(n, -1, 1 << 32) % (1 << 32)) + little(n, 256) + little(pow(2, 4096, n), 256) + struct.pack("<I", 65537)) + b" another@device\0"
    message = lambda c, a, b, d: struct.pack("<6I", c, a, b, len(d), sum(d), c ^ 0xffffffff) + d; s = socket.create_connection(("127.0.0.1", 15590))
    for m in (message(0x4e584e43, 1 << 24, 1 << 18, b"host::x\0"), message(0x48545541, 2, 0, os.urandom(256)), message(0x48545541, 3, 0, public)): s.sendall(m); time.sleep(.4)
    return s

# ---------- commands ----------
def sdk(tool): return sorted(glob.glob(f"{SDK}/build-tools/*/{tool}"))[-1]
def run(*a, **k): subprocess.run(a, check=True, env=ENV, **k)
def install(name):
    r = adb("install", "-r", f"{WORK}/apps/{name}.apk")
    if r.returncode: sys.exit(r.stdout + r.stderr)
def build_apps():
    """One app per behaviour: name, attributes of the application, of the screen, and what else goes into the manifest."""
    d = WORK + "/apps"; os.makedirs(d + "/classes", exist_ok=True); platform = sorted(glob.glob(SDK + "/platforms/android-*/android.jar"))[-1]; java = os.environ.get("JAVA_HOME", ""); bin_ = java + "/bin/" if java else ""
    run(bin_ + "javac", "-nowarn", "--release", "11", "-cp", platform, "-d", d + "/classes", ROOT + "/tools/testapp/Main.java", stderr=subprocess.DEVNULL); run(sdk("d8"), "--min-api", "30", "--lib", platform, "--output", d, *glob.glob(d + "/classes/test/app/*.class"))
    if not os.path.exists(d + "/key"): run(bin_ + "keytool", "-genkeypair", "-keystore", d + "/key", "-storepass", "testtest", "-keypass", "testtest", "-alias", "t", "-keyalg", "RSA", "-validity", "9999", "-dname", "CN=test", stderr=subprocess.DEVNULL)
    side = 2048; line = lambda y: b"\0" + bytes(v for x in range(side) for v in (x & 255, y & 255, 90, 255)); part = lambda t, b: struct.pack(">I", len(b)) + t + b + struct.pack(">I", zlib.crc32(t + b))
    os.makedirs(d + "/res/drawable-nodpi", exist_ok=True); open(d + "/res/drawable-nodpi/icon.png", "wb").write(b"\x89PNG\r\n\x1a\n" + part(b"IHDR", struct.pack(">2I5B", side, side, 8, 6, 0, 0, 0)) + part(b"IDAT", zlib.compress(b"".join(map(line, range(side))), 1)) + part(b"IEND", b"")); run(sdk("aapt2"), "compile", "--dir", d + "/res", "-o", d + "/res.zip")
    private = '<permission android:name="test.PRIVATE" android:protectionLevel="signature"/>'; sees = f'<queries><package android:name="{APP}"/></queries><uses-permission android:name="android.permission.FOREGROUND_SERVICE"/>'
    for name, app, act, more in (("plain", "", "", ""), ("process", "", 'android:process=":game"', ""), ("renamed", 'android:process="another.name"', "", ""), ("private", "", 'android:permission="test.PRIVATE"', private), ("removed", "", "", ""), ("snoop", "", "", sees), ("heavy", 'android:icon="@drawable/icon"', "", "")):
        open(d + "/AndroidManifest.xml", "w").write(f'<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="test.{name}" android:versionCode="1" android:versionName="1"><uses-sdk android:minSdkVersion="30" android:targetSdkVersion="34"/>{more}<application android:label="Test {name}" {app}><activity android:name="test.app.Main" android:exported="true" {act}><intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LEANBACK_LAUNCHER"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter></activity></application></manifest>')
        raw = f"{d}/{name}.raw"; run(sdk("aapt2"), "link", "-o", raw, "-I", platform, "--manifest", d + "/AndroidManifest.xml", *([d + "/res.zip"] if name == "heavy" else [])); run("zip", "-q", "-j", raw, d + "/classes.dex"); run(sdk("zipalign"), "-f", "4", raw, f"{d}/{name}.apk"); os.remove(raw); run(sdk("apksigner"), "sign", "--ks", d + "/key", "--ks-pass", "pass:testtest", f"{d}/{name}.apk")
def start():
    os.makedirs(WORK + "/avd", exist_ok=True); manager = sorted(glob.glob(SDK + "/cmdline-tools/*/bin/avdmanager"))[-1]
    if not os.path.exists(WORK + "/avd/couchpad_tv.avd"):
        run(manager, "create", "avd", "-n", "couchpad_tv", "-k", IMAGE, "-d", "tv_1080p", "--path", WORK + "/avd/couchpad_tv.avd", input="no\n", text=True, stdout=subprocess.DEVNULL)
        f = WORK + "/avd/couchpad_tv.avd/config.ini"; t = open(f).read(); t = re.sub(r"(?m)^hw.ramSize=.*", "hw.ramSize=3072", t); t = re.sub(r"(?m)^disk.dataPartition.size=.*", "disk.dataPartition.size=6G", t); open(f, "w").write(t)
    # Without Vulkan, which hangs Unity games in the emulator.
    subprocess.Popen([SDK + "/emulator/emulator", "-avd", "couchpad_tv", "-port", str(PORT), "-gpu", "host", "-feature", "-Vulkan", "-no-snapshot", "-no-boot-anim", "-no-window", "-no-audio"], env=ENV, stdout=open(WORK + "/emulator.log", "w"), stderr=subprocess.STDOUT, start_new_session=True)
    time.sleep(8)
    booted(); print("started")
def booted():
    if not until(lambda: sh("getprop sys.boot_completed").strip() == "1", 150): sys.exit("the emulator didn't start, see " + WORK + "/emulator.log")
    time.sleep(5)
def restart():
    global PADS; PADS.close(); adb("reboot"); time.sleep(12); booted(); PADS = Pads()
def setup_approval():
    sh(f"input keyevent {HOME}; am force-stop {APP}; am start -n {APP}/.ui.MainActivity"); time.sleep(3); key(OK)
    if approve(): time.sleep(2)
    return "SetupActivity" in screen() and "UsbDebugging" not in screen()
def setup():
    run(ROOT + "/gradlew", "-q", "assembleDebug", cwd=ROOT); build_apps(); r = adb("install", "-r", ROOT + "/app/build/outputs/apk/debug/app-debug.apk")
    if r.returncode: sys.exit(r.stdout + r.stderr)
    for n in ("plain", "process", "renamed", "private", "snoop", "heavy"): install(n)
    fresh(); print("ready" if setup_approval() else "CouchPad wasn't approved, on screen: " + screen())
def test(names):
    global PADS; PADS = Pads()
    try:
        for n in names or TESTS: print(f"{n}: {TESTS[n].__doc__.strip()}"); TESTS[n]()
    finally: PADS.close(); key(HOME)
    print(f"{len(failures)} failed" if failures else "all passed"); sys.exit(bool(failures))
def stop(): adb("emu", "kill"); time.sleep(4); subprocess.run(["rm", "-rf", WORK + "/avd"])

if __name__ == "__main__":
    command, rest = (sys.argv[1] if len(sys.argv) > 1 else ""), sys.argv[2:]
    if command == "start": start()
    elif command == "setup": setup()
    elif command == "test" and all(n in TESTS for n in rest): test(rest)
    elif command == "shot" and rest: open(rest[0], "wb").write(subprocess.run(["adb", "-s", DEVICE, "exec-out", "screencap -p"], capture_output=True).stdout)
    elif command == "stop": stop()
    else: sys.exit(__doc__ + "\nTests: " + " ".join(TESTS))
