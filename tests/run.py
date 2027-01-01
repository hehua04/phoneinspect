"""Run Android-independent checks against the production classes, without a device."""
from pathlib import Path
from subprocess import run
from tempfile import TemporaryDirectory
import os

root = Path(__file__).resolve().parents[1]
android = root / "sdk/platforms/android-35/android.jar"
stubs = {
    "WebResourceResponse": """package android.webkit;
        public class WebResourceResponse {
            private final int status;
            private final java.io.InputStream data;
            public WebResourceResponse(String mime, String encoding, int status, String reason,
                    java.util.Map<String,String> headers, java.io.InputStream data) {
                this.status=status; this.data=data;
            }
            public int getStatusCode(){return status;}
            public java.io.InputStream getData(){return data;}
        }""",
    "BaseAdapter": "package android.widget; public class BaseAdapter {public void notifyDataSetChanged(){}}",
    "Looper": "package android.os; public class Looper {public static Looper getMainLooper(){return null;}}",
    "Handler": """package android.os;
        public class Handler {
            public Handler(Looper l){}
            public void removeCallbacks(Runnable task){}
            public boolean post(Runnable task){task.run();return true;}
            public boolean postDelayed(Runnable task,long delay){return post(task);}
        }""",
}

with TemporaryDirectory() as directory:
    out = Path(directory)
    for name, body in stubs.items():
        (out / (name + ".java")).write_text(body, encoding="utf8")
    cp = os.pathsep.join(map(str, [out, android, root / "libs/*"]))
    # Compile production against the real SDK. Only shadow Android classes at runtime.
    compile_cmd = ["javac", "-encoding", "UTF-8", "-source", "8", "-target", "8",
                   "-nowarn", "-cp", cp, "-d", out]
    run([*compile_cmd, *(root / "app/java").rglob("*.java"), root / "tests/Regression.java"], check=True)
    run([*compile_cmd, *out.glob("*.java")], check=True)
    run(["java", "-cp", cp, "com.phoneinspect.Regression"], check=True)
