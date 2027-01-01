"""Local RC smoke fixture. adb reverse tcp:18780 tcp:18780, then open http://127.0.0.1:18780/ in Preview."""
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from time import sleep

PAGE = b"""<!doctype html><meta name=viewport content="width=device-width">
<style>button{padding:12px;margin:3px}body{font:16px sans-serif}</style>
<button onclick="start('steady')">Steady</button><button onclick="start('burst')">Burst</button>
<button onclick="start('slow')">Slow</button><button onclick="start('sse')">SSE</button>
<p id="status">Ready</p>
<button onclick="start('pressure')">Pressure</button><button onclick="start('soak')">Soak</button>
<button onclick="start('store')">Store</button><button onclick="start('ws')">WS</button>
<script>
const label=document.getElementById('status');
async function start(mode) {
  label.textContent='Running '+mode;
  const before=performance.now();
  if(mode==='store'){
    document.cookie='rc=fixture; Path=/';
    localStorage.setItem('rc-local','local-value');
    sessionStorage.setItem('rc-session','session-value');
    label.textContent='Storage ready';
    addEventListener('pagehide',()=>{
      document.cookie='rc=; Max-Age=0; Path=/';
      localStorage.removeItem('rc-local');
      sessionStorage.removeItem('rc-session');
    },{once:true});
    return;
  }
  if(mode==='ws'){
    const ws=new WebSocket('ws://127.0.0.1:18781');
    ws.onopen=()=>ws.send('rc-test');
    ws.onmessage=e=>{label.textContent=e.data;if(e.data==='echo 199')ws.close()};
    ws.onerror=()=>label.textContent='WS error';
    return;
  }
  if(mode==='sse'){
    const es=new EventSource('/events');
    es.onmessage=e=>{label.textContent='SSE '+e.lastEventId;if(e.lastEventId==='1199')es.close()};
    return;
  }
  let completed=0,failed=0;
  async function get(n){
    try{let r=await fetch('/'+mode+'?n='+n);let t=await r.text();if(!t.startsWith('ok'))throw Error();completed++}
    catch(e){failed++}
  }
  if(mode==='slow')await get(1);
  if(mode==='burst')await Promise.all(Array.from({length:240},(_,i)=>get(i)));
  if(mode==='pressure')await Promise.all(Array.from({length:480},(_,i)=>get(i)));
  if(mode==='steady'||mode==='soak')for(let j=0;j<(mode==='soak'?600:40);j++){
    await Promise.all(Array.from({length:12},(_,i)=>get(j*12+i)));
    for(let i=0;i<20;i++)console.log('Batch '+j+' item '+i);
    label.textContent='Batch '+(j+1);
    await new Promise(r=>setTimeout(r,120));
  }
  label.textContent=mode+' '+completed+' OK / '+failed+' failed / '+Math.round(performance.now()-before)+' ms';
}
</script>"""


class Handler(BaseHTTPRequestHandler):
    protocol_version = 'HTTP/1.1'

    def log_message(self, *args):
        pass

    def do_GET(self):
        path = self.path.split('?')[0]
        if path == '/slow':
            sleep(5)
        if path in ('/burst', '/pressure'):
            sleep(.04)
        self.send_response(200)
        self.send_header('Cache-Control', 'no-store')
        if path == '/events':
            self.send_header('Content-Type', 'text/event-stream')
            self.send_header('Connection', 'close')
            self.end_headers()
            self.close_connection = True
            try:
                for n in range(1200):
                    self.wfile.write(('id: %d\ndata: ' % n).encode()+b'x'*1024+b'\n\n')
                    sleep(.025)
            except OSError:
                pass
            return
        data = PAGE if path == '/' else b'ok'+b'x'*(32768 if path in ('/steady', '/soak') else 256)
        self.send_header('Content-Type', 'text/html' if path == '/' else 'text/plain')
        self.send_header('Content-Length', str(len(data)))
        self.end_headers()
        self.wfile.write(data)


if __name__ == '__main__':
    ThreadingHTTPServer(('127.0.0.1', 18780), Handler).serve_forever()
