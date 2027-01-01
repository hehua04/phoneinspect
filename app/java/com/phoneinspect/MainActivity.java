package com.phoneinspect;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.SslErrorHandler;
import android.webkit.ValueCallback;
import android.webkit.WebBackForwardList;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebStorage;
import android.widget.AdapterView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends Activity {

    private static final int C_BG = 0xFF0F1115;
    private static final int C_SURF = 0xFF191C22;
    private static final int C_LINE = 0xFF2A2F38;
    private static final int C_TEXT = 0xFFE6E8EB;
    private static final int C_DIM = 0xFF8B929E;
    private static final int C_ACC = 0xFF4C8DFF;

    private static final int REQ_EXPORT_SAVE = 1001;
    private static final String STATE_PENDING_EXPORT = "pendingExport";
    private static final int TAB_PERF = 5, TAB_LAB = 6, TAB_STORAGE = 7;
    private StorageView storage;
    private TextView tabStorage;
    private LabView lab;
    private TextView tabLab;

    private static final String JS =
            "(function(){if(window.__PI__)return;window.__PI__=1;"
            + "try{var mc=document.createElement('meta');mc.name='color-scheme';mc.content='light';"
            + "(document.head||document.documentElement).appendChild(mc);"
            + "document.documentElement.style.colorScheme='light';}catch(e){}"
            + "var send=function(l,a){try{var o=[];for(var i=0;i<a.length;i++){var v=a[i];"
            + "try{o.push(v!==null&&typeof v==='object'?JSON.stringify(v):String(v));}catch(e){o.push(String(v));}}"
            + "PI.log(l,o.join(' '));}catch(e){}};"
            + "var m=['log','info','warn','error','debug'];"
            + "for(var i=0;i<m.length;i++){(function(k){var f=console[k];"
            + "console[k]=function(){send(k,arguments);if(f)f.apply(console,arguments);};})(m[i]);}"
            + "window.addEventListener('error',function(e){"
            + "send('error',['未捕获: '+e.message+' @ '+(e.filename||'')+':'+(e.lineno||0)]);});"
            + "window.addEventListener('unhandledrejection',function(e){"
            + "send('error',['Promise: '+e.reason]);});"
            + "window.__pi_fmt=function(r){if(r===undefined)return 'undefined';"
            + "try{return typeof r==='string'?r:JSON.stringify(r);}catch(e){return String(r);}};"
            + "var ov=null,lastEl=null,sx=0,sy=0,moved=false;"
            + "function ovl(){if(!ov){ov=document.createElement('div');"
            + "ov.style.cssText='position:fixed;left:0;top:0;width:0;height:0;pointer-events:none;"
            + "z-index:2147483647;border:2px solid #4C8DFF;background:rgba(76,141,255,0.18);"
            + "display:none;box-sizing:border-box';document.documentElement.appendChild(ov);}return ov;}"
            + "function clearPick(){lastEl=null;if(ov){ov.remove();ov=null;}}"
            + "function draw(){if(!window.__PI_PICK||!lastEl)return;"
            + "if(!lastEl.isConnected){clearPick();return;}"
            + "var o=ovl();var r=lastEl.getBoundingClientRect();"
            + "o.style.display='block';o.style.left=r.left+'px';o.style.top=r.top+'px';"
            + "o.style.width=r.width+'px';o.style.height=r.height+'px';}"
            + "function clean(s,n){return (s||'').replace(/\\s+/g,' ').trim().slice(0,n);}"
            + "function cls(el){var c=el.className;"
            + "return typeof c==='string'?(c.trim().split(/\\s+/)[0]||''):'';}"
            + "function path(el){var p=[],n=el,i=0;while(n&&n.nodeType===1&&i<5){"
            + "var s=n.tagName.toLowerCase();"
            + "if(n.id){p.unshift(s+'#'+n.id);break;}"
            + "var c=cls(n);if(c)s+='.'+c;"
            + "var par=n.parentNode;"
            + "if(par){var idx=1,sib=par.firstElementChild;while(sib&&sib!==n){"
            + "if(sib.tagName===n.tagName)idx++;sib=sib.nextElementSibling;}"
            + "if(idx>1)s+=':nth-of-type('+idx+')';}"
            + "p.unshift(s);n=n.parentNode;i++;}return p.join(' > ');}"
            + "function pick(x,y){var el=document.elementFromPoint(x,y);if(!el)return;"
            + "lastEl=el;draw();var r=el.getBoundingClientRect();var cs=getComputedStyle(el);"
            + "var o={tag:el.tagName.toLowerCase(),id:el.id||'',"
            + "cls:(typeof el.className==='string'?el.className:''),"
            + "path:path(el),text:clean(el.textContent,120),"
            + "rect:Math.round(r.left)+','+Math.round(r.top)+','+Math.round(r.width)+'x'+Math.round(r.height),"
            + "display:cs.display,position:cs.position,color:cs.color,bg:cs.backgroundColor,"
            + "fontSize:cs.fontSize,fontWeight:cs.fontWeight,margin:cs.margin,padding:cs.padding,"
            + "border:cs.borderTopWidth+' '+cs.borderTopStyle+' '+cs.borderTopColor,"
            + "zIndex:cs.zIndex,overflow:cs.overflow,opacity:cs.opacity};"
            + "PI.element(JSON.stringify(o));}"
            + "document.addEventListener('touchstart',function(e){if(!window.__PI_PICK)return;"
            + "try{var ae=document.activeElement;if(ae&&ae.blur)ae.blur();}catch(x){}"
            + "var t=e.touches[0];sx=t.clientX;sy=t.clientY;moved=false;},true);"
            + "document.addEventListener('touchmove',function(e){if(!window.__PI_PICK)return;"
            + "var t=e.touches[0];if(Math.abs(t.clientX-sx)>10||Math.abs(t.clientY-sy)>10)moved=true;},true);"
            + "document.addEventListener('touchend',function(e){if(!window.__PI_PICK)return;"
            + "if(moved)return;var t=e.changedTouches[0];e.preventDefault();e.stopPropagation();"
            + "pick(t.clientX,t.clientY);},true);"
            + "document.addEventListener('click',function(e){if(!window.__PI_PICK)return;"
            + "e.preventDefault();e.stopPropagation();e.stopImmediatePropagation();},true);"
            + "window.__PI_PICK=false;"
            + "window.__PI_SETPICK=function(on){window.__PI_PICK=!!on;"
            + "if(!on){window.removeEventListener('scroll',draw,true);"
            + "window.removeEventListener('resize',draw,true);clearPick();return;}"
            + "window.addEventListener('scroll',draw,true);window.addEventListener('resize',draw,true);"
            + "try{var ae=document.activeElement;if(ae&&ae.blur)ae.blur();}catch(x){}};"
            + "window.addEventListener('pagehide',function(){window.__PI_SETPICK(false);});"
            + "window.__PI_DOM=function(ticket){var s='';"
            + "try{s=document.documentElement.outerHTML||'';}catch(e){s='';}"
            + "var total=s.length;var MAX=800000;"
            + "if(s.length>MAX){s=s.substring(0,MAX)+'\\n\\n<!-- 已截断，实际 '+total+' 字符 -->';}"
            + "var SZ=60000;"
            + "for(var i=0;i<s.length;){var end=Math.min(i+SZ,s.length);"
            + "var c=s.charCodeAt(end-1);if(end<s.length&&c>=55296&&c<=56319)end--;"
            + "PI.domChunk(ticket,s.substring(i,end));i=end;}"
            + "PI.domDone(ticket,location.href);};"
            + "try{if(typeof PerformanceObserver!=='undefined'){window.__PI_CLS=0;"
            + "try{new PerformanceObserver(function(l){var e=l.getEntries();"
            + "if(e&&e.length)window.__PI_LCP=e[e.length-1].startTime;})"
            + ".observe({type:'largest-contentful-paint',buffered:true});}catch(x){}"
            + "try{new PerformanceObserver(function(l){var e=l.getEntries();"
            + "for(var i=0;i<e.length;i++){var q=e[i];"
            + "if(!q.hadRecentInput)window.__PI_CLS+=q.value;}})"
            + ".observe({type:'layout-shift',buffered:true});}catch(x){}}"
            + "}catch(x){}"
            // 只保留最慢的 5 个任务和 10 个交互，避免长页面持续占用内存。
            + "var tasks=null,slow=[],lo=Infinity,hi=0,events=false;"
            + "function watch(type,add){"
            + "try{"
            + "var types=PerformanceObserver.supportedEntryTypes;"
            + "if(!types||types.indexOf(type)<0)return false;"
            + "var opts={type:type,buffered:true};"
            + "if(type==='event')opts.durationThreshold=16;"
            + "new PerformanceObserver(function(list){list.getEntries().forEach(add);}).observe(opts);"
            + "return true;"
            + "}catch(e){return false;}"
            + "}"
            + "function descending(a,b){return b[0]-a[0];}"
            + "if(watch('longtask',function(e){"
            + "var d=e.duration;if(!(d>=50))return;"
            + "tasks.count++;tasks.total+=d;tasks.block+=d-50;"
            + "tasks.top.push([d,e.startTime,e.name]);tasks.top.sort(descending);tasks.top.length=Math.min(5,tasks.top.length);"
            + "}))tasks={count:0,total:0,block:0,top:[]};"
            + "function interaction(e){"
            + "var id=e.interactionId;if(!id||!(e.duration>0))return;"
            + "lo=Math.min(lo,id);hi=Math.max(hi,id);"
            + "for(var i=0;i<slow.length;i++)if(slow[i][1]===id){"
            + "if(slow[i][0]>=e.duration)return;slow.splice(i,1);break;}"
            + "slow.push([e.duration,id,e.name,e.startTime]);slow.sort(descending);"
            + "if(slow.length>10)slow.pop();"
            + "}"
            + "if(window.PerformanceEventTiming&&'interactionId' in window.PerformanceEventTiming.prototype){"
            + "events=watch('event',interaction);if(events)watch('first-input',interaction);}"
            + "window.__PI_runtime=function(o){"
            + "o.tasks=tasks;if(!events)return;"
            + "var count=window.performance.interactionCount;"
            + "o.estimated=typeof count!=='number';"
            + "o.interactions=o.estimated?(hi?Math.round((hi-lo)/7)+1:0):count;"
            + "if(slow.length)o.inp=slow[Math.min(slow.length-1,Math.floor(o.interactions/50))];"
            + "};"
            + "})();";

    /** 读取页面 Performance API；采集时随脚本一起下发给页面 */
    private static final String PERF_JS =
            "window.__PI_PERF=function(){var o={t:Date.now(),res:[]};try{"
            + "if(window.__PI_runtime)window.__PI_runtime(o);"
            + "function phases(e){return [e.domainLookupStart,e.domainLookupEnd,e.connectStart,e.secureConnectionStart,e.connectEnd,e.requestStart,e.responseStart,e.responseEnd];}"
            + "var nt=window.performance||{};"
            + "var nav=nt.getEntriesByType?nt.getEntriesByType('navigation'):[];"
            + "var n=nav&&nav.length?nav[0]:null;"
            + "if(n){o.doc=phases(n);o.ttfb=n.responseStart;o.di=n.domInteractive;"
            + "o.dcl=n.domContentLoadedEventEnd;"
            + "o.load=(n.loadEventEnd||0)>0?n.loadEventEnd:0;o.re=n.responseEnd||0;"
            + "o.origin=nt.timeOrigin||(Date.now()-(nt.now?nt.now():0));}"
            + "else if(nt.timing){var t=nt.timing;var s=t.navigationStart||0;o.origin=s;"
            + "o.ttfb=t.responseStart-s;o.di=t.domInteractive-s;"
            + "o.dcl=t.domContentLoadedEventEnd-s;"
            + "o.load=(t.loadEventEnd>0)?t.loadEventEnd-s:0;"
            + "o.re=t.responseEnd?t.responseEnd-s:0;}"
            + "var p=nt.getEntriesByType?nt.getEntriesByType('paint'):[];"
            + "for(var i=0;i<p.length;i++){"
            + "if(p[i].name==='first-contentful-paint')o.fcp=p[i].startTime;}"
            + "o.lcp=window.__PI_LCP||0;"
            + "o.cls=(typeof window.__PI_CLS==='number')?window.__PI_CLS:-1;"
            + "var r=nt.getEntriesByType?nt.getEntriesByType('resource'):[];o.total=r.length;"
            + "var cap=Math.min(r.length,300);for(var j=0;j<cap;j++){var e=r[j];"
            + "if(!e||!e.name||e.name.indexOf('http')!==0)continue;"
            + "o.res.push([e.name,e.initiatorType||'',e.startTime||0,e.duration||0,"
            + "e.transferSize||0,e.encodedBodySize||0,e.decodedBodySize||0,phases(e)]);}"
            + "}catch(e){o.err=String(e);}return JSON.stringify(o);};";

    private static final String HOME =
            "<html><head><meta name=viewport content='width=device-width,initial-scale=1'>"
            + "<style>body{margin:0;background:#0F1115;color:#E6E8EB;padding:26px 22px;"
            + "font-family:-apple-system,'Noto Sans SC',sans-serif}"
            + "h1{font-size:20px;margin:0 0 6px;font-weight:600}"
            + ".sub{color:#8B929E;font-size:13px;line-height:1.7;margin:0 0 20px}"
            + ".card{background:#191C22;border:1px solid #2A2F38;border-radius:12px;"
            + "padding:14px 16px;margin-bottom:10px}"
            + ".t{color:#4C8DFF;font-size:13px;font-weight:600;margin-bottom:5px}"
            + ".d{color:#8B929E;font-size:12px;line-height:1.7}"
            + "b{color:#3FD07A;font-weight:600}</style></head><body>"
            + "<h1>PhoneInspect</h1>"
            + "<p class=sub>在地址栏输入网址，下方面板会实时列出每个请求的状态码、耗时与完整响应头。</p>"
            + "<div class=card><div class=t>CDP · 实验</div><div class=d>先点 CDP 再打开网页。"
            + "直连本机 WebView 查看 POST、Blob、WebSocket、SSE、CORS 和耗时，不重发。请求体可能包含敏感信息，默认不导出。</div></div>"
            + "<div class=card><div class=t>拦截 GET</div><div class=d>原生层重发 GET 请求，可以看到 "
            + "<b>状态码、全部响应头、Set-Cookie、重定向链</b>。排查接口问题用这个。</div></div>"
            + "<div class=card><div class=t>仅记录</div><div class=d>只记录 URL 和请求头，不改动真实流量。"
            + "页面表现异常时切到它对照。</div></div>"
            + "<div class=card><div class=t>关闭</div><div class=d>完全等同普通浏览器，"
            + "用于确认问题是否由拦截本身引起。</div></div>"
            + "<div class=card><div class=t>控制台</div><div class=d>自动注入钩子，捕获 console、"
            + "未捕获异常与 Promise 拒绝；底部输入框可直接在页面里执行 JS。</div></div>"
            + "<div class=card><div class=t>元素</div><div class=d>点「开始拾取」后点页面元素，"
            + "看标签、选择器路径、尺寸和关键样式，高亮框跟随滚动。</div></div>"
            + "<div class=card><div class=t>源码</div><div class=d>「原文」是服务器返回的原始字节，"
            + "「DOM」是 JS 执行后的序列化结果，两者对照能看出页面被改了什么。</div></div>"
            + "<div class=card><div class=t>性能</div><div class=d>页面里程碑（TTFB / DCL / load / "
            + "FCP / LCP / CLS）、资源瀑布与分类汇总；拦截模式下每条请求还有 "
            + "<b>DNS / 连接 / TLS / 首字节 / 下载</b> 的分阶段耗时。</div></div>"
            + "</body></html>";

    private WebView web;
    private EditText urlBar;
    private LinearLayout panel;

    private TextView tabNet, tabLog, tabElem, tabSrc, tabInfo, tabPerf;
    private TextView btnPick;
    private TextView elemText, chipRaw, chipDom, infoBody, expand;
    private CodeReader rawReader, domReader;
    private boolean expanded;
    private View panelSpace;
    private Detail detail;
    private LinearLayout logView, elementView, sourceView;
    private LinearLayout netView;
    private View infoView;
    private View perfView;
    private TextView perfSummary;
    private PerfWaterfallView waterfall;
    private String perfReport = "";
    private long pageStartNano = 0;
    private int pageStartId = 0;
    private ListView netList, logList;
    private EditText evalInput;
    private PanelAdapter netAdapter, logAdapter;

    private TextView[] modeChip;
    private TextView[] protoChip;

    private final Runnable refreshListener = this::refreshCounts;
    private long lastNetRevision = -1, lastLogRevision = -1;
    private static boolean crashHandlerInstalled;

    private final Net.Store store = Net.Store.get();
    private CdpNetwork cdp;
    private boolean cdpReady;
    private int cdpSession;
    private Runnable pendingNavigation;
    private volatile int mode = Net.MODE_INTERCEPT;
    private volatile int proto = Net.PROTO_AUTO;
    private int tab = PanelAdapter.TAB_NET;
    private boolean pickOn = false;
    private boolean srcDom = false;
    private boolean imeOpen = false;
    private boolean panelOn = true;
    // 页面 CSP 的 script-src 不含 'unsafe-eval' 时，页面里的 eval() 会被拦。
    // 每换一次文档重新探测，避免上一个站点的结论串到下一个站点。
    private boolean evalCspBlocked = false;
    /** 仅保存缓存文件名，导出正文可能超过 Activity 状态的大小限制。 */
    private String pendingExportName;
    private View rootView;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (b != null) pendingExportName = b.getString(STATE_PENDING_EXPORT);
        installCrashHandler(getApplicationContext());
        // 自己就是调试工具，开着让 chrome://inspect 也能接进来做对照
        WebView.setWebContentsDebuggingEnabled(true);

        getWindow().setStatusBarColor(C_BG);
        getWindow().setNavigationBarColor(C_BG);
        getWindow().setBackgroundDrawable(new ColorDrawable(C_BG));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(C_BG);
        FrameLayout stage = new FrameLayout(this);
        stage.addView(root, full());
        setContentView(stage);
        rootView = stage;

        root.addView(buildBar(), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(52)));
        root.addView(buildModeRow(), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(42)));

        web = new WebView(this);
        setupWeb();
        root.addView(web, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        panel = buildPanel();
        // Keep WebView dimensions unchanged when the panel expands over it.
        panelSpace = new View(this);
        root.addView(panelSpace, lp(LinearLayout.LayoutParams.MATCH_PARENT, panelHeight()));
        stage.addView(panel, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, panelHeight(), Gravity.BOTTOM));
        panel.setClickable(true);
        setupImeWatcher(stage);


        CookieManager.getInstance().setAcceptCookie(true);
        setMode(Net.MODE_INTERCEPT, false);
        setProto(Net.PROTO_AUTO, false);
        setTab(PanelAdapter.TAB_NET);
        reportLastCrash();
    }

    // ---- 崩溃兜底 ----

    /** 这个 App 本身就是调试工具，出问题不该还得找电脑看 logcat */
    private static synchronized void installCrashHandler(final Context ctx) {
        if (crashHandlerInstalled) return;
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            public void uncaughtException(Thread t, Throwable e) {
                try {
                    saveCrash(ctx, t, e);
                } catch (Throwable ignored) { }
                if (prev != null) prev.uncaughtException(t, e);
            }
        });
        crashHandlerInstalled = true;
    }

    private static void saveCrash(Context ctx, Thread t, Throwable e) {
        FileOutputStream fos = null;
        try {
            File dir = ctx.getExternalFilesDir("crash");
            if (dir == null) return;
            if (!dir.exists() && !dir.mkdirs()) return;

            StringWriter sw = new StringWriter();
            PrintWriter pw = new PrintWriter(sw);
            pw.println("time   : " + new java.util.Date());
            pw.println("thread : " + t.getName());
            pw.println();
            e.printStackTrace(pw);
            pw.flush();

            File f = new File(dir, "crash-" + System.currentTimeMillis() + ".txt");
            fos = new FileOutputStream(f);
            fos.write(sw.toString().getBytes("UTF-8"));

            File[] all = dir.listFiles();
            if (all != null && all.length > 5) {
                Arrays.sort(all, byTime(true));
                for (int i = 0; i < all.length - 5; i++) all[i].delete();
            }
        } catch (Throwable ignored) {
        } finally {
            try { if (fos != null) fos.close(); } catch (Throwable ignored) { }
        }
    }

    private void reportLastCrash() {
        File dir = getExternalFilesDir("crash");
        if (dir == null) return;
        File[] all = dir.listFiles();
        if (all == null || all.length == 0) return;

        // 只播报没播报过的：播报过的文件名以 .seen 结尾。
        // 原来按 mtime 取最新再改名，可改名本身会把 mtime 刷新成"最新"，
        // 于是同一份崩溃每次启动都被重新播报一遍（现场留下了 .seen.seen.seen 这样的文件名）。
        File newest = null;
        for (int i = 0; i < all.length; i++) {
            File f = all[i];
            if (f.getName().endsWith(".seen")) continue;
            if (newest == null || f.lastModified() > newest.lastModified()) newest = f;
        }
        if (newest == null) return;

        String text = readSmall(newest, 6000);
        if (text.length() == 0) return;

        // 改名，避免每次启动都重复播报同一次崩溃
        newest.renameTo(new File(dir, newest.getName() + ".seen"));

        Net.LogItem l = new Net.LogItem();
        l.level = "error";
        l.msg = "上次运行崩溃了（" + newest.getName() + "）\n" + text;
        store.addLog(l);
        Toast.makeText(this, "上次运行崩溃过，堆栈已放进「控制台」", Toast.LENGTH_LONG).show();
    }

    private static Comparator<File> byTime(final boolean asc) {
        return new Comparator<File>() {
            public int compare(File a, File b) {
                long x = a.lastModified();
                long y = b.lastModified();
                return asc ? (x < y ? -1 : (x == y ? 0 : 1)) : (x > y ? -1 : (x == y ? 0 : 1));
            }
        };
    }

    private static String readSmall(File f, int max) {
        FileInputStream in = null;
        try {
            in = new FileInputStream(f);
            int len = (int) Math.min(max, f.length());
            byte[] buf = new byte[len];
            int n = in.read(buf);
            return n <= 0 ? "" : new String(buf, 0, n, "UTF-8");
        } catch (Throwable t) {
            return "";
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) { }
        }
    }

    private int panelHeight() {
        return (int) (getResources().getDisplayMetrics().heightPixels * 0.40f);
    }

    private View buildBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(C_SURF);
        bar.setPadding(dp(4), dp(5), dp(6), dp(5));

        bar.addView(iconBtn("‹", new Runnable() {
            public void run() { if (web.canGoBack()) web.goBack(); }
        }));
        bar.addView(iconBtn("›", new Runnable() {
            public void run() { if (web.canGoForward()) web.goForward(); }
        }));
        bar.addView(iconBtn("⟳", new Runnable() {
            public void run() { navigate(() -> web.reload()); }
        }));

        urlBar = new EditText(this);
        urlBar.setSingleLine(true);
        urlBar.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        urlBar.setTextColor(C_TEXT);
        urlBar.setHintTextColor(0xFF5A6270);
        urlBar.setHint("输入要调试的网址");
        urlBar.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        urlBar.setImeOptions(EditorInfo.IME_ACTION_GO);
        urlBar.setBackground(round(0xFF12141A, 8));
        urlBar.setPadding(dp(12), 0, dp(34), 0);
        urlBar.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int id, KeyEvent e) {
                go(urlBar.getText().toString());
                return true;
            }
        });
        // 键盘已经开着时（比如刚在控制台打过 JS）再点地址栏，imeOpen 不会变化，
        // 收不到 onGlobalLayout 的跳变，所以要在这里单独通知一次
        urlBar.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            public void onFocusChange(View v, boolean has) {
                if (has && imeOpen) applyPanel();
            }
        });

        final TextView clear = new TextView(this);
        clear.setText("✕");
        clear.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        clear.setTextColor(C_DIM);
        clear.setGravity(Gravity.CENTER);
        clear.setVisibility(View.GONE);
        clear.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { urlBar.setText(""); }
        });
        urlBar.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) {
                clear.setVisibility(s.length() > 0 ? View.VISIBLE : View.GONE);
            }
        });

        FrameLayout urlWrap = new FrameLayout(this);
        urlWrap.addView(urlBar, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                dp(26), dp(26), Gravity.END | Gravity.CENTER_VERTICAL);
        clp.rightMargin = dp(5);
        urlWrap.addView(clear, clp);

        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(0, dp(38), 1f);
        ulp.leftMargin = dp(3);
        ulp.rightMargin = dp(4);
        bar.addView(urlWrap, ulp);

        TextView home = iconBtn("主页", new Runnable() {
            public void run() { goHome(); }
        });
        home.setTextColor(C_DIM);
        home.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        bar.addView(home);

        TextView g = iconBtn("GO", new Runnable() {
            public void run() { go(urlBar.getText().toString()); }
        });
        g.setTextColor(C_ACC);
        g.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        bar.addView(g);
        return bar;
    }

    private void goHome() {
        urlBar.setText("");
        String u = web.getUrl();
        if (u == null || u.startsWith("about:") || u.startsWith("data:")) {
            return; // 已经在主页，不重复压栈
        }
        int idx = web.copyBackForwardList().getCurrentIndex();
        if (idx > 0) {
            // 历史第一条永远是启动时载入的主页，直接跳回去而不是新开一条，
            // 否则每点一次「主页」就多一条记录，返回键要按很多次才能退出。
            web.goBackOrForward(-idx);
        } else {
            web.loadDataWithBaseURL(null, HOME, "text/html", "utf-8", null);
        }
    }

    private View buildModeRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundColor(C_SURF);
        row.setPadding(dp(8), 0, dp(4), dp(6));

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setGravity(Gravity.CENTER_VERTICAL);

        modeChip = new TextView[4];
        String[] names = {"拦截 GET", "仅记录", "关闭", "CDP"};
        for (int i = 0; i < names.length; i++) {
            final int m = i;
            TextView c = chip(names[i]);
            c.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { setMode(m, true); }
            });
            chips.addView(c, chipLp());
            modeChip[i] = c;
        }

        View sep = new View(this);
        sep.setBackgroundColor(C_LINE);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(1), dp(16));
        slp.leftMargin = dp(2);
        slp.rightMargin = dp(9);
        chips.addView(sep, slp);

        protoChip = new TextView[3];
        String[] pn = {"自动", "H1", "H2"};
        for (int i = 0; i < 3; i++) {
            final int p = i;
            TextView c = chip(pn[i]);
            c.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { setProto(p, true); }
            });
            chips.addView(c, chipLp());
            protoChip[i] = c;
        }

        hs.addView(chips);
        row.addView(hs, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.MATCH_PARENT, 1f));

        TextView tg = new TextView(this);
        tg.setText("面板");
        tg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tg.setTextColor(C_DIM);
        tg.setPadding(dp(8), dp(5), dp(6), dp(5));
        tg.setClickable(true);
        tg.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                panelOn = !panelOn;
                applyPanel();
            }
        });
        row.addView(tg);
        return row;
    }

    private TextView chip(String label) {
        TextView c = new TextView(this);
        c.setText(label);
        c.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        c.setGravity(Gravity.CENTER);
        c.setPadding(dp(6), dp(6), dp(6), dp(6));
        c.setClickable(true);
        return c;
    }

    private LinearLayout.LayoutParams chipLp() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        p.rightMargin = dp(4);
        return p;
    }

    private LinearLayout buildPanel() {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setBackgroundColor(C_SURF);

        View line = new View(this);
        line.setBackgroundColor(C_LINE);
        p.addView(line, lp(LinearLayout.LayoutParams.MATCH_PARENT, 1));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(6), 0, dp(4), 0);

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setFillViewport(true);
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setGravity(Gravity.CENTER_VERTICAL);

        tabNet = tabBtn(PanelAdapter.TAB_NET);
        tabLog = tabBtn(PanelAdapter.TAB_LOG);
        tabElem = tabBtn(PanelAdapter.TAB_ELEM);
        tabSrc = tabBtn(PanelAdapter.TAB_SRC);
        tabPerf = tabBtn(TAB_PERF);
        tabLab = tabBtn(TAB_LAB);
        tabStorage = tabBtn(TAB_STORAGE);
        tabInfo = tabBtn(PanelAdapter.TAB_INFO);
        for (TextView button : new TextView[]{tabNet, tabLog, tabElem, tabSrc, tabPerf, tabLab, tabStorage, tabInfo})
            tabs.addView(button, new LinearLayout.LayoutParams(-2, -1, 1f));
        hs.addView(tabs);
        head.addView(hs, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.MATCH_PARENT, 1f));

        expand = smallBtn("全屏", () -> setExpanded(!expanded));
        expand.setTextColor(0xFF87BCFF);
        expand.setGravity(Gravity.CENTER);
        head.addView(expand, new LinearLayout.LayoutParams(-2, -1));

        p.addView(head, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(44)));

        FrameLayout content = new FrameLayout(this);
        p.addView(content, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        netList = newList();
        netAdapter = new PanelAdapter(this);
        netAdapter.setTab(PanelAdapter.TAB_NET);
        netList.setAdapter(netAdapter);
        netList.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> a, View v, int pos, long id) {
                // 按行自带 id 反查，不用 position 直接索引 store.records：
                // 加载中新记录头插会使整表下移，按 position 取会打开邻居
                Net.Record r = netAdapter.recordFor(v, pos);
                if (r == null || detail != null) return;
                final int top = v.getTop();
                detail = Detail.show(MainActivity.this, r, () -> {
                    detail = null;
                    if (isDestroyed() || isFinishing()) return;
                    refreshCounts();
                    for (int i = 0; i < netAdapter.getCount(); i++) {
                        if (netAdapter.getItemId(i) == r.id) {
                            netList.setSelectionFromTop(i, top);
                            break;
                        }
                    }
                });
            }
        });
        // 网络页套一层：过滤条 + 列表。列表用 weight 吃掉剩下的高度
        netView = new LinearLayout(this);
        netView.setOrientation(LinearLayout.VERTICAL);
        netView.setBackgroundColor(C_BG);
        netView.addView(buildFilterBar(false), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(40)));
        netView.addView(netList, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        content.addView(netView, full());

        logView = new LinearLayout(this);
        logView.setOrientation(LinearLayout.VERTICAL);
        logView.setBackgroundColor(C_BG);
        logList = newList();
        logAdapter = new PanelAdapter(this);
        logAdapter.setTab(PanelAdapter.TAB_LOG);
        logList.setAdapter(logAdapter);
        logView.addView(buildFilterBar(true), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(40)));
        logView.addView(logList, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        logView.addView(buildEvalRow(), lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(44)));
        content.addView(logView, full());

        elementView = buildElementView();
        content.addView(elementView, full());

        sourceView = buildSourceView();
        content.addView(sourceView, full());

        perfView = buildPerfView();
        content.addView(perfView, full());

        storage = new StorageView(this, web);
        content.addView(storage, full());

        lab = new LabView(this);
        content.addView(lab, full());

        infoView = buildInfoView();
        content.addView(infoView, full());

        return p;
    }

    private ListView newList() {
        ListView l = new ListView(this);
        l.setBackgroundColor(C_BG);
        l.setDivider(new ColorDrawable(C_LINE));
        l.setDividerHeight(1);
        l.setSelector(new ColorDrawable(0x22FFFFFF));
        return l;
    }

    private FrameLayout.LayoutParams full() {
        return new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT);
    }

    /** 目前选中的过滤分类（0 全部 / 1 失败 / 2 主文档） */
    private int netFilterKind = PanelAdapter.FILTER_ALL;
    private int logFilterKind = PanelAdapter.FILTER_ALL;

    /**
     * 过滤条：关键字 + 分类胶囊。
     * 只影响展示，数据一条都不动；tab 上会显示 "12/80" 表示过滤掉多少。
     */
    private LinearLayout buildFilterBar(final boolean forLog) {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(C_SURF);
        bar.setPadding(dp(8), dp(2), dp(8), dp(2));

        final EditText q = new EditText(this);
        q.setSingleLine(true);
        q.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        q.setTextColor(C_TEXT);
        q.setHintTextColor(0xFF99A6B9);
        q.setHint(forLog ? "筛选日志" : "筛选 URL / 类型");
        q.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        q.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        q.setBackground(round(0xFF12141A, 8));
        q.setPadding(dp(8), 0, dp(8), 0);
        bar.addView(q, new LinearLayout.LayoutParams(0, dp(30), 1f));

        // 有内容时才出现，和地址栏的 ✕ 一个套路；不然清关键字得长按全选再删
        final TextView clear = new TextView(this);
        clear.setText("✕");
        clear.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        clear.setTextColor(0xFFACB8C9);
        clear.setGravity(Gravity.CENTER);
        clear.setPadding(dp(7), 0, dp(7), 0);
        clear.setVisibility(View.GONE);
        clear.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { q.setText(""); }
        });
        bar.addView(clear, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT));

        String[] names = forLog
                ? new String[]{"全部", "警告+", "错误"}
                : new String[]{"全部", "只看失败", "主文档"};
        final TextView[] chips = new TextView[names.length];
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            chips[i] = chip(names[i]);
            chips[i].setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            chips[i].setPadding(dp(6), dp(3), dp(6), dp(3));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, dp(30));
            lp.leftMargin = dp(4);
            bar.addView(chips[i], lp);
            chips[i].setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    for (int k = 0; k < chips.length; k++) {
                        paintFilterChip(chips[k], k == idx);
                    }
                    applyFilter(forLog, q.getText().toString(), idx);
                }
            });
        }
        for (int i = 0; i < chips.length; i++) paintFilterChip(chips[i], i == 0);

        TextView clearHistory = smallBtn("清空", () -> {
            if (cdp != null) cdp.discardHistory(); else store.clearRecords();
            store.clearLogs();
            store.perf.clear();
            refreshCounts();
            Toast.makeText(this, "已清空网络、控制台和性能记录", Toast.LENGTH_SHORT).show();
        });
        TextView export = smallBtn("导出", this::exportAll);
        for (TextView action : new TextView[]{clearHistory, export}) {
            action.setGravity(Gravity.CENTER);
            action.setTextColor(0xffb3c3d8);
            bar.addView(action, new LinearLayout.LayoutParams(-2, -1));
        }
        q.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable e) {
                clear.setVisibility(e.length() == 0 ? View.GONE : View.VISIBLE);
                applyFilter(forLog, e.toString(), forLog ? logFilterKind : netFilterKind);
            }
        });
        return bar;
    }

    private void paintFilterChip(TextView c, boolean on) {
        c.setTextColor(on ? 0xFF0F1115 : C_DIM);
        c.setBackground(round(on ? C_ACC : 0xFF232830, 6));
    }

    private void applyFilter(boolean forLog, String q, int kind) {
        if (forLog) {
            logFilterKind = kind;
            if (logAdapter != null) logAdapter.setLogFilter(q, kind);
        } else {
            netFilterKind = kind;
            if (netAdapter != null) netAdapter.setFilter(q, kind);
        }
        refreshCounts();
    }

    private View buildEvalRow() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackgroundColor(C_SURF);
        r.setPadding(dp(8), dp(4), dp(6), dp(4));

        evalInput = new EditText(this);
        evalInput.setSingleLine(true);
        evalInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        evalInput.setTextColor(C_TEXT);
        evalInput.setHintTextColor(0xFF5A6270);
        evalInput.setHint("在页面里执行 JS，如 document.title");
        evalInput.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        evalInput.setImeOptions(EditorInfo.IME_ACTION_GO);
        evalInput.setBackground(round(0xFF12141A, 8));
        evalInput.setPadding(dp(10), 0, dp(10), 0);
        evalInput.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int id, KeyEvent e) {
                runEval();
                return true;
            }
        });
        r.addView(evalInput, new LinearLayout.LayoutParams(0, dp(34), 1f));

        TextView run = smallBtn("运行", new Runnable() {
            public void run() { runEval(); }
        });
        run.setTextColor(C_ACC);
        r.addView(run);
        return r;
    }

    private LinearLayout buildElementView() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setBackgroundColor(C_BG);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(C_SURF);
        bar.setPadding(dp(10), 0, dp(8), 0);

        btnPick = smallBtn("开始拾取", new Runnable() {
            public void run() { togglePick(); }
        });
        btnPick.setBackground(round(0xFF232830, 6));
        btnPick.setTextColor(C_TEXT);
        btnPick.setPadding(dp(10), dp(5), dp(10), dp(5));
        bar.addView(btnPick);

        TextView hint = new TextView(this);
        hint.setText("点页面元素即可选中，可正常滚动");
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        hint.setTextColor(C_DIM);
        hint.setSingleLine(true);
        hint.setPadding(dp(10), 0, 0, 0);
        bar.addView(hint, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        v.addView(bar, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(40)));

        ScrollView sc = new ScrollView(this);
        elemText = monoText();
        sc.addView(elemText);
        v.addView(sc, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        return v;
    }

    private LinearLayout buildSourceView() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setBackgroundColor(C_BG);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(C_SURF);
        bar.setPadding(dp(10), 0, dp(6), 0);

        chipRaw = chip("原文");
        chipRaw.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) { setSrcMode(false); }
        });
        chipDom = chip("DOM");
        chipDom.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) { setSrcMode(true); }
        });
        bar.addView(chipRaw, chipLp());
        bar.addView(chipDom, chipLp());
        bar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        bar.addView(smallBtn("刷新", new Runnable() {
            public void run() {
                if (srcDom) captureDom();
                else {
                    renderSource();
                    Toast.makeText(MainActivity.this, "原文仅显示当前导航已取得的主文档",
                            Toast.LENGTH_SHORT).show();
                }
            }
        }));
        v.addView(bar, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(36)));
        rawReader = new CodeReader(this);
        domReader = new CodeReader(this);
        domReader.setVisibility(View.GONE);
        v.addView(rawReader, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        v.addView(domReader, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        return v;
    }

    private View buildPerfView() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setBackgroundColor(C_BG);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(C_SURF);
        bar.setPadding(dp(10), 0, dp(4), 0);

        TextView hint = new TextView(this);
        hint.setText("交互后点刷新 · 点瀑布行看详情");
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        hint.setTextColor(C_DIM);
        hint.setSingleLine(true);
        hint.setEllipsize(TextUtils.TruncateAt.END);
        bar.addView(hint, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        bar.addView(smallBtn("刷新", new Runnable() {
            public void run() {
                Navigation.Page page = store.navigation.current();
                if (pageStartId > 0 && pageStartId == page.id && store.perf.get(page.id) == null) {
                    long elapsed = (System.nanoTime() - pageStartNano) / 1000000L;
                    store.perf.begin(page.id, page.url, System.currentTimeMillis() - elapsed);
                }
                collectPerf(pageStartId);
                renderPerf();
            }
        }));
        bar.addView(smallBtn("复制", new Runnable() {
            public void run() { Detail.copy(MainActivity.this, perfReport); }
        }));
        v.addView(bar, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(36)));

        ScrollView sc = new ScrollView(this);
        sc.setBackgroundColor(C_BG);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        perfSummary = new TextView(this);
        perfSummary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        perfSummary.setTypeface(Typeface.MONOSPACE);
        perfSummary.setTextColor(0xFFC9D1DB);
        perfSummary.setPadding(dp(12), dp(10), dp(12), dp(4));
        perfSummary.setLineSpacing(dp(3), 1f);
        perfSummary.setTextIsSelectable(true);
        box.addView(perfSummary, lp(LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        waterfall = new PerfWaterfallView(this);
        waterfall.onBar = row -> {
            AlertDialog.Builder dialog = new AlertDialog.Builder(this)
                    .setTitle(row.kind + " · " + Perf.ms(row.durationMs))
                    .setMessage(row.description())
                    .setNegativeButton("关闭", null)
                    .setNeutralButton("复制", (d, which) -> Detail.copy(this, row.description()));
            if (row.record != null) dialog.setPositiveButton("请求详情", (d, which) -> {
                if (detail != null) return;
                detail = Detail.show(this, row.record, () -> {
                    detail = null;
                    if (!isDestroyed() && !isFinishing()) refreshCounts();
                });
            });
            dialog.show();
        };
        box.addView(waterfall, lp(LinearLayout.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        sc.addView(box);
        v.addView(sc, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        return v;
    }

    private ScrollView buildInfoView() {
        ScrollView sc = new ScrollView(this);
        sc.setBackgroundColor(C_BG);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        infoBody = new TextView(this);
        infoBody.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        infoBody.setTextColor(0xFFB4BAC4);
        infoBody.setPadding(dp(14), dp(14), dp(14), dp(14));
        infoBody.setLineSpacing(dp(4), 1f);
        infoBody.setTextIsSelectable(true);
        box.addView(infoBody);

        box.addView(buildCacheRow());
        sc.addView(box);
        return sc;
    }

    /**
     * 浏览器自己的缓存和拦截层的记录是两套东西：
     * 301 默认被永久缓存，服务端改了以后浏览器仍然照着老 Location 跳，
     * 这种情况下网络面板里能看到正确的 301（那是重放拿到的），页面却还是跑到旧地址。
     */
    private LinearLayout buildCacheRow() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setPadding(dp(14), 0, dp(14), dp(18));

        TextView hint = new TextView(this);
        hint.setText("浏览器缓存\n"
                + "上面的记录来自拦截层重放，绕过了缓存；页面实际走的是 WebView 自己的缓存。\n"
                + "301 默认会被永久缓存——服务端改了跳转，浏览器仍可能按老地址跳。");
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        hint.setTextColor(0xFF7C8593);
        hint.setLineSpacing(dp(4), 1f);
        hint.setPadding(0, dp(6), 0, dp(10));
        r.addView(hint);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);

        TextView c1 = bigBtn("清 HTTP 缓存");
        c1.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { confirmClear(false); }
        });
        row.addView(c1, new LinearLayout.LayoutParams(0, dp(38), 1f));

        TextView c2 = bigBtn("清缓存 + Cookie");
        c2.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { confirmClear(true); }
        });
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, dp(38), 1f);
        lp2.leftMargin = dp(8);
        row.addView(c2, lp2);

        r.addView(row);
        return r;
    }

    private TextView bigBtn(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(C_TEXT);
        t.setBackground(round(0xFF232830, 8));
        t.setClickable(true);
        return t;
    }

    private void confirmClear(final boolean withCookies) {
        String msg = withCookies
                ? "会清掉 HTTP 缓存、Cookie、localStorage 和 IndexedDB。\n\n"
                + "代价：所有站点的登录态会丢失。"
                : "只清 HTTP 缓存（含 301 跳转记录），登录态保留。";
        new AlertDialog.Builder(this)
                .setTitle("清缓存")
                .setMessage(msg)
                .setPositiveButton("清", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { doClear(withCookies); }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void doClear(boolean withCookies) {
        StringBuilder done = new StringBuilder();
        try {
            if (web != null) {
                web.clearCache(true);
                done.append("HTTP 缓存");
            }
        } catch (Throwable ignored) { }
        try {
            WebStorage.getInstance().deleteAllData();
            done.append(done.length() > 0 ? "、" : "").append("DOM Storage");
        } catch (Throwable ignored) { }
        if (withCookies) {
            try {
                CookieManager cm = CookieManager.getInstance();
                cm.removeAllCookies(null);
                cm.flush();
                done.append("、Cookie");
            } catch (Throwable ignored) { }
        }
        Toast.makeText(this, "已清除：" + done + "，正在重新加载", Toast.LENGTH_SHORT).show();
        // 让用户马上看到效果：清完按一次刷新
        if (web != null) {
            String u = web.getUrl();
            if (u != null && !u.startsWith("data:") && !u.startsWith("about:")) web.reload();
        }
    }

    private TextView monoText() {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        t.setTypeface(Typeface.MONOSPACE);
        t.setTextColor(C_TEXT);
        t.setPadding(dp(14), dp(12), dp(14), dp(12));
        t.setTextIsSelectable(true);
        t.setLineSpacing(dp(3), 1f);
        return t;
    }

    private void setupWeb() {
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        // 底色必须是白的：WebView 的底色会从透明 body 的页面透出来，
        // 而默认 UA 样式里文字是黑的，深色底会让极简页面变成黑底黑字。
        web.setBackgroundColor(0xFFFFFFFF);
        // 深色渲染要三管齐下才关得掉，不同 WebView 版本认的 API 不一样：
        // 1) WebView.setForceDarkAllowed —— 框架新 API
        // 2) WebSettings.setForceDark —— 已废弃但部分 WebView 只认这个
        // 3) 注入 <meta name="color-scheme" content="light">（见 JS 开头）
        if (Build.VERSION.SDK_INT >= 29) {
            web.setForceDarkAllowed(false);
            try {
                s.setForceDark(WebSettings.FORCE_DARK_OFF);
            } catch (Throwable ignored) { }
        }
        web.addJavascriptInterface(new Bridge(), "PI");
        web.setWebViewClient(new Client());
        web.setWebChromeClient(new WebChromeClient() {
            public void onProgressChanged(WebView v, int p) {
                if (p > 30) inject();
            }
        });
        web.loadDataWithBaseURL(null, HOME, "text/html", "utf-8", null);
    }

    private class Client extends WebViewClient {
        public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
            return false;
        }

        public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
            return handle(r);
        }

        public void doUpdateVisitedHistory(WebView v, String url, boolean reload) {
            if (tab == TAB_STORAGE && !reload) storage.locationChanged();
        }

        public void onPageStarted(WebView v, String u, Bitmap f) {
            if (storage != null) storage.reset();
            if (mode == Net.MODE_CDP) store.navigation.cdpStarted(u, v.getUrl());
            else store.navigation.started(u, v.getUrl());
            store.main.removeCallbacks(perfCollectTask);
            Navigation.Page np = store.navigation.current();
            boolean home = u == null || u.startsWith("about:") || u.startsWith("data:");
            if (!home && np.id > 0) {
                store.perf.begin(np.id, u, System.currentTimeMillis());
                pageStartId = np.id;
                pageStartNano = System.nanoTime();
            } else {
                pageStartId = 0;
            }
            if (tab == TAB_PERF) renderPerf();
            rawReader.clear();
            domReader.clear();
            if (tab == PanelAdapter.TAB_SRC) renderSource();
            evalCspBlocked = false;
            resetPick();
            // 换了文档，上一页拾取到的元素信息一定失效。
            // 不清掉的话，在新页面上点「元素」会看到上一站的标签和样式（实测过）
            store.setElement("");
            if (tab == PanelAdapter.TAB_ELEM) renderElement();
            setUrlText(u);
            inject();
        }

        @Override public void onPageCommitVisible(WebView v, String u) {
            if (cdpReady && cdp != null && u != null && u.equals(v.getUrl())
                    && pageStartId == store.navigation.current().id) cdp.committed(pageStartId);
        }

        public void onPageFinished(WebView v, String u) {
            if (tab == TAB_STORAGE && u != null && u.equals(v.getUrl())) storage.refresh();
            setUrlText(u);
            inject();
            if (pageStartId > 0) {
                store.perf.nativeFinished(pageStartId, System.currentTimeMillis(),
                        (System.nanoTime() - pageStartNano) / 1e6);
                store.main.removeCallbacks(perfCollectTask);
                store.main.postDelayed(perfCollectTask, 300);
                store.main.postDelayed(perfCollectTask, 1800);
                if (tab == TAB_PERF && detail == null) renderPerf();
            }
            if (tab == PanelAdapter.TAB_SRC && u != null && u.equals(v.getUrl())) {
                if (srcDom) captureDom();
                else renderSource();
            }
        }

        public void onReceivedSslError(WebView v, SslErrorHandler handler, SslError error) {
            promptWebSsl(handler, error);
        }
    }

    /** 主页是内嵌的 data 页面，显示 about:blank 没有意义，直接清空让提示语露出来 */
    private void setUrlText(String u) {
        if (u == null) return;
        if (u.startsWith("about:") || u.startsWith("data:")) {
            urlBar.setText("");
            return;
        }
        urlBar.setText(u);
    }

    private WebResourceResponse handle(WebResourceRequest r) {
        final int epoch = store.generation();
        // 这个方法是 WebView 在后台线程回调的，任何未捕获异常都会直接杀掉进程，
        // 所以整段兜底：出问题就记一条然后交回 WebView，绝不让 App 闪退。
        try {
            final int activeMode = mode;
            if (activeMode == Net.MODE_CDP) return null;

            String url = r.getUrl() == null ? "" : r.getUrl().toString();
            if (url.length() == 0
                    || url.startsWith("data:") || url.startsWith("blob:")
                    || url.startsWith("about:") || url.startsWith("javascript:")) {
                return null;
            }

            String method = r.getMethod() == null ? "GET" : r.getMethod();
            Map<String, String> h = r.getRequestHeaders();

            // 主文档请求 = 一次新导航的分界点。用它而不是 onPageStarted：
            // onPageStarted 比 shouldInterceptRequest 晚，主文档那条记录会被算进上一段
            Navigation.Page current = r.isForMainFrame()
                    ? store.navigation.request(url) : store.navigation.current();
            if (r.isForMainFrame()) Replay.cancelBefore(current.id);
            if (activeMode == Net.MODE_OFF) return null;
            int nav = current.id;
            String page = current.url;

            if (activeMode == Net.MODE_RECORD || !"GET".equalsIgnoreCase(method)) {
                Net.Record rec = new Net.Record();
                rec.captureEpoch = epoch;
                rec.kind = Net.Record.KIND_SKIPPED_BEFORE;
                rec.navId = nav;
                rec.pageUrl = page;
                rec.method = method;
                rec.url = url;
                rec.mainFrame = r.isForMainFrame();
                rec.note = activeMode == Net.MODE_RECORD ? "仅记录模式，未重放" : "非 GET，未重放";
                rec.requestHeaders = Replay.dump(h);
                rec.responseHeaders = "(未拦截，无响应信息)";
                store.addRecord(rec);
                return null;
            }

            return Replay.fetch(url, h, r.isForMainFrame(), store, proto, nav, page);

        } catch (Throwable t) {
            try {
                Net.Record rec = new Net.Record();
                rec.captureEpoch = epoch;
                rec.kind = Net.Record.KIND_FAILED;
                Navigation.Page page = store.navigation.current();
                rec.navId = page.id;
                rec.pageUrl = page.url;
                rec.method = "?";
                rec.url = String.valueOf(r.getUrl());
                rec.note = "拦截层异常";
                rec.responseHeaders = "拦截层异常，已回退到 WebView 原生请求：\n" + t;
                store.addRecord(rec);
            } catch (Throwable ignored) { }
            return null;
        }
    }

    public class Bridge {
        @JavascriptInterface
        public void log(String level, String msg) {
            Net.LogItem l = new Net.LogItem();
            Navigation.Page page = store.navigation.current();
            l.navId = page.id;
            l.pageUrl = page.url;
            l.level = level == null || level.isEmpty() || level.length() > 32 ? "log" : level;
            l.msg = msg == null ? "" : msg;
            store.addLog(l);
        }

        @JavascriptInterface
        public void element(String json) {
            final String text = formatElement(json);
            store.setElement(text);
            store.main.post(new Runnable() {
                public void run() {
                    if (tab == PanelAdapter.TAB_ELEM) elemText.setText(text);
                }
            });
        }

        @JavascriptInterface
        public void domChunk(long ticket, String s) {
            store.navigation.append(ticket, s);
        }

        @JavascriptInterface
        public void domDone(long ticket, String href) {
            if (!store.navigation.finish(ticket, href)) return;
            store.main.post(() -> {
                if (!isDestroyed() && tab == PanelAdapter.TAB_SRC && srcDom) renderSource();
            });
        }
    }

    private void inject() {
        if (web == null) return;
        web.evaluateJavascript(JS, null);
    }

    // ---- 性能 ----

    private final Runnable perfCollectTask = new Runnable() {
        public void run() {
            int id = pageStartId;
            if (id > 0) collectPerf(id);
        }
    };

    /** 读页面 Performance API；回调在界面线程，晚到的旧页面结果由 navId 校验丢弃 */
    private void collectPerf(final int navId) {
        if (web == null || navId <= 0) return;
        if (store.navigation.current().id != navId) return;
        web.evaluateJavascript(PERF_JS + ";(window.__PI_PERF&&window.__PI_PERF())||''",
                new ValueCallback<String>() {
                    public void onReceiveValue(String v) {
                        if (v == null || v.length() == 0 || "null".equals(v)) return;
                        String json = unescape(v);
                        if (json == null || json.length() < 2 || json.charAt(0) != '{') return;
                        Perf.Metrics parsed = parsePerf(json, navId);
                        if (parsed == null) return;
                        store.perf.applyJs(navId, parsed);
                        if (!isDestroyed() && tab == TAB_PERF) renderPerf();
                    }
                });
    }

    /** 解析 PERF_JS 的 JSON：缺失或非正的里程碑视为未知（-1） */
    private static Perf.Metrics parsePerf(String json, int navId) {
        try {
            JSONObject o = new JSONObject(json);
            Perf.Metrics m = new Perf.Metrics();
            m.navId = navId;
            m.js = true;
            m.collectedWall = System.currentTimeMillis();
            double origin = o.optDouble("origin", 0);
            m.originMs = origin > 0 ? origin : 0;
            m.ttfbMs = positive(o.optDouble("ttfb", 0));
            m.domInteractiveMs = positive(o.optDouble("di", 0));
            m.dclMs = positive(o.optDouble("dcl", 0));
            m.loadMs = positive(o.optDouble("load", 0));
            m.responseEndMs = positive(o.optDouble("re", 0));
            m.fcpMs = positive(o.optDouble("fcp", 0));
            m.lcpMs = positive(o.optDouble("lcp", 0));
            double cls = o.optDouble("cls", -1);
            m.cls = cls >= 0 && !Double.isNaN(cls) && !Double.isInfinite(cls) ? cls : -1;
            m.documentTiming = timing(o.optJSONArray("doc"));
            Perf.RuntimeStats stats = m.runtime;
            JSONObject tasks = o.optJSONObject("tasks");
            if (tasks != null) {
                stats.count = tasks.optInt("count", -1);
                stats.total = tasks.optDouble("total", 0);
                stats.blocking = tasks.optDouble("block", 0);
                org.json.JSONArray top = tasks.optJSONArray("top");
                for (int i = 0; top != null && i < Math.min(5, top.length()); i++) {
                    org.json.JSONArray item = top.optJSONArray(i);
                    if (item != null) stats.slowest.add(new Perf.Sample(item.optDouble(0, 0),
                            item.optDouble(1, 0), item.optString(2, "")));
                }
            }
            stats.interactions = o.optInt("interactions", -1);
            stats.estimated = o.optBoolean("estimated", false);
            org.json.JSONArray inp = o.optJSONArray("inp");
            if (inp != null) stats.inp = new Perf.Sample(inp.optDouble(0, 0),
                    inp.optDouble(3, 0), inp.optString(2, ""));
            org.json.JSONArray arr = o.optJSONArray("res");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    org.json.JSONArray e = arr.optJSONArray(i);
                    if (e == null || e.length() < 4) continue;
                    Perf.Resource r = new Perf.Resource();
                    r.url = e.optString(0, "");
                    if (r.url.length() == 0) continue;
                    r.initiator = e.optString(1, "");
                    r.startMs = e.optDouble(2, 0);
                    r.durationMs = e.optDouble(3, 0);
                    r.transfer = (long) e.optDouble(4, 0);
                    r.encoded = (long) e.optDouble(5, 0);
                    r.decoded = (long) e.optDouble(6, 0);
                    r.timing = timing(e.optJSONArray(7));
                    m.resources.add(r);
                }
            }
            int total = o.optInt("total", 0);
            m.resourceTotal = Math.max(total, m.resources.size());
            return m;
        } catch (Throwable t) {
            return null;
        }
    }

    private static double[] timing(org.json.JSONArray values) {
        if (values == null || values.length() != 8) return null;
        double[] times = new double[8];
        for (int i = 0; i < times.length; i++) times[i] = values.optDouble(i, 0);
        return times;
    }

    private static double positive(double v) {
        return v > 0 && !Double.isNaN(v) && !Double.isInfinite(v) ? v : -1;
    }

    private void renderPerf() {
        if (perfSummary == null || waterfall == null) return;
        Navigation.Page cur = store.navigation.current();
        Perf.Metrics m = cur.id > 0 ? store.perf.get(cur.id) : null;
        if (m == null) {
            perfReport = pageStartId > 0 && pageStartId == cur.id
                    ? "性能记录已清空。点「刷新」可从当前页面重新读取性能指标，无需重新加载。"
                    : "还没有性能数据。\n\n"
                    + "在地址栏加载一个网页，加载完成后这里会显示：\n"
                    + "· 页面里程碑：TTFB / DOMContentLoaded / load / FCP / LCP / CLS\n"
                    + "· 长任务与交互延迟 INP（交互后点刷新）\n"
                    + "· 资源条目：数量、传输与解压大小\n"
                    + "· 当前页请求的分类汇总与请求耗时 Top 5\n"
                    + "· 请求瀑布图（浏览器资源计时，缺少页面指标时退回重放记录）\n\n"
                    + "提示：各模式都能采集页面指标；DNS / 连接 / 首字节等分阶段耗时来自"
                    + "浏览器或重放层，点瀑布图查看详情。";
            perfSummary.setText(perfReport);
            waterfall.setVisibility(View.GONE);
            waterfall.setBars(java.util.Collections.<Perf.Bar>emptyList());
            return;
        }
        List<Net.Record> recs = new ArrayList<Net.Record>();
        synchronized (store.records) {
            for (int i = 0; i < store.records.size(); i++) {
                Net.Record r = store.records.get(i);
                if (r.navId == cur.id) recs.add(r);
            }
        }
        perfReport = Perf.pageReport(m, recs);
        perfSummary.setText(PerfWaterfallView.colorLegend(perfReport));
        List<Perf.Bar> bars = Perf.bars(m, recs);
        waterfall.setVisibility(bars.isEmpty() ? View.GONE : View.VISIBLE);
        waterfall.setBars(bars);
    }

    private String lastGoUrl = "";
    private long lastGoAt = 0;

    private void go(String input) {
        if (input == null) return;
        String u = input.trim();
        if (u.length() == 0) return;
        String low = u.toLowerCase();
        if (!low.startsWith("http://") && !low.startsWith("https://")
                && !low.startsWith("about:") && !low.startsWith("file:")) {
            u = "https://" + u;
        }
        // 软键盘的回车在部分输入法上会触发两次 onEditorAction（编辑器动作 + 硬件 ENTER 键），
        // 表现为一次导航发两遍请求。同一地址短时间只放行一次。
        long now = System.currentTimeMillis();
        if (u.equals(lastGoUrl) && now - lastGoAt < 600) return;
        lastGoUrl = u;
        lastGoAt = now;
        hideKeyboard();
        final String target = u;
        navigate(() -> web.loadUrl(target));
    }

    private void navigate(Runnable action) {
        if (mode == Net.MODE_CDP && !cdpReady) pendingNavigation = action;
        else action.run();
    }

    private void connectCdp() {
        modeChip[Net.MODE_CDP].setText("连接中…");
        final int session = ++cdpSession;
        cdp = new CdpNetwork(store, new CdpNetwork.Listener() {
            @Override public void ready() {
                if (cdpSession != session) return;
                cdpReady = true;
                if (tab == TAB_STORAGE) storage.refresh();
                modeChip[Net.MODE_CDP].setText("CDP");
                Toast.makeText(MainActivity.this, "CDP 已连接，记录后续请求", Toast.LENGTH_SHORT).show();
                Runnable action = pendingNavigation;
                pendingNavigation = null;
                if (action != null) action.run();
            }

            @Override public void busy() {
                if (cdpSession == session)
                    Toast.makeText(MainActivity.this, "CDP 待采集请求已满，部分请求可能缺失", Toast.LENGTH_LONG).show();
            }

            @Override public void failed(String reason) {
                if (cdpSession != session) return;
                Runnable action = pendingNavigation;
                setMode(Net.MODE_RECORD, false);
                Toast.makeText(MainActivity.this, "CDP " + reason + "，已切换为仅记录", Toast.LENGTH_LONG).show();
                if (action != null) action.run();
            }
        });
        cdp.start();
    }

    /** 导航后把焦点从地址栏拿走，否则地址栏握着焦点，页面里的输入框拿不到输入法 */
    void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager)
                    getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null && urlBar != null) {
                imm.hideSoftInputFromWindow(urlBar.getWindowToken(), 0);
            }
            if (urlBar != null) urlBar.clearFocus();
        } catch (Throwable ignored) { }
    }

    private void setMode(int m, boolean toast) {
        if (cdp != null) {
            if (m == Net.MODE_CDP) return;
            cdpSession++;
            cdp.stop();
            cdp = null;
            cdpReady = false;
            pendingNavigation = null;
            modeChip[Net.MODE_CDP].setText("CDP");
        }
        mode = m;
        for (TextView chip : protoChip) chip.setVisibility(m == Net.MODE_CDP ? View.GONE : View.VISIBLE);
        for (int i = 0; i < modeChip.length; i++) {
            boolean on = (i == m);
            modeChip[i].setTextColor(on ? 0xFF0F1115 : C_DIM);
            modeChip[i].setBackground(round(on ? C_ACC : 0xFF232830, 6));
        }
        if (tab == PanelAdapter.TAB_INFO) infoBody.setText(infoText());
        if (tab == TAB_STORAGE) storage.refresh();
        if (m == Net.MODE_CDP) { connectCdp(); return; }
        if (toast) {
            String[] hint = {
                    "拦截 GET：可看状态码与完整响应头",
                    "仅记录：只看请求，不改动真实流量",
                    "关闭：等同普通浏览器"
            };
            Toast.makeText(this, hint[m], Toast.LENGTH_SHORT).show();
        }
    }

    private void setProto(int p, boolean toast) {
        proto = p;
        for (int i = 0; i < 3; i++) {
            boolean on = (i == p);
            protoChip[i].setTextColor(on ? 0xFF0F1115 : C_DIM);
            protoChip[i].setBackground(round(on ? 0xFF3FD07A : 0xFF232830, 6));
        }
        if (toast) {
            String[] hint = {
                    "自动协商：h2 优先，服务端不支持则回落 h1",
                    "强制 HTTP/1.1",
                    "探测 HTTP/2：没协商到 h2 就标记失败并交回 WebView"
            };
            Toast.makeText(this, hint[p], Toast.LENGTH_SHORT).show();
            reloadIfLoaded();
        }
    }

    /** 切协议后必须重新加载才有意义，已加载的页面不会自动换协议 */
    private void reloadIfLoaded() {
        if (mode != Net.MODE_INTERCEPT || web == null) return;
        String u = web.getUrl();
        if (u == null || u.startsWith("data:") || u.startsWith("about:")) return;
        web.reload();
    }

    CdpNetwork storageSession() { return cdpReady ? cdp : null; }

    private void setTab(int t) {
        if (tab == PanelAdapter.TAB_SRC && t != tab) activeReader().closeSearch();
        if (t != PanelAdapter.TAB_ELEM && pickOn) togglePick();
        if (tab != t) {
            if (tab == PanelAdapter.TAB_NET) netAdapter.releaseRows();
            if (tab == PanelAdapter.TAB_LOG) logAdapter.releaseRows();
            lastNetRevision = lastLogRevision = -1;
        }
        tab = t;

        TextView[] tabs = {tabNet, tabLog, tabElem, tabSrc, tabPerf, tabLab, tabStorage, tabInfo};
        int[] ids = {PanelAdapter.TAB_NET, PanelAdapter.TAB_LOG, PanelAdapter.TAB_ELEM,
                PanelAdapter.TAB_SRC, TAB_PERF, TAB_LAB, TAB_STORAGE, PanelAdapter.TAB_INFO};
        for (int i = 0; i < tabs.length; i++) {
            boolean on = (ids[i] == t);
            tabs[i].setTextColor(on ? C_ACC : C_DIM);
            tabs[i].setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            tabs[i].setBackground(round(on ? 0xFF232830 : 0x00000000, 6));
        }

        netView.setVisibility(t == PanelAdapter.TAB_NET ? View.VISIBLE : View.GONE);
        logView.setVisibility(t == PanelAdapter.TAB_LOG ? View.VISIBLE : View.GONE);
        elementView.setVisibility(t == PanelAdapter.TAB_ELEM ? View.VISIBLE : View.GONE);
        sourceView.setVisibility(t == PanelAdapter.TAB_SRC ? View.VISIBLE : View.GONE);
        perfView.setVisibility(t == TAB_PERF ? View.VISIBLE : View.GONE);
        storage.setVisibility(t == TAB_STORAGE ? View.VISIBLE : View.GONE);
        if (t == TAB_STORAGE) {
            storage.refresh();
            tabStorage.post(() -> tabStorage.requestRectangleOnScreen(new Rect(0, 0,
                    tabStorage.getWidth(), tabStorage.getHeight()), true));
        } else storage.reset();
        lab.setVisibility(t == TAB_LAB ? View.VISIBLE : View.GONE);
        if (t == TAB_LAB) {
            lab.suggest(web.getUrl());
            tabLab.post(() -> tabLab.requestRectangleOnScreen(new android.graphics.Rect(0, 0,
                    tabLab.getWidth(), tabLab.getHeight()), true));
        }
        infoView.setVisibility(t == PanelAdapter.TAB_INFO ? View.VISIBLE : View.GONE);

        if (t == PanelAdapter.TAB_ELEM) renderElement();
        if (t == PanelAdapter.TAB_SRC) setSrcMode(srcDom);
        if (t == PanelAdapter.TAB_INFO) infoBody.setText(infoText());
        if (t == TAB_PERF) collectPerf(pageStartId);

        refreshCounts();
    }

    private void refreshCounts() {
        if (detail != null || !panelOn || panel.getVisibility() != View.VISIBLE || isDestroyed()) return;
        long nr = store.netRevision(), lr = store.logRevision();
        boolean networkChanged = lastNetRevision != nr;
        if (networkChanged && tab == PanelAdapter.TAB_NET) netAdapter.notifyDataSetChanged();
        if (lastLogRevision != lr && tab == PanelAdapter.TAB_LOG) logAdapter.notifyDataSetChanged();
        lastNetRevision = nr;
        lastLogRevision = lr;

        // 过滤生效时显示 "12/80"，避免误以为"只有 12 条请求"
        int total = store.recordCount();
        int vis = tab != PanelAdapter.TAB_NET ? total : netAdapter.visibleCount();
        countLabel(tabNet, "网络", vis, total);

        int lTotal = store.logCount();
        int lVis = tab != PanelAdapter.TAB_LOG ? lTotal : logAdapter.visibleCount();
        countLabel(tabLog, "控制台", lVis, lTotal);

        if (networkChanged && tab == TAB_PERF) renderPerf();
    }

    // ---- 证书例外 ----

    private boolean sslDialogShowing = false;

    private String hostKeyOf(String url) {
        try {
            java.net.URI u = new java.net.URI(url);
            String host = u.getHost();
            if (host == null) return "";
            int port = u.getPort();
            if (port < 0) port = "https".equalsIgnoreCase(u.getScheme()) ? 443 : 80;
            return host + ":" + port;
        } catch (Throwable t) {
            return "";
        }
    }

    /**
     * 证书错误的唯一入口。重放层失败后返回 null，WebView 会自己重试，
     * 于是走到这里 —— 只在这条路径弹窗，避免同一请求弹两次。
     */
    private void promptWebSsl(final SslErrorHandler handler, SslError error) {
        if (handler == null) return;
        final String key = hostKeyOf(error == null ? "" : error.getUrl());

        // 本会话已信任过就直接放行，否则每个子资源都会弹一次
        if (key.length() > 0 && store.insecureHosts.contains(key)) {
            handler.proceed();
            return;
        }
        if (isFinishing() || sslDialogShowing) {
            handler.cancel();
            return;
        }
        sslDialogShowing = true;
        final String url = error == null ? "" : error.getUrl();

        new AlertDialog.Builder(this)
                .setTitle("证书不受信任")
                .setMessage(url + "\n\n" + describeSsl(error)
                        + "\n\n继续访问会关闭该站点（含重放层）的证书校验，"
                        + "流量可能被窃听或篡改，仅建议在调试自有服务时使用。\n\n"
                        + "该例外只在本次运行内有效，重启 App 后会重新询问。")
                .setPositiveButton("继续访问（不安全）", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        sslDialogShowing = false;
                        if (key.length() > 0) store.insecureHosts.add(key);
                        // 直接放行这次请求；后续子资源由重放层接手，那边已经信任该 host，
                        // 所以不需要 reload（cancel + reload 会把已中止的导航退回上一页）
                        handler.proceed();
                    }
                })
                .setNegativeButton("取消", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        sslDialogShowing = false;
                        handler.cancel();
                    }
                })
                .setOnCancelListener(new DialogInterface.OnCancelListener() {
                    public void onCancel(DialogInterface d) {
                        sslDialogShowing = false;
                        handler.cancel();
                    }
                })
                .show();
    }

    private String describeSsl(SslError e) {
        if (e == null) return "证书校验失败";
        switch (e.getPrimaryError()) {
            case SslError.SSL_EXPIRED: return "证书已过期";
            case SslError.SSL_IDMISMATCH: return "证书域名与访问地址不匹配";
            case SslError.SSL_UNTRUSTED: return "证书颁发机构不受信任（多为自签名）";
            case SslError.SSL_NOTYETVALID: return "证书尚未生效";
            case SslError.SSL_DATE_INVALID: return "证书日期无效";
            case SslError.SSL_INVALID: return "证书格式无效";
            default: return "证书校验失败";
        }
    }

    // ---- 元素拾取 ----

    private void togglePick() {
        if (!pickOn && expanded) setExpanded(false);
        pickOn = !pickOn;
        applyPick();
    }

    private void applyPick() {
        if (web != null) {
            if (pickOn) hideWebKeyboard();
            web.evaluateJavascript("window.__PI_SETPICK&&window.__PI_SETPICK("
                    + (pickOn ? "true" : "false") + ");", null);
        }
        updatePickBtn();
    }

    /** 拾取模式不该弹键盘：除了 JS 侧 blur，原生也主动收一次 */
    private void hideWebKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager)
                    getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null && web != null) {
                imm.hideSoftInputFromWindow(web.getWindowToken(), 0);
            }
        } catch (Throwable ignored) { }
    }

    private void updatePickBtn() {
        if (btnPick == null) return;
        btnPick.setText(pickOn ? "停止拾取" : "开始拾取");
        btnPick.setTextColor(pickOn ? 0xFF0F1115 : C_TEXT);
        btnPick.setBackground(round(pickOn ? C_ACC : 0xFF232830, 6));
    }

    /** 页面换文档后注入的脚本被重置，拾取状态要跟着复位，否则按钮显示与实际不符 */
    private void resetPick() {
        if (!pickOn) return;
        pickOn = false;
        updatePickBtn();
    }

    private void renderElement() {
        if (elemText == null) return;
        String s = store.elementInfo;
        elemText.setText(s == null || s.length() == 0
                ? "点「开始拾取」，再点页面上的元素。\n\n"
                + "· 拾取模式下页面不会响应点击，但可以正常滚动\n"
                + "· 点「停止拾取」恢复页面的正常交互\n"
                + "· 跨域 iframe 里的元素选不进去（同源可以）\n"
                + "· 高亮框会跟随滚动和缩放重算位置"
                : s);
    }

    // ---- 源码 ----

    private void setSrcMode(boolean dom) {
        if (srcDom != dom) activeReader().closeSearch();
        srcDom = dom;
        rawReader.setVisibility(dom ? View.GONE : View.VISIBLE);
        domReader.setVisibility(dom ? View.VISIBLE : View.GONE);
        if (chipRaw != null) {
            chipRaw.setTextColor(dom ? C_DIM : 0xFF0F1115);
            chipRaw.setBackground(round(dom ? 0x00000000 : C_ACC, 6));
            chipDom.setTextColor(dom ? 0xFF0F1115 : C_DIM);
            chipDom.setBackground(round(dom ? C_ACC : 0x00000000, 6));
        }
        if (dom) {
            if (store.navigation.dom(web.getUrl()).isEmpty()) {
                captureDom();
                return;
            }
        }
        renderSource();
    }

    private CodeReader activeReader() { return srcDom ? domReader : rawReader; }

    private void renderSource() {
        String text = srcDom ? store.navigation.dom(web.getUrl()) : store.navigation.source();
        String info = "";
        if (text.isEmpty()) {
            info = srcDom ? "正在抓取 DOM… 若无结果请在加载完成后刷新"
                    : "尚未取得当前主文档。请开启「拦截 GET」或「CDP」后重新加载网页。";
        }
        activeReader().show(text, CodeDocument.HTML, info, true);
    }

    private void captureDom() {
        long ticket = store.navigation.beginDom();
        renderSource();
        if (ticket == 0) return;
        web.evaluateJavascript("window.__PI_DOM&&window.__PI_DOM(" + ticket + ");", null);
    }

    // ---- 执行 JS ----

    private void runEval() {
        if (evalInput == null || web == null) return;
        final String code = evalInput.getText().toString().trim();
        if (code.length() == 0) return;
        evalInput.setText("");

        String lit;
        try {
            lit = JSONObject.quote(code);
        } catch (Throwable t) {
            lit = "\"\"";
        }
        final Navigation.Page page = store.navigation.current();
        if (evalCspBlocked) {
            runEvalInline(code, page);
            return;
        }

        String js = "(function(){try{var r=eval(" + lit + ");"
                + "return window.__pi_fmt?window.__pi_fmt(r):String(r);}"
                + "catch(e){var m=(e&&e.message)?e.message:String(e);var low=m.toLowerCase();"
                + "return (low.indexOf('unsafe-eval')>=0||low.indexOf('content security policy')>=0"
                + "||low.indexOf('eval() blocked')>=0)?'__PI_EVAL_BLOCKED_BY_CSP__':('ERROR: '+m);}})()";

        web.evaluateJavascript(js, new ValueCallback<String>() {
            public void onReceiveValue(String v) {
                String out = unescape(v);
                if ("__PI_EVAL_BLOCKED_BY_CSP__".equals(out)) {
                    if (store.navigation.current() != page) return;
                    evalCspBlocked = true;
                    runEvalInline(code, page);
                } else {
                    addEvalLog(page, code, out);
                }
            }
        });
    }

    /**
     * eval 被页面 CSP 拦掉时的退路：把代码直接拼进脚本，交给 evaluateJavascript 执行。
     * 宿主注入的脚本不受页面 script-src 约束，所以这里能跑；代价是拿不到 eval 的包装，
     * 只能返回脚本本身的完成值（最后一条语句的值），undefined 会显示成 null。
     */
    private void runEvalInline(final String code, final Navigation.Page page) {
        String js = "try{" + code + "\n}catch(e){'ERROR: '+(e&&e.message?e.message:e)}";
        web.evaluateJavascript(js, new ValueCallback<String>() {
            public void onReceiveValue(String v) {
                addEvalLog(page, code, unescape(v));
            }
        });
    }

    private void addEvalLog(Navigation.Page page, String code, String out) {
        Net.LogItem l = new Net.LogItem();
        l.navId = page.id;
        l.pageUrl = page.url;
        l.level = "eval";
        l.msg = code + "\n→ " + out;
        store.addLog(l);
    }

    private static String unescape(String v) {
        if (v == null) return "null";
        try {
            return String.valueOf(new JSONTokener(v).nextValue());
        } catch (Throwable t) {
            return v;
        }
    }

    private String formatElement(String json) {
        try {
            JSONObject o = new JSONObject(json);
            StringBuilder sb = new StringBuilder();
            sb.append('<').append(o.optString("tag")).append('>');
            String id = o.optString("id");
            if (id.length() > 0) sb.append("  #").append(id);
            String cls = o.optString("cls");
            if (cls.length() > 0) {
                sb.append("\nclass  ").append(cls);
            }
            sb.append("\n\n路径  ").append(o.optString("path"));
            sb.append("\n位置  ").append(o.optString("rect")).append("   (x, y, 宽x高)");
            String tx = o.optString("text");
            if (tx.length() > 0) sb.append("\n文本  ").append(tx);

            sb.append("\n\n── 样式 ──\n");
            kv(sb, "display", o.optString("display"));
            kv(sb, "position", o.optString("position"));
            kv(sb, "color", o.optString("color"));
            kv(sb, "background", o.optString("bg"));
            kv(sb, "font-size", o.optString("fontSize"));
            kv(sb, "font-weight", o.optString("fontWeight"));
            kv(sb, "margin", o.optString("margin"));
            kv(sb, "padding", o.optString("padding"));
            kv(sb, "border", o.optString("border"));
            kv(sb, "z-index", o.optString("zIndex"));
            kv(sb, "overflow", o.optString("overflow"));
            kv(sb, "opacity", o.optString("opacity"));
            return sb.toString();
        } catch (Throwable t) {
            return "解析失败：" + t + "\n\n" + json;
        }
    }

    private void kv(StringBuilder sb, String k, String v) {
        sb.append("  ").append(k);
        for (int i = k.length(); i < 12; i++) sb.append(' ');
        sb.append(v).append('\n');
    }

    private String infoText() {
        StringBuilder sb = new StringBuilder();
        sb.append("版本  PhoneInspect ").append(versionText()).append('\n');
        sb.append("设备  ").append(android.os.Build.MANUFACTURER).append(' ')
                .append(android.os.Build.MODEL).append('\n');
        sb.append("系统  Android ").append(android.os.Build.VERSION.RELEASE)
                .append("  (API ").append(android.os.Build.VERSION.SDK_INT).append(")\n");
        sb.append("屏幕  ").append(getResources().getDisplayMetrics().widthPixels)
                .append(" × ").append(getResources().getDisplayMetrics().heightPixels).append('\n');
        sb.append("模式  ").append(modeName()).append('\n');
        sb.append("协议  ").append(protoName()).append('\n');
        sb.append("记录  ").append(store.recordCount()).append(" 条请求 / ")
                .append(store.logCount()).append(" 条日志\n\n");
        sb.append("说明\n");
        sb.append("· 拦截模式下 GET 请求由原生层重发一次，因此能看到状态码、完整响应头、")
                .append("Set-Cookie 和重定向链。\n");
        sb.append("· 网络导出支持 HAR，默认省略查询参数、敏感头和正文。CDP 下可搜索 SSE 查看实时事件，搜索 CORS 查看跨域请求概览。\n");
        sb.append("· 存储：横滑面板标签，查看当前页面的 Cookie、Local Storage 和 Session Storage。点条目查看值，刷新可重新读取。\n");
        sb.append("· 诊断：横滑标签栏进入，或从请求详情带入域名。仅主动测试根路径，不带登录凭据。\n");
        sb.append("· CDP 直接观察 WebView，不重放。可看内核提供的 POST 请求体、文本响应、Blob 请求和 WebSocket 消息，文件字段可能省略。其他模式只记录 POST 请求信息。\n");
        sb.append("· 页面出现异常时，切到「仅记录」或「关闭」做对比。\n");
        sb.append("· H2 用于探测。未协商到 HTTP/2 时会记录结果，交回 WebView 加载。\n");
        sb.append("· 超过 4 MiB 的响应和流媒体边读边传。流式文本在关闭时从前 8192 字节生成预览。\n");
        sb.append("· 主文档的 3xx 不由工具跟随，交回 WebView 自己跳，否则页面里的相对路径会解析错。\n");
        sb.append("· 点击列表任意请求查看详情，详情内文字可长按选中。\n");
        sb.append("· 「元素」tab：开启拾取后点页面元素，可看标签、选择器路径、尺寸和关键样式。\n");
        sb.append("· 「源码」tab：原文来自拦截层拿到的服务器字节，DOM 是 JS 执行后的序列化结果。\n");
        sb.append("· 「控制台」底部输入框可直接在页面上下文执行 JS。\n");
        sb.append("· 「性能」tab：页面里程碑来自 WebView 的 Performance API，交互后刷新查看长任务和 INP；")
                .append("单条请求详情会给出 DNS / 连接 / TLS / 首字节 / 读取的分阶段耗时。\n");
        sb.append("· 流式响应（大文件、流媒体）的总耗时在内容读取结束时才完整；耗时含调试层重放开销。\n");
        return sb.toString();
    }

    private String versionText() {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            long vc = Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
            return pi.versionName + " (" + vc + ")";
        } catch (Throwable t) {
            return "?";
        }
    }

    // ---- 导出 / 分享 ----

    private boolean writingHar;

    private void exportAll() {
        if (tab != PanelAdapter.TAB_NET) { exportText(buildExport()); return; }
        new AlertDialog.Builder(this).setTitle("导出网络记录")
                .setItems(new String[]{"保存 HAR 1.2…", "分享 TXT…", "保存 TXT…"}, (d, which) -> {
                    if (which == 0) {
                        android.widget.CheckBox include = new android.widget.CheckBox(this);
                        include.setText("包含查询参数、敏感头及可用正文");
                        new AlertDialog.Builder(this).setTitle("保存 HAR 1.2")
                                .setMessage("导出全部 HTTP(S) 记录，不受筛选影响。默认省略查询参数、非必要头和正文。域名、路径与 IP 仍可能敏感。\n\n勾选后可能包含 Cookie、令牌和个人数据，请勿公开分享。")
                                .setView(include).setNegativeButton("取消", null)
                                .setPositiveButton("保存", (dialog, button) -> saveHar(include.isChecked())).show();
                    } else {
                        String text = buildExport();
                        if (text == null) { Toast.makeText(this, "还没有记录", Toast.LENGTH_SHORT).show(); return; }
                        if (which == 1) shareExport(text); else saveExport(text, ".txt");
                    }
                }).setNegativeButton("取消", null).show();
    }

    private void saveHar(boolean full) {
        if (writingHar || pendingExportName != null) return;
        List<Net.Record> records = Har.snapshot(store);
        if (records.isEmpty()) { Toast.makeText(this, "没有可导出的 HTTP(S) 请求", Toast.LENGTH_SHORT).show(); return; }
        writingHar = true;
        new Thread(() -> {
            File temp = null;
            try {
                temp = File.createTempFile("pending-export-", ".har", getCacheDir());
                Har.write(temp, records, full, versionText());
                File file = temp;
                runOnUiThread(() -> {
                    writingHar = false;
                    if (isDestroyed() || isFinishing() || pendingExportName != null) { file.delete(); return; }
                    pickDestination(file, ".har", "application/har+json");
                });
            } catch (Exception e) {
                if (temp != null) temp.delete();
                runOnUiThread(() -> {
                    writingHar = false;
                    if (!isDestroyed()) Toast.makeText(this, "HAR 写入失败", Toast.LENGTH_LONG).show();
                });
            }
        }, "PhoneInspect-HAR").start();
    }

    void exportText(final String text) {
        if (text == null) {
            Toast.makeText(this, "还没有记录", Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("导出")
                .setItems(new String[]{"分享…", "保存到文件…"},
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int which) {
                                if (which == 0) shareExport(text);
                                else saveExport(text, ".txt");
                            }
                        })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 网络、控制台和运行环境拼成一份纯文本，两条出口共用 */
    private String buildExport() {
        int rc = store.recordCount();
        int lc = store.logCount();
        if (rc == 0 && lc == 0) return null;

        StringBuilder sb = new StringBuilder(64 * 1024);
        SimpleDateFormat clock = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z", Locale.US);
        sb.append("# PhoneInspect 导出\n\n");
        sb.append("时间  ").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                .format(new Date())).append('\n');
        sb.append("版本  ").append(versionText()).append('\n');
        sb.append("设备  ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n');
        sb.append("系统  Android ").append(Build.VERSION.RELEASE)
                .append("  (API ").append(Build.VERSION.SDK_INT).append(")\n");
        sb.append("模式  ").append(modeName()).append('\n');
        sb.append("协议  ").append(protoName()).append('\n');
        sb.append("页面  ").append(store.navigation.current().url).append('\n');
        sb.append("记录  ").append(rc).append(" 条请求 / ").append(lc).append(" 条日志\n\n");
        sb.append("# 含请求头、Set-Cookie 与响应头，分享前确认接收方可信。\n\n");

        sb.append("## 网络（按入库顺序）\n\n");
        synchronized (store.records) {
            for (int i = store.records.size() - 1; i >= 0; i--) {
                Net.Record r = store.records.get(i);
                sb.append(Net.exportPrefix(clock, r.time, r.navId))
                        .append(r.method).append(' ').append(r.url).append('\n');
                sb.append("  status=").append(r.status >= 0 ? String.valueOf(r.status) : "-")
                        .append("  ").append(kindName(r.kind))
                        .append("  cost=").append(r.cost).append("ms")
                        .append("  size=").append(r.size).append('B');
                if (r.protocol != null && r.protocol.length() > 0) {
                    sb.append("  proto=").append(r.protocol);
                }
                if (r.ttfbMs > 0) {
                    sb.append("  ttfb=").append(r.ttfbMs).append("ms");
                    if (r.dnsMs > 0) sb.append("  dns=").append(r.dnsMs).append("ms");
                    if (r.tcpMs > 0) sb.append("  tcp=").append(r.tcpMs).append("ms");
                    if (r.tlsMs > 0) sb.append("  tls=").append(r.tlsMs).append("ms");
                    if (r.reused) sb.append("  reused");
                    if (r.wireSize > 0) sb.append("  wire=").append(r.wireSize).append('B');
                }
                if (r.mainFrame) sb.append("  main");
                sb.append('\n');

                if (r.finalUrl != null && r.finalUrl.length() > 0 && !r.finalUrl.equals(r.url)) {
                    sb.append("  final=").append(r.finalUrl).append('\n');
                }
                if (r.note != null && r.note.length() > 0) {
                    sb.append("  note=").append(r.note).append('\n');
                }
                appendBlock(sb, "重定向链", r.chain);
                appendBlock(sb, "请求头", r.requestHeaders);
                appendBlock(sb, "响应头", r.responseHeaders);
                sb.append('\n');
            }
        }

        Navigation.Page pageNow = store.navigation.current();
        Perf.Metrics pm = pageNow.id > 0 ? store.perf.get(pageNow.id) : null;
        if (pm != null) {
            List<Net.Record> perfRecs = new ArrayList<Net.Record>();
            synchronized (store.records) {
                for (int i = 0; i < store.records.size(); i++) {
                    Net.Record r = store.records.get(i);
                    if (r.navId == pageNow.id) perfRecs.add(r);
                }
            }
            sb.append("## 性能（当前页面）\n\n");
            String[] lines = Perf.pageReport(pm, perfRecs).split("\n");
            for (int i = 0; i < lines.length; i++) {
                sb.append("  ").append(lines[i]).append('\n');
            }
            sb.append('\n');
        }

        sb.append("## 控制台（按入库顺序）\n\n");
        synchronized (store.logs) {
            for (int i = store.logs.size() - 1; i >= 0; i--) {
                Net.LogItem l = store.logs.get(i);
                sb.append(Net.exportPrefix(clock, l.time, l.navId))
                        .append('[').append(l.level).append("] ").append(l.msg).append('\n');
            }
        }
        return sb.toString();
    }

    private static void appendBlock(StringBuilder sb, String title, String text) {
        if (text == null || text.length() == 0) return;
        sb.append("  ").append(title).append(":\n");
        String[] lines = text.split("\n");
        for (int i = 0; i < lines.length; i++) {
            sb.append("    ").append(lines[i]).append('\n');
        }
    }

    private static String kindName(int kind) {
        switch (kind) {
            case Net.Record.KIND_CDP: return "CDP 观察";
            case Net.Record.KIND_SKIPPED_BEFORE: return "未重放";
            case Net.Record.KIND_SKIPPED_AFTER: return "已探测未接管";
            case Net.Record.KIND_CANCELED: return "已取消";
            case Net.Record.KIND_FAILED: return "失败";
            default: return "已接管";
        }
    }

    private String modeName() {
        return mode == Net.MODE_CDP ? "CDP" : mode == Net.MODE_INTERCEPT ? "拦截 GET"
                : mode == Net.MODE_RECORD ? "仅记录" : "关闭";
    }

    private String protoName() {
        return mode == Net.MODE_CDP ? "由 WebView 协商" : proto == Net.PROTO_H1 ? "仅 HTTP/1.1"
                : proto == Net.PROTO_H2 ? "探测 HTTP/2" : "自动（h2 优先）";
    }

    private void shareExport(String text) {
        File f;
        try {
            f = writeExportFile(text);
        } catch (Throwable t) {
            Toast.makeText(this, "写导出文件失败：" + t, Toast.LENGTH_SHORT).show();
            return;
        }

        Uri uri = Uri.parse("content://" + getPackageName() + ".export/" + f.getName());
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_STREAM, uri);
        i.putExtra(Intent.EXTRA_SUBJECT, "PhoneInspect 导出");
        i.setClipData(ClipData.newRawUri("export", uri));
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(Intent.createChooser(i, "分享导出"));
        } catch (Throwable t) {
            Toast.makeText(this, "没有可分享的应用", Toast.LENGTH_SHORT).show();
        }
    }

    void saveExport(String text, String extension) {
        if (pendingExportName != null || writingHar) return;
        File pending = null;
        try {
            pending = File.createTempFile("pending-export-", ".txt", getCacheDir());
            try (FileOutputStream out = new FileOutputStream(pending)) {
                out.write(text.getBytes("UTF-8"));
            }
            pickDestination(pending, extension, ".pem".equals(extension) ? "application/x-pem-file" : "text/plain");
        } catch (Exception e) {
            if (pending != null) pending.delete();
            Toast.makeText(this, "无法开始保存：" + e, Toast.LENGTH_SHORT).show();
        }
    }

    private void pickDestination(File pending, String extension, String mime) {
        pendingExportName = pending.getName();
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(mime);
        i.putExtra(Intent.EXTRA_TITLE, "phoneinspect-" + exportStamp() + extension);
        try {
            startActivityForResult(i, REQ_EXPORT_SAVE);
        } catch (Exception e) {
            clearPendingExport();
            Toast.makeText(this, "无法开始保存：" + e, Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_PENDING_EXPORT, pendingExportName);
    }

    private void clearPendingExport() {
        if (pendingExportName != null) {
            new File(getCacheDir(), pendingExportName).delete();
            pendingExportName = null;
        }
    }

    private File writeExportFile(String text) throws Exception {
        File dir = new File(getCacheDir(), "exports");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new Exception("无法创建缓存目录");
        File f = new File(dir, "phoneinspect-" + exportStamp() + ".txt");
        FileOutputStream fos = new FileOutputStream(f);
        try {
            fos.write(text.getBytes("UTF-8"));
            fos.flush();
        } finally {
            try { fos.close(); } catch (Throwable ignored) { }
        }

        // 只留最近 5 份，免得缓存越攒越大
        File[] all = dir.listFiles();
        if (all != null && all.length > 5) {
            Arrays.sort(all, new Comparator<File>() {
                public int compare(File a, File b) {
                    return Long.compare(a.lastModified(), b.lastModified());
                }
            });
            for (int i = 0; i < all.length - 5; i++) all[i].delete();
        }
        return f;
    }

    private static String exportStamp() {
        return new SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(new Date());
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_EXPORT_SAVE) return;

        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            clearPendingExport();
            return;
        }

        if (pendingExportName == null) {
            Toast.makeText(this, "导出内容已丢失", Toast.LENGTH_SHORT).show();
            return;
        }
        File pending = new File(getCacheDir(), pendingExportName);
        pendingExportName = null;
        Uri destination = data.getData();
        new Thread(() -> {
            try {
                if (!pending.isFile()) throw new Exception("导出内容已丢失");
                try (OutputStream out = getContentResolver().openOutputStream(destination)) {
                    if (out == null) throw new Exception("无法写入所选位置");
                    Files.copy(pending.toPath(), out);
                }
                runOnUiThread(() -> Toast.makeText(this, "已保存", Toast.LENGTH_SHORT).show());
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "保存失败：" + e, Toast.LENGTH_SHORT).show());
            } finally {
                pending.delete();
            }
        }, "PhoneInspect-save").start();
    }

    private static void countLabel(TextView view, String title, int shown, int total) {
        String label = title + "\n" + (shown == total ? "" : shown + "/") + total;
        if (android.text.TextUtils.equals(view.getText(), label)) return;
        android.text.SpannableString text = new android.text.SpannableString(label);
        text.setSpan(new android.text.style.RelativeSizeSpan(.82f), title.length() + 1, label.length(), 0);
        view.setText(text);
    }

    private TextView tabBtn(final int t) {
        TextView tv = new TextView(this);
        tv.setText(t == PanelAdapter.TAB_NET ? "网络 0"
                : t == PanelAdapter.TAB_LOG ? "控制台 0"
                : t == PanelAdapter.TAB_ELEM ? "元素"
                : t == PanelAdapter.TAB_SRC ? "源码"
                : t == TAB_PERF ? "性能" : t == TAB_LAB ? "诊断" : t == TAB_STORAGE ? "存储" : "信息");
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tv.setGravity(Gravity.CENTER);
        tv.setMinWidth(dp(t == PanelAdapter.TAB_NET || t == PanelAdapter.TAB_LOG ? 44 : 34));
        tv.setPadding(dp(3), 0, dp(3), 0);
        tv.setClickable(true);
        tv.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { setTab(t); }
        });
        return tv;
    }

    private TextView smallBtn(String s, final Runnable r) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tv.setTextColor(C_DIM);
        tv.setPadding(dp(7), dp(5), dp(7), dp(5));
        tv.setClickable(true);
        tv.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { r.run(); }
        });
        return tv;
    }

    private TextView iconBtn(String s, final Runnable r) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
        t.setTextColor(C_DIM);
        t.setGravity(Gravity.CENTER);
        t.setMinWidth(dp(36));
        t.setHeight(dp(36));
        t.setClickable(true);
        t.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { r.run(); }
        });
        return t;
    }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }

    private LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    private int dp(int v) {
        return PanelAdapter.dp(this, v);
    }

    void diagnose(Net.Record record) {
        setTab(TAB_LAB);
        setExpanded(true);
        lab.from(record);
    }

    private void setExpanded(boolean value) {
        if (value && pickOn) togglePick();
        expanded = value;
        expand.setText(value ? "半屏" : "全屏");
        ViewGroup.LayoutParams params = panel.getLayoutParams();
        params.height = value ? ViewGroup.LayoutParams.MATCH_PARENT : panelHeight();
        panel.setLayoutParams(params);
        applyPanel();
    }

    public void onBackPressed() {
        if (panelOn && tab == PanelAdapter.TAB_SRC && activeReader().closeSearch()) return;
        if (expanded) { setExpanded(false); return; }
        if (web != null && web.canGoBack()) {
            web.goBack();
            return;
        }
        if (panel != null && panel.getVisibility() == View.VISIBLE) {
            panelOn = false;
            applyPanel();
            return;
        }
        super.onBackPressed();
    }

    public void onConfigurationChanged(Configuration cfg) {
        super.onConfigurationChanged(cfg);
        // 只有面板高度真的变了才重设。键盘弹出/收起也会走到这里（configChanges 里声明了
        // keyboardHidden），无条件 setLayoutParams 会触发一次多余的 relayout，
        // 和 WebView 的 IME 处理撞在一起会导致键盘弹起后立刻收起。
        if (panel == null) return;
        int h = panelHeight();
        ViewGroup.LayoutParams space = panelSpace.getLayoutParams();
        if (space.height != h) {
            space.height = h;
            panelSpace.setLayoutParams(space);
        }
        ViewGroup.LayoutParams p = panel.getLayoutParams();
        if (!expanded && p.height != h) {
            p.height = h;
            panel.setLayoutParams(p);
        }
    }

    /** 键盘弹出时把面板收起来，给页面留出空间，也避免固定高度的面板把 WebView 挤成 0 */
    private void setupImeWatcher(final View root) {
        root.getViewTreeObserver().addOnGlobalLayoutListener(
                new ViewTreeObserver.OnGlobalLayoutListener() {
                    public void onGlobalLayout() {
                        Rect r = new Rect();
                        root.getWindowVisibleDisplayFrame(r);
                        int rootH = root.getRootView().getHeight();
                        boolean open = (rootH - r.height()) > rootH / 4;
                        if (open != imeOpen) {
                            imeOpen = open;
                            applyPanel();
                        } else if (open) {
                            // 键盘一直开着时，焦点可能从地址栏换到控制台输入框，
                            // 每帧校正一次底边（padding 没变就什么都不做）
                            fitAboveKeyboard();
                        }
                    }
                });
    }

    /**
     * 1.3.5 为了让页面输入框不被面板挤扁，加了「键盘一弹就收起面板」。
     * 但控制台的输入框本身就在面板里，收起面板等于把要输入的那一行藏起来。
     * 现在按焦点来源分开处理：
     * - 焦点在面板里（控制台执行 JS）→ 面板保留，把内容顶到键盘上沿；
     * - 焦点在页面或地址栏 → 仍按原逻辑收起面板，给 WebView 让出空间。
     */
    private void applyPanel() {
        if (panel == null) return;
        boolean typingInPanel = imeOpen && panel.hasFocus();
        boolean show = panelOn && (expanded || !imeOpen || typingInPanel);
        panelSpace.setVisibility(show ? View.VISIBLE : View.GONE);
        boolean changed = (panel.getVisibility() == View.VISIBLE) != show;
        panel.setVisibility(show ? View.VISIBLE : View.GONE);
        if (changed && show) refreshCounts();
        if (changed && tab == TAB_STORAGE) {
            if (show) storage.refresh(); else storage.reset();
        }
        fitAboveKeyboard();
    }

    /**
     * 键盘盖住多少就往上顶多少。
     * 窗口若已被 adjustResize 缩过，overlap 天然是 0，不会顶两次。
     */
    private void fitAboveKeyboard() {
        if (rootView == null) return;
        if (!imeOpen || panel == null || panel.getVisibility() != View.VISIBLE) {
            if (rootView.getPaddingBottom() != 0) rootView.setPadding(0, 0, 0, 0);
            return;
        }
        Rect r = new Rect();
        rootView.getWindowVisibleDisplayFrame(r);
        int[] loc = new int[2];
        rootView.getLocationOnScreen(loc);
        int overlap = loc[1] + rootView.getHeight() - r.bottom;
        if (overlap < 0) overlap = 0;
        if (rootView.getPaddingBottom() != overlap) {
            rootView.setPadding(0, 0, 0, overlap);
        }
    }

    @Override protected void onStart() {
        super.onStart();
        store.attach(refreshListener);
        refreshCounts();
    }

    @Override protected void onStop() {
        store.detach(refreshListener);
        super.onStop();
    }

    protected void onDestroy() {
        if (storage != null) storage.reset();
        if (lab != null) lab.destroy();
        cdpSession++;
        if (cdp != null) cdp.stop();
        store.detach(refreshListener);
        if (detail != null) detail.dismiss();
        if (rawReader != null) rawReader.clear();
        if (domReader != null) domReader.clear();
        store.main.removeCallbacks(perfCollectTask);
        try {
            if (web != null) {
                web.removeJavascriptInterface("PI");
                web.destroy();
            }
        } catch (Throwable ignored) { }
        super.onDestroy();
    }
}
