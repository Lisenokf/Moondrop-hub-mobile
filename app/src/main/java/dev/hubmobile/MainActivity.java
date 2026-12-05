package dev.hubmobile;

import android.app.*;
import android.content.*;
import android.hardware.usb.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import androidx.webkit.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    static final String ORIGIN="https://hub.moondroplab.tech", PERM="dev.hubmobile.USB_PERMISSION";
    static final String LOCAL_ORIGIN="https://appassets.androidplatform.net", LOCAL_PAGE=LOCAL_ORIGIN+"/offline/offline.html";
    boolean offline=true;
    String currentOrigin(){return offline?LOCAL_ORIGIN:ORIGIN;}
    void toggleOffline(){new AlertDialog.Builder(this).setTitle(offline?"Открыть онлайн-режим?":"Открыть автономный режим?").setMessage("USB будет отключён; несохранённые изменения страницы могут потеряться.").setPositiveButton("Продолжить",(d,w)->{allowWrites=false;writeSwitch.setChecked(false);getPreferences(MODE_PRIVATE).edit().putBoolean("offlineMode",!offline).apply();recreate();}).setNegativeButton("Отмена",null).show();}
    static final int VID=0x35d8, PID=0x98d4, REPORT=0x4b, PICK=100, SAVE=101;
    final ExecutorService io=Executors.newSingleThreadExecutor();
    final StringBuilder journal=new StringBuilder();
    final Set<String> approved=ConcurrentHashMap.newKeySet();
    UsbManager usb; WebView web; TextView status; Switch writeSwitch;
    volatile boolean allowWrites=false, destroyed=false;
    boolean desktop=true; String mobileUa; long pageGeneration=0;
    FitViewport viewport; boolean fullscreen=false; ScriptHandler startupScript; String bridgeSource, viewportSource;
    int lastViewportW=-1,lastViewportH=-1; boolean viewportReady=false;
    int viewportMode=1;
    static final int[][] VIEWPORTS={{0,0},{1280,800},{1440,900},{1920,1080}};
    static final String[] VIEWPORT_NAMES={"Обычный (как v0.1)","1280 × 800 — крупнее","1440 × 900 — стандарт","1920 × 1080 — больше элементов"};
    // Keep WebView at the Android viewport size. Scaling the native WebView
    // beyond its parent bounds can make hardware-accelerated tiles disappear.
    class FitViewport extends FrameLayout {
        FitViewport(){super(MainActivity.this);setBackgroundColor(0xff101010);}
    }
    void configureViewport(){
        WebSettings settings=web.getSettings();
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setTextZoom(100);
        // Only on a NEW WebView. Reload alone can retain the old page scale.
        web.setInitialScale(0);
    }
    String viewportScript(int pxW,int pxH){
        if(viewportMode==0)return "";
        double density=getResources().getDisplayMetrics().density;
        double dw=pxW/density,dh=pxH/density;
        // Fit BOTH dimensions. If the screen is wider than the target,
        // enlarge the CSS viewport rather than cutting off its lower half.
        double scale=Math.min(1.0,Math.min(dw/VIEWPORTS[viewportMode][0],dh/VIEWPORTS[viewportMode][1]));
        scale=Math.max(0.1,scale);
        int width=(int)Math.ceil(dw/scale),height=(int)Math.ceil(dh/scale);
        return "\n;("+viewportSource+")("+width+","+height+","+String.format(Locale.ROOT,"%.6f",scale)+");";
    }
    void syncViewport(){
        if(destroyed||bridgeSource==null||viewportSource==null)return;
        int w=web.getWidth(),h=web.getHeight();if(w<=0||h<=0)return;
        if(viewportReady&&w==lastViewportW&&h==lastViewportH)return;
        lastViewportW=w;lastViewportH=h;
        String js=viewportScript(w,h);
        if(startupScript!=null)startupScript.remove();
        startupScript=WebViewCompat.addDocumentStartJavaScript(web,bridgeSource+js,Collections.singleton(ORIGIN));
        if(!viewportReady){viewportReady=true;web.loadUrl(ORIGIN+"/");}
        else if(!js.isEmpty()&&trusted(Uri.parse(web.getUrl()==null?"":web.getUrl())))web.evaluateJavascript(js,null);
    }
    void restartViewport(int mode){
        // A new Activity creates a fresh WebView without inherited page zoom.
        // The existing onDestroy closes the HID session; write access is revoked first.
        viewportMode=mode;getPreferences(MODE_PRIVATE).edit().putInt("viewportMode",mode).apply();
        allowWrites=false;writeSwitch.setChecked(false);recreate();
    }
    void showScreenMenu(){
        String[] options={VIEWPORT_NAMES[0],VIEWPORT_NAMES[1],VIEWPORT_NAMES[2],VIEWPORT_NAMES[3],fullscreen?"Выйти из полноэкранного режима":"Полноэкранный режим","Уменьшить −","Увеличить +","Вписать заново (перезапуск)","Показать размеры страницы"};
        new AlertDialog.Builder(this).setTitle("Экран · "+VIEWPORT_NAMES[viewportMode]).setItems(options,(dialog,index)->{
            if(index<4||index==7){int mode=index<4?index:viewportMode;
                if(session!=null||allowWrites)new AlertDialog.Builder(this).setTitle("Перезапустить страницу?").setMessage("Сохрани изменения PEQ. USB будет переподключён, разрешение записи сброшено.").setPositiveButton("Продолжить",(d,w)->restartViewport(mode)).setNegativeButton("Отмена",null).show();
                else restartViewport(mode);
            }
            else if(index==4){fullscreen=!fullscreen;applyFullscreen();}
            else if(index==5||index==6){web.zoomBy(index==5?0.8f:1.25f);}
            else if(trusted(Uri.parse(web.getUrl()==null?"":web.getUrl()))){web.evaluateJavascript("JSON.stringify({inner:[innerWidth,innerHeight],screen:[screen.width,screen.height],dpr:devicePixelRatio,document:[document.documentElement.clientWidth,document.documentElement.clientHeight],visual:window.visualViewport?{width:visualViewport.width,height:visualViewport.height,scale:visualViewport.scale}:null,meta:Array.from(document.querySelectorAll('meta[name=viewport]'),m=>m.content)})",value->{String info="WebView px: "+web.getWidth()+" × "+web.getHeight()+"\n"+value;log("Viewport "+info);new AlertDialog.Builder(this).setTitle("Размеры страницы").setMessage(info).setPositiveButton("OK",null).setNeutralButton("Копировать",(d,w)->((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Viewport",info))).show();});}
        }).setNegativeButton("Закрыть",null).show();
    }
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);out.putBoolean("desktopMode",desktop);out.putBoolean("fullscreenMode",fullscreen);}
    String desktopUa(){java.util.regex.Matcher m=java.util.regex.Pattern.compile("Chrome/([0-9.]+)").matcher(mobileUa);String ver=m.find()?m.group(1):"120.0.0.0";return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/"+ver+" Safari/537.36";}
    String assetText(String name)throws IOException{try(InputStream in=getAssets().open(name)){ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);return out.toString("UTF-8");}}
    void applyFullscreen(){
        View decor=getWindow().getDecorView();
        if(Build.VERSION.SDK_INT>=30){WindowInsetsController c=getWindow().getInsetsController();if(c!=null){if(fullscreen){c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);c.hide(WindowInsets.Type.systemBars());}else c.show(WindowInsets.Type.systemBars());}}
        else decor.setSystemUiVisibility(fullscreen?(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY):0);
        status.setVisibility(fullscreen?View.GONE:View.VISIBLE);
    }
    int dp(float x){return Math.round(x*getResources().getDisplayMetrics().density);}
    void compact(Button b){b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(0);b.setMinimumHeight(0);b.setTextSize(12);b.setPadding(dp(9),0,dp(9),0);b.setLayoutParams(new LinearLayout.LayoutParams(-2,dp(42)));}

    volatile Session session; volatile JavaScriptReplyProxy eventProxy;
    Pending permission; ValueCallback<Uri[]> fileCallback; Pending savePending; String saveText;
    static class Pending { final String id; final JavaScriptReplyProxy proxy; Pending(String i,JavaScriptReplyProxy p){id=i;proxy=p;} }
    static JSONObject obj(Object... kv) {JSONObject j=new JSONObject();try{for(int i=0;i<kv.length;i+=2)j.put((String)kv[i],kv[i+1]);}catch(JSONException e){throw new IllegalArgumentException(e);}return j;}
    static JSONArray array(byte[] data,int from,int to){JSONArray a=new JSONArray();for(int i=from;i<to;i++)a.put(data[i]&255);return a;}
    static boolean supported(UsbDevice d){return d!=null&&d.getVendorId()==VID&&d.getProductId()==PID;}
    boolean trusted(Uri u){return u!=null&&"https".equals(u.getScheme())&&(offline?"appassets.androidplatform.net":"hub.moondroplab.tech").equals(u.getHost())&&(u.getPort()==-1||u.getPort()==443)&&(!offline||"/offline/offline.html".equals(u.getPath())||"/".equals(u.getPath())||u.getPath()==null||u.getPath().isEmpty());}
    void log(String s){runOnUiThread(()->{if(destroyed)return;String line=String.format(Locale.ROOT,"%tT %s\n",new Date(),s);journal.append(line);if(journal.length()>24000)journal.delete(0,journal.length()-24000);status.setText(s.startsWith("RX ")||s.startsWith("TX ")?(s.length()>24?s.substring(0,24)+" …":s):s);});}
    void reply(Pending p,boolean ok,Object value,String name){if(p==null)return;JSONObject j=ok?obj("id",p.id,"ok",true,"value",value==null?JSONObject.NULL:value):obj("id",p.id,"ok",false,"error",String.valueOf(value),"name",name);runOnUiThread(()->{if(!destroyed)try{p.proxy.postMessage(j.toString());}catch(Exception ignored){}});}
    void ok(Pending p,Object v){reply(p,true,v,null);} void fail(Pending p,Exception e){log("Ошибка: "+e.getMessage());reply(p,false,e.getMessage(),e instanceof SecurityException?"NotAllowedError":"NetworkError");}
    void event(JSONObject j){runOnUiThread(()->{JavaScriptReplyProxy p=eventProxy;if(!destroyed&&p!=null)try{p.postMessage(j.toString());}catch(Exception ignored){}});}
    UsbDevice lookup(String key){UsbDevice d=usb.getDeviceList().get(key);if(!supported(d))throw new SecurityException("Only FreeDSP Mini is supported");return d;}
    List<UsbDevice> candidates(){List<UsbDevice> list=new ArrayList<>();for(UsbDevice d:usb.getDeviceList().values())if(supported(d))list.add(d);return list;}
    final BroadcastReceiver receiver=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){
        UsbDevice d=i.getParcelableExtra(UsbManager.EXTRA_DEVICE);String action=i.getAction();
        if(PERM.equals(action)){Pending p=permission;permission=null;if(p==null)return;if(supported(d)&&i.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED,false)&&usb.hasPermission(d)){approved.add(d.getDeviceName());enableApprovedWrites();describeApproved(p,d);}else{log("USB-доступ отклонён");ok(p,new JSONArray());}}
        else if(UsbManager.ACTION_USB_DEVICE_DETACHED.equals(action)&&supported(d)){approved.remove(d.getDeviceName());allowWrites=false;writeSwitch.setChecked(false);if(permission!=null){ok(permission,new JSONArray());permission=null;}String key=d.getDeviceName();io.execute(()->{if(session!=null&&session.key.equals(key))closeSession();});event(obj("event","disconnect","key",key));log("FreeDSP Mini отключён");}
        else if(UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(action)&&supported(d))log("FreeDSP Mini обнаружен. Нажми Start connecting.");
    }};
    @Override public void onCreate(Bundle b){super.onCreate(b);usb=(UsbManager)getSystemService(USB_SERVICE);
        offline=false;
        if(b!=null){fullscreen=b.getBoolean("fullscreenMode");}
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(0xff17212a);
        LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);Button screen=new Button(this);screen.setText("Экран");screen.setOnClickListener(v->showScreenMenu());bar.addView(screen);Button scan=new Button(this);scan.setText("USB");scan.setOnClickListener(v->scan());bar.addView(scan);Button logs=new Button(this);logs.setText("Лог");logs.setOnClickListener(v->showLog());bar.addView(logs);Button reload=new Button(this);reload.setText("↻");reload.setOnClickListener(v->web.reload());bar.addView(reload);
        writeSwitch=new Switch(this);writeSwitch.setText("Запись");bar.addView(writeSwitch);writeSwitch.setOnCheckedChangeListener((button,checked)->{if(!checked){allowWrites=false;return;}if(allowWrites)return;new AlertDialog.Builder(this).setTitle("Разрешить изменение DSP?").setMessage("Сохрани текущий пресет, отключи наушники от ушей или выключи усилитель. Разрешаются только известные команды PEQ и Gain. Экспериментальная версия, аппаратная проверка не выполнена.").setPositiveButton("Разрешить",(d,w)->{allowWrites=true;log("Запись разрешена до отключения или перезагрузки страницы");}).setNegativeButton("Отмена",(d,w)->writeSwitch.setChecked(false)).setOnCancelListener(d->writeSwitch.setChecked(false)).show();});
        Button switchMode=new Button(this);switchMode.setText("Назад");switchMode.setOnClickListener(v->finish());bar.addView(switchMode,0);
        if(offline){screen.setVisibility(View.GONE);writeSwitch.setVisibility(View.GONE);}
        for(int j=0;j<bar.getChildCount();j++)if(bar.getChildAt(j) instanceof Button)compact((Button)bar.getChildAt(j));
        writeSwitch.setTextSize(12);HorizontalScrollView toolbar=new HorizontalScrollView(this);toolbar.setHorizontalScrollBarEnabled(false);toolbar.addView(bar,new FrameLayout.LayoutParams(-2,-2));root.addView(toolbar,new LinearLayout.LayoutParams(-1,-2));
        status=new TextView(this);status.setSingleLine(true);status.setEllipsize(android.text.TextUtils.TruncateAt.END);status.setTextSize(11);status.setPadding(dp(8),dp(2),dp(8),dp(2));status.setTextColor(0xffb5c5ce);root.addView(status);
        viewportMode=Math.max(0,Math.min(VIEWPORTS.length-1,getPreferences(MODE_PRIVATE).getInt("viewportMode",1)));
        web=new WebView(this);viewport=new FitViewport();viewport.addView(web,new FrameLayout.LayoutParams(-1,-1));root.addView(viewport,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);
        IntentFilter filter=new IntentFilter(PERM);filter.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);filter.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);if(Build.VERSION.SDK_INT>=33)registerReceiver(receiver,filter,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(receiver,filter);
        WebSettings s=web.getSettings();mobileUa=s.getUserAgentString();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setAllowFileAccess(false);s.setAllowContentAccess(true);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);s.setSupportZoom(true);s.setBuiltInZoomControls(true);s.setDisplayZoomControls(false);s.setUseWideViewPort(true);s.setLoadWithOverviewMode(true);configureViewport();if(offline){s.setLoadWithOverviewMode(false);s.setSupportZoom(false);s.setBuiltInZoomControls(false);}else if(desktop)s.setUserAgentString(desktopUa());if(fullscreen)applyFullscreen();
        final WebViewAssetLoader loader=new WebViewAssetLoader.Builder().addPathHandler("/offline/",new WebViewAssetLoader.AssetsPathHandler(this)).build();
        web.setWebViewClient(new WebViewClient(){@Override public WebResourceResponse shouldInterceptRequest(WebView w,WebResourceRequest r){if(!offline)return null;Uri u=r.getUrl();if("https".equals(u.getScheme())&&"appassets.androidplatform.net".equals(u.getHost())&&(u.getPort()==-1||u.getPort()==443)&&Arrays.asList("/offline/offline.html","/offline/offline.css","/offline/offline.js","/offline/peq-core.js").contains(u.getPath())){WebResourceResponse res=loader.shouldInterceptRequest(u);if(res!=null)return res;}return new WebResourceResponse("text/plain","UTF-8",403,"Blocked",Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));}@Override public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r){if(!r.isForMainFrame())return false;if(trusted(r.getUrl()))return false;log("Внешняя навигация заблокирована: "+r.getUrl().getHost());return true;}@Override public void onPageStarted(WebView w,String url,android.graphics.Bitmap f){pageGeneration++;allowWrites=false;writeSwitch.setChecked(false);eventProxy=null;if(permission!=null){ok(permission,new JSONArray());permission=null;}io.execute(()->closeSession());if(!trusted(Uri.parse(url)))w.stopLoading();}@Override public void onPageFinished(WebView w,String url){}@Override public void onReceivedError(WebView w,WebResourceRequest r,WebResourceError e){if(r.isForMainFrame())log("Ошибка сайта: "+e.getDescription());}});
        web.setWebChromeClient(new WebChromeClient(){@Override public boolean onConsoleMessage(ConsoleMessage m){log("JS: "+m.message());return true;}@Override public boolean onShowFileChooser(WebView w,ValueCallback<Uri[]> cb,FileChooserParams params){if(!trusted(Uri.parse(w.getUrl()==null?"":w.getUrl())))return false;if(fileCallback!=null)fileCallback.onReceiveValue(null);fileCallback=cb;Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);try{startActivityForResult(pick,PICK);return true;}catch(Exception e){fileCallback=null;cb.onReceiveValue(null);return true;}}});
        if(!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)||!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)){log("Обнови Android System WebView: мост не поддерживается");return;}
        try{Set<String> origins=Collections.singleton(currentOrigin());WebViewCompat.addWebMessageListener(web,"HubNative",origins,(view,message,origin,main,proxy)->{if(main&&trusted(origin)){String data=message.getData();if(data!=null)handle(data,proxy);}});bridgeSource=assetText("hid.js");if(offline){startupScript=WebViewCompat.addDocumentStartJavaScript(web,bridgeSource,origins);web.loadUrl(LOCAL_PAGE);return;}viewportSource=assetText("viewport.js");web.addOnLayoutChangeListener((v,l,t,r,bottom,ol,ot,orr,ob)->{if(r-l!=orr-ol||bottom-t!=ob-ot)web.post(()->syncViewport());});web.post(()->syncViewport());}catch(Exception e){log("Ошибка инициализации: "+e.getMessage());}
    }
    void scan(){List<UsbDevice> list=candidates();if(list.isEmpty()){log("FreeDSP Mini 35D8:98D4 не найден");return;}for(UsbDevice d:list){log(String.format(Locale.ROOT,"USB %04X:%04X, permission=%s, interfaces=%d",d.getVendorId(),d.getProductId(),usb.hasPermission(d),d.getInterfaceCount()));for(int i=0;i<d.getInterfaceCount();i++){UsbInterface f=d.getInterface(i);log("IF "+f.getId()+" alt="+f.getAlternateSetting()+" class="+f.getInterfaceClass()+" endpoints="+f.getEndpointCount());for(int k=0;k<f.getEndpointCount();k++){UsbEndpoint ep=f.getEndpoint(k);log(String.format(Locale.ROOT,"EP %02X type=%d max=%d",ep.getAddress(),ep.getType(),ep.getMaxPacketSize()));}}}}
    void showLog(){final String text=journal.toString();ScrollView sv=new ScrollView(this);TextView t=new TextView(this);t.setTextIsSelectable(true);t.setText(text);t.setPadding(16,12,16,12);sv.addView(t);new AlertDialog.Builder(this).setTitle("Диагностика").setView(sv).setPositiveButton("Закрыть",null).setNeutralButton("Копировать",(d,w)->((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Hub log",text))).show();}
    JSONObject info(UsbDevice d,JSONArray collections){return obj("key",d.getDeviceName(),"vendorId",VID,"productId",PID,"productName","FreeDSP Mini","collections",collections==null?new JSONArray():collections);}
    void enableApprovedWrites(){if(!offline){allowWrites=true;writeSwitch.setChecked(true);log("USB: чтение и запись DSP разрешены");}}
    void describeApproved(Pending p,UsbDevice d){io.execute(()->{try{JSONArray collections=new JSONArray();if(session!=null&&session.key.equals(d.getDeviceName()))collections=session.collections;else{UsbDeviceConnection c=usb.openDevice(d);if(c!=null)try{for(int j=0;j<d.getInterfaceCount();j++){UsbInterface f=d.getInterface(j);if(f.getInterfaceClass()!=UsbConstants.USB_CLASS_HID||f.getAlternateSetting()!=0)continue;byte[] desc=new byte[4096];int n=c.controlTransfer(0x81,6,0x2200,f.getId(),desc,desc.length,800);if(n>0&&hasReport(desc,n)){collections=describe(desc,n);break;}}}finally{c.close();}}ok(p,new JSONArray().put(info(d,collections)));}catch(Exception e){fail(p,e);}});}
    void request(Pending p,JSONObject m){final long requestPage=pageGeneration;if(permission!=null){reply(p,false,"USB permission request already pending","InvalidStateError");return;}List<UsbDevice> list=candidates();if(list.isEmpty()){log("USB: FreeDSP Mini не обнаружен");ok(p,new JSONArray());return;}UsbDevice d=list.get(0);JSONArray filters=m.optJSONArray("filters");if(filters!=null&&filters.length()>0){boolean match=false;for(int i=0;i<filters.length();i++){JSONObject f=filters.optJSONObject(i);if(f!=null&&f.optInt("vendorId",VID)==VID&&f.optInt("productId",PID)==PID)match=true;}if(!match){ok(p,new JSONArray());return;}}
        new AlertDialog.Builder(this).setTitle("Подключить FreeDSP Mini?").setMessage("Разрешить интерфейсу Hub Mobile подключиться к этому USB-устройству? Будут разрешены чтение и запись PEQ/Gain. Сохрани текущий пресет и снизь громкость перед настройкой. Перепрошивка заблокирована.").setPositiveButton("Подключить",(a,w)->{try{if(requestPage!=pageGeneration||destroyed||!trusted(Uri.parse(web.getUrl()==null?"":web.getUrl())))throw new SecurityException("Page changed");if(usb.hasPermission(d)){approved.add(d.getDeviceName());enableApprovedWrites();describeApproved(p,d);return;}if(permission!=null)throw new IllegalStateException("Another USB request pending");permission=p;Intent i=new Intent(PERM).setPackage(getPackageName());int flags=PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=31?PendingIntent.FLAG_MUTABLE:0);usb.requestPermission(d,PendingIntent.getBroadcast(this,1,i,flags));}catch(Exception e){permission=null;fail(p,e);}}).setNegativeButton("Отмена",(a,w)->ok(p,new JSONArray())).setOnCancelListener(a->ok(p,new JSONArray())).show();
    }
    void handle(String data,JavaScriptReplyProxy proxy){if(data.length()>6*1024*1024)return;JSONObject m;try{m=new JSONObject(data);}catch(Exception e){return;}Pending p=new Pending(m.optString("id"),proxy);eventProxy=proxy;String op=m.optString("op");if(op.equals("request")){request(p,m);return;}if(op.equals("export")){export(p,m);return;}
        io.execute(()->{try{if(destroyed)return;String key=m.optString("key");switch(op){case "list":JSONArray result=new JSONArray();for(UsbDevice d:candidates())if(approved.contains(d.getDeviceName())&&usb.hasPermission(d))result.put(info(d,session!=null&&session.key.equals(d.getDeviceName())?session.collections:null));ok(p,result);break;
            case "open": UsbDevice d=lookup(key);if(!approved.contains(key)||!usb.hasPermission(d))throw new SecurityException("USB not approved");closeSession();session=new Session(d);ok(p,info(d,session.collections));session.start();break;
            case "close":if(session!=null&&session.key.equals(key))closeSession();ok(p,null);break;
            case "forget":approved.remove(key);if(session!=null&&session.key.equals(key))closeSession();ok(p,null);break;
            case "send": requireSession(key).send(m,false);ok(p,null);break;
            case "sendFeature": requireSession(key).send(m,true);ok(p,null);break;
            case "getFeature": ok(p,requireSession(key).getFeature(m.optInt("reportId",-1)));break;
            default: throw new IllegalArgumentException("Unknown operation: "+op);}}
            catch(Exception e){fail(p,e);}});
    }
    Session requireSession(String k){Session x=session;if(x==null||!x.active||!x.key.equals(k))throw new IllegalStateException("USB not open");return x;}
    void closeSession(){Session x=session;session=null;if(x!=null)x.close();}
    // USB HID class transport; the audio interfaces are never claimed.
    class Session {
        final String key; final UsbDeviceConnection conn; UsbInterface iface; UsbEndpoint input,output; JSONArray collections=new JSONArray(); volatile boolean active=true; Thread reader; long lastEqFlash=0,lastOffsetFlash=0;
        Session(UsbDevice d)throws Exception{key=d.getDeviceName();conn=usb.openDevice(d);if(conn==null)throw new IOException("openDevice failed");try{List<UsbInterface> hid=new ArrayList<>();for(int i=0;i<d.getInterfaceCount();i++){UsbInterface f=d.getInterface(i);if(f.getInterfaceClass()==UsbConstants.USB_CLASS_HID&&f.getAlternateSetting()==0)hid.add(f);}for(UsbInterface f:hid){if(!conn.claimInterface(f,true))continue;byte[] desc=new byte[4096];int n=conn.controlTransfer(0x81,6,0x2200,f.getId(),desc,desc.length,800);boolean report=n>0&&hasReport(desc,n);log("HID IF "+f.getId()+": descriptor="+n+", report 4B="+report);if(report||(n<=0&&hid.size()==1)){iface=f;collections=describe(desc,Math.max(0,n));break;}conn.releaseInterface(f);}if(iface==null)throw new IOException("No matching HID interface");for(int i=0;i<iface.getEndpointCount();i++){UsbEndpoint e=iface.getEndpoint(i);if(e.getType()!=UsbConstants.USB_ENDPOINT_XFER_INT)continue;if(e.getDirection()==UsbConstants.USB_DIR_IN&&input==null)input=e;else if(e.getDirection()==UsbConstants.USB_DIR_OUT&&output==null)output=e;}if(input==null)throw new IOException("No interrupt IN endpoint");log("HID открыт: IF "+iface.getId()+", OUT="+(output!=null)+", IN max="+input.getMaxPacketSize());}catch(Exception e){if(iface!=null)conn.releaseInterface(iface);conn.close();throw e;}}
        void start(){reader=new Thread(()->{byte[] b=new byte[Math.max(64,input.getMaxPacketSize())];while(active){try{int n=conn.bulkTransfer(input,b,b.length,200);if(!active)break;if(n>0){int id=b[0]&255;if(id!=REPORT){log("RX: unexpected report "+id);continue;}log("RX "+hex(b,n));event(obj("event","inputreport","key",key,"reportId",id,"data",array(b,1,n)));}}catch(Exception e){if(active)log("RX: "+e.getMessage());break;}}},"hub-hid-reader");reader.start();}
        void send(JSONObject m,boolean feature)throws Exception{int id=m.getInt("reportId");if(id!=REPORT)throw new SecurityException("Unsupported report ID: "+id);JSONArray a=m.getJSONArray("data");if(a.length()<2||a.length()>63)throw new IOException("Expected 2..63 payload bytes, got "+a.length());byte[] b=new byte[64];b[0]=(byte)id;for(int i=0;i<a.length();i++){int v=a.getInt(i);if(v<0||v>255)throw new IOException("Invalid byte");b[i+1]=(byte)v;}int cat=b[1]&255, sub=b[2]&255;
            if(feature)throw new SecurityException("Feature writes disabled in alpha");
            if(offline){if(cat!=0x80||!(sub==3||sub==9||sub==12||sub==15||sub==35))throw new SecurityException("Offline alpha: read commands only");for(int k=3;k<b.length;k++)if(k==5&&sub==9){if((b[k]&255)>7)throw new SecurityException("Invalid band");}else if(b[k]!=0)throw new SecurityException("Invalid read payload");}
            if(cat==0x80){/* Read category per published reverse-engineered protocol. */}
            else if(cat==1&&allowWrites&&(sub==1||sub==3||sub==4||sub==9||sub==10||sub==15||sub==35)){
                validateWrite(b,sub);
                if(sub==1||sub==4){long last=sub==1?lastEqFlash:lastOffsetFlash;
                    if(last!=0&&SystemClock.elapsedRealtime()-last<2000)throw new SecurityException("Flash save rate limited (2 s)");}
            }
            else {log("BLOCKED cat="+cat+" sub="+sub+" enabled="+allowWrites+" packet="+hex(b,Math.min(16,b.length)));
                throw new SecurityException("Blocked command category="+cat+" sub="+sub+" (not in allowlist or write not enabled)");}
            int n;if(output!=null)n=conn.bulkTransfer(output,b,b.length,1200);else n=conn.controlTransfer(0x21,9,0x0200|id,iface.getId(),b,b.length,1200);log("TX "+hex(b,b.length)+" result="+n);if(n!=b.length)throw new IOException("USB SET_REPORT/OUT returned "+n+" of "+b.length);
            if(cat==1&&(sub==1||sub==4)){long now=SystemClock.elapsedRealtime();if(sub==1)lastEqFlash=now;else lastOffsetFlash=now;log("Flash save command submitted (sub="+sub+"); verify after reconnect");}
        }
        JSONArray getFeature(int id)throws Exception{if(id!=REPORT)throw new SecurityException("Unsupported report ID");byte[] b=new byte[64];int n=conn.controlTransfer(0xa1,1,0x0300|id,iface.getId(),b,b.length,1200);if(n<1|| (b[0]&255)!=id)throw new IOException("GET_REPORT returned "+n);return array(b,1,n);}
        void close(){active=false;if(reader!=null)try{reader.join(450);}catch(InterruptedException ignored){}try{conn.releaseInterface(iface);}finally{conn.close();}log("HID закрыт");}
    }
    static void validateWrite(byte[] b,int sub){if(sub==1||sub==4){if((b[3]&255)!=0)throw new SecurityException("Invalid flash save frame");for(int i=4;i<64;i++)if(b[i]!=0)throw new SecurityException("Flash save contains unexpected data");}if(sub==3||sub==35){int gain=(short)((b[4]&255)|((b[5]&255)<<8));if(sub==3?(gain>0||gain< -18*256||gain%256!=0):(gain>12*256||gain< -30*256))throw new SecurityException("Gain outside Mini limits");}if(sub==15&&(b[4]&255)>7)throw new SecurityException("Invalid preset slot");if(sub==9&&((b[5]&255)>7||(b[36]&255)!=7||(b[34]&255)>5))throw new SecurityException("Invalid PEQ packet");if(sub==9&&(b[34]&255)!=0){int q=(b[30]&255)|((b[31]&255)<<8);int gain=(short)((b[32]&255)|((b[33]&255)<<8));int f=(b[28]&255)|((b[29]&255)<<8);if(q<26||q>2560||gain< -18*256||gain>12*256||f<20||f>20000)throw new SecurityException("PEQ outside Mini limits");}if(sub==10&&(b[3]&255)>7)throw new SecurityException("Invalid band index");}
    static String hex(byte[] b,int n){StringBuilder s=new StringBuilder();for(int i=0;i<Math.min(n,64);i++)s.append(String.format(Locale.ROOT,"%02X ",b[i]&255));return s.toString().trim();}
    static boolean hasReport(byte[] b,int n){for(int i=0;i<n;){int p=b[i++]&255;if(p==0xfe){if(i+2>n)break;int l=b[i]&255;i+=2+l;continue;}int l=p&3;if(l==3)l=4;if(i+l>n)break;if((p&0xfc)==0x84&&l==1&&(b[i]&255)==REPORT)return true;i+=l;}return false;}
    static JSONArray describe(byte[] b,int n){JSONArray result=new JSONArray();int page=0,usage=0,depth=0;for(int i=0;i<n;){int p=b[i++]&255;if(p==0xfe){if(i+2>n)break;int l=b[i]&255;i+=2+l;continue;}int l=p&3;if(l==3)l=4;if(i+l>n)break;int val=0;for(int j=0;j<l;j++)val|=(b[i+j]&255)<<(8*j);i+=l;switch(p&0xfc){case 0x04:page=val;break;case 0x08:usage=val;break;case 0xa0:if(depth++==0)result.put(obj("usagePage",usage>>>16!=0?usage>>>16:page,"usage",usage&65535,"type",val,"children",new JSONArray(),"inputReports",new JSONArray().put(obj("reportId",REPORT,"items",new JSONArray())),"outputReports",new JSONArray().put(obj("reportId",REPORT,"items",new JSONArray())),"featureReports",new JSONArray()));break;case 0xc0:depth=Math.max(0,depth-1);break;}}return result;}
    void export(Pending p,JSONObject m){if(savePending!=null){reply(p,false,"Save already active","InvalidStateError");return;}String text=m.optString("text");if(text.getBytes(StandardCharsets.UTF_8).length>1024*1024){reply(p,false,"Export too large","DataError");return;}String name=m.optString("name","preset.txt").replaceAll("[^\\p{L}\\p{N}._ -]","_");savePending=p;saveText=text;Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("text/plain").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,name);try{startActivityForResult(i,SAVE);}catch(Exception e){savePending=null;saveText=null;fail(p,e);}}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request==PICK&&fileCallback!=null){fileCallback.onReceiveValue(result==RESULT_OK&&data!=null&&data.getData()!=null?new Uri[]{data.getData()}:null);fileCallback=null;}else if(request==SAVE&&savePending!=null){Pending p=savePending;String text=saveText;savePending=null;saveText=null;if(result!=RESULT_OK||data==null||data.getData()==null){reply(p,false,"Save cancelled","AbortError");return;}try(OutputStream out=getContentResolver().openOutputStream(data.getData())){if(out==null)throw new IOException("No output stream");out.write(text.getBytes(StandardCharsets.UTF_8));ok(p,null);}catch(Exception e){fail(p,e);}}}
    @Override protected void onDestroy(){destroyed=true;allowWrites=false;try{unregisterReceiver(receiver);}catch(Exception ignored){}io.execute(()->closeSession());io.shutdown();web.destroy();super.onDestroy();}
}
