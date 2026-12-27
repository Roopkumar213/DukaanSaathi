"""Local CPU speech recognition. Bind only to loopback, never persist audio."""
import sys, json, threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import numpy as np
from faster_whisper import WhisperModel

model = WhisperModel(sys.argv[1], device="cpu", compute_type="int8", cpu_threads=1,
                     num_workers=1, local_files_only=True)
slots = threading.BoundedSemaphore(2)

class Speech(BaseHTTPRequestHandler):
    def log_message(self,*args):
        pass

    def do_POST(self):
        lang = self.path.removeprefix("/transcribe/")
        if lang not in ("te","en","hi","auto"):
            return self.send_error(404)
        size = self.headers.get("Content-Length","")
        if not size.isdecimal() or not 3200 <= int(size) <= 896000 or int(size)%2:
            return self.send_error(400)
        if not slots.acquire(False):
            return self.send_error(503)
        try:
            self.connection.settimeout(4)
            audio=np.frombuffer(self.rfile.read(int(size)),dtype="<i2").astype(np.float32)/32768
            segments,_=model.transcribe(audio,language=None if lang=="auto" else lang,
                    initial_prompt={"te":"దుకాణంలో సరుకుల నిల్వ, ధర, బాకీ, నగదు, చిల్లర.", "hi":"दुकान में सामान, कीमत, उधार, नकद, रुपये।"}.get(lang), beam_size=1,temperature=0,condition_on_previous_text=False,
                    without_timestamps=True,max_new_tokens=160)
            parts=list(segments)
            usable=all(s.avg_logprob>=-1 and s.no_speech_prob<0.65 and s.compression_ratio<2.4 for s in parts)
            text=" ".join(s.text.strip() for s in parts) if usable else ""
            body=json.dumps({"text":text}).encode()
            self.send_response(200)
            self.send_header("Content-Type","application/json")
            self.send_header("Content-Length",str(len(body)))
            self.end_headers()
            self.wfile.write(body)
        finally:
            slots.release()

httpd=ThreadingHTTPServer(("127.0.0.1",18767),Speech)
print("ready",flush=True)
httpd.serve_forever()
