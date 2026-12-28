# Stands in for the mod's launcher: a Qt window with a style sheet, a button, a background thread that reads files, and HTTPS
import sys, time, traceback
log = open(r"G:\qt.txt", "w", buffering=1)
def say(*a): print(*a, file=log, flush=True)
try:
    say("Python", sys.version.split()[0])
    from PyQt6.QtCore import QTimer, QThread, pyqtSignal, QT_VERSION_STR, Qt
    from PyQt6.QtWidgets import QApplication, QWidget, QLabel, QPushButton, QVBoxLayout, QProgressBar
    from PyQt6.QtNetwork import QSslSocket
    say("Qt", QT_VERSION_STR)
    app = QApplication(sys.argv)
    say("Platform", app.platformName(), "screen", app.primaryScreen().size().width(), app.primaryScreen().size().height())
    say("TLS backends", QSslSocket.availableBackends(), "active", QSslSocket.activeBackend())
    class Scan(QThread):
        done = pyqtSignal(int, float)
        def run(self):
            import hashlib, pathlib
            start, count = time.time(), 0
            for f in pathlib.Path(sys.prefix).rglob("*.py"):
                hashlib.md5(f.read_bytes()).hexdigest(); count += 1
                if count == 1500: break
            self.done.emit(count, time.time() - start)
    class Web(QThread):
        done = pyqtSignal(str)
        def run(self):
            import urllib.request
            try: self.done.emit(str(urllib.request.urlopen("https://pypi.org/simple/pip/", timeout=20).status))
            except Exception as e: self.done.emit(repr(e))
    w = QWidget(); w.setWindowTitle("Launcher"); w.resize(900, 560)
    w.setStyleSheet("QWidget{background:#12283c;color:#d9b45b;font-size:22px} QPushButton{border:2px solid #d9b45b;border-radius:12px;padding:14px} QPushButton:hover{background:#345}")
    box = QVBoxLayout(w); label = QLabel("Checking files..."); bar = QProgressBar(); bar.setRange(0, 0); button = QPushButton("Update")
    for x in (label, bar, button): box.addWidget(x)
    button.clicked.connect(lambda: (say("Button clicked"), label.setText("Clicked")))
    w.show(); say("Window shown")
    scan = Scan(); scan.done.connect(lambda n, s: (say("Scan", n, "files in", round(s, 1), "s"), label.setText(f"{n} files checked"), bar.setRange(0, 1), bar.setValue(1))); scan.start()
    web = Web(); web.done.connect(lambda s: say("HTTPS", s)); web.start()
    ticks = [0]
    def tick():
        ticks[0] += 1
        if ticks[0] == 3: w.grab().save(r"G:\qt.png"); say("Picture saved")
    t = QTimer(); t.timeout.connect(tick); t.start(1000)
    QTimer.singleShot(int(sys.argv[1]) * 1000 if len(sys.argv) > 1 else 40000, app.quit)
    say("Loop", app.exec())
except Exception:
    say(traceback.format_exc())
