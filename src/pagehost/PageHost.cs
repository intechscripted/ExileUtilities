using System;
using System.Drawing;
using System.IO;
using System.Globalization;
using System.Runtime.InteropServices;
using System.Windows.Forms;
using Microsoft.Web.WebView2.Core;

internal static class Program {
    [STAThread] static int Main(string[] args) {
        try {
            if (args.Length != 4) return 2;
            return Host.Run(new IntPtr(long.Parse(args[0])),args[1],args[2],args[3]);
        } catch(Exception e) { Console.Error.WriteLine(e.GetBaseException().Message);return 2; }
    }
}

internal sealed class Host : Control {
    [DllImport("user32.dll")] static extern bool GetClientRect(IntPtr window,out Rectangle rect);
    [DllImport("user32.dll")] static extern bool IsWindow(IntPtr window);
    [DllImport("user32.dll")] static extern bool SetProcessDpiAwarenessContext(IntPtr context);
    [DllImport("user32.dll")] static extern IntPtr SetFocus(IntPtr hwnd);
    const string Root="https://minebounds.com/";
    readonly IntPtr parent;
    readonly string initial, profile;
    readonly string mapMods;
    bool CanPin {get {return mapMods!="none";}}
    readonly Timer resize=new Timer();
    CoreWebView2Controller controller;
    CoreWebView2 web;
    string error;
    volatile string location = "hide";
    string sentLocation;
    void ReadLocations() {
        try {
            string line;
            while ((line=Console.In.ReadLine())!=null) {
                if (line=="hide") location=line;
                else if (line.StartsWith("self:",StringComparison.Ordinal) && line.Length<=20) {
                    var p=line.Substring(5).Split(',');
                    if (p.Length==2 && Coordinate(p[0],1000000) && Coordinate(p[1],1000000)
                        && p[0][0]!='-' && p[1][0]!='-') location=line;
                }
            }
        } catch(IOException) { }
    }
    void SendLocation(bool force) {
        if (closing || web==null || !MapPage(web.Source)) {sentLocation=null;return;}
        string value=location;
        if (force || value!=sentLocation) {
            web.PostWebMessageAsString(value);
            sentLocation=value;
        }
    }
    bool closing;

    Host(IntPtr owner,string page,string data,string mods) {
        mapMods=mods;
        parent=owner; initial=page; profile=data;
        BackColor=Color.FromArgb(19,28,34);
    }
    protected override CreateParams CreateParams {get {var cp=base.CreateParams;cp.Parent=parent;cp.Style=unchecked((int)0x56000000);return cp;}}
    static bool Allowed(string raw) {
        Uri u;return Uri.TryCreate(raw,UriKind.Absolute,out u) && u.Scheme=="https" &&
            (u.Host=="minebounds.com" || u.Host=="www.minebounds.com") && u.UserInfo.Length==0 && u.IsDefaultPort && (u.AbsolutePath.TrimEnd('/' )=="/worldmap" || u.AbsolutePath=="/wiki" || u.AbsolutePath.StartsWith("/wiki/",StringComparison.Ordinal));
    }
    static bool MapPage(string source) {return Allowed(source) && new Uri(source).AbsolutePath.TrimEnd('/')=="/worldmap";}
    static bool Coordinate(string raw,int limit) {
        int value;
        return raw.Length<=9 && int.TryParse(raw,NumberStyles.AllowLeadingSign,CultureInfo.InvariantCulture,out value)
            && value>=-limit && value<=limit && value.ToString(CultureInfo.InvariantCulture)==raw;
    }
    void SendDestination(string payload) {
        if(payload.Length>200)return;
        var parts=payload.Split('\t');
        if(parts.Length!=4 || !Coordinate(parts[0],30000000) || !Coordinate(parts[1],4096) || !Coordinate(parts[2],30000000))return;
        string name=parts[3];
        if(name.Length==0 || name.Length>120 || name.Trim()!=name)return;
        foreach(char c in name)if(char.IsControl(c) || char.GetUnicodeCategory(c)==UnicodeCategory.Format || c=='\u2028' || c=='\u2029')return;
        Console.Out.WriteLine("EU_PIN "+Convert.ToBase64String(System.Text.Encoding.UTF8.GetBytes(payload)));
        Console.Out.Flush();
    }
    void Go(string page){ if(web!=null){web.Navigate(Root+page);controller.MoveFocus(CoreWebView2MoveFocusReason.Programmatic);} }
    void Fit() {
        if (!IsWindow(parent)){ Finish();return; }
        Rectangle r;
        if(GetClientRect(parent,out r)) {
            int x=r.Width/20, y=r.Height/20;
            var area=new Rectangle(x,y,Math.Max(1,r.Width-2*x),Math.Max(1,r.Height-2*y));
            if(Bounds!=area) Bounds=area;
        }
        if(controller!=null)controller.Bounds=ClientRectangle;
    }
    void Finish(){ if(closing)return;closing=true;resize.Stop();if(controller!=null)controller.Close(); SetFocus(parent);Application.ExitThread(); }
    async void Start(object sender, EventArgs e) {
        Application.Idle-=Start;
        new System.Threading.Thread(ReadLocations){IsBackground=true}.Start();
        try {
            CoreWebView2Environment.SetLoaderDllFolderPath(AppDomain.CurrentDomain.BaseDirectory);
            var env=await CoreWebView2Environment.CreateAsync(null,profile,null);
            controller=await env.CreateCoreWebView2ControllerAsync(Handle);
            web=controller.CoreWebView2;
            web.Settings.AreHostObjectsAllowed=false;web.Settings.AreDevToolsEnabled=false;
            web.Settings.AreDefaultContextMenusEnabled=false;
            web.Settings.IsPasswordAutosaveEnabled=false;
            web.Settings.IsGeneralAutofillEnabled=false;
            controller.AllowExternalDrop=false;
            web.PermissionRequested+=(o,p)=>p.State=CoreWebView2PermissionState.Deny;
            web.ScreenCaptureStarting+=(o,p)=>{p.Cancel=true;p.Handled=true;};
            web.BasicAuthenticationRequested+=(o,p)=>p.Cancel=true;
            web.ClientCertificateRequested+=(o,p)=>{p.Cancel=true;p.Handled=true;};
            web.ServerCertificateErrorDetected+=(o,p)=>p.Action=CoreWebView2ServerCertificateErrorAction.Cancel;
            web.LaunchingExternalUriScheme+=(o,p)=>p.Cancel=true;
            web.FrameNavigationStarting+=(o,n)=>{if(!Allowed(n.Uri))n.Cancel=true;};
            using(var reader=new StreamReader(typeof(Host).Assembly.GetManifestResourceStream("Panel.js")))
                await web.AddScriptToExecuteOnDocumentCreatedAsync(reader.ReadToEnd().Replace("/*EU_MAP_MODS*/'none'","'"+mapMods+"'"));
            web.WebMessageReceived+=(o,msg)=>{
                if(closing || !Allowed(msg.Source) || !Allowed(web.Source) || msg.Source!=web.Source)return;
                var wire=msg.WebMessageAsJson;
                if(wire.Length>2048)return;
                if (wire=="\"get-location\"") {SendLocation(true);return;}
                if (wire=="\"get-back-state\"") {
                    SendBackState();
                    return;
                }
                if (wire=="\"wiki-back\"") {
                    var path=new Uri(web.Source).AbsolutePath;
                    if ((path=="/wiki" || path.StartsWith("/wiki/",StringComparison.Ordinal)) && web.CanGoBack) web.GoBack();
                    return;
                }
                if(wire=="\"close\"")BeginInvoke((Action)Finish);
            };
            web.HistoryChanged+=(o,n)=>SendBackState();
            web.NavigationStarting+=(o,n)=>{if(!Allowed(n.Uri))n.Cancel=true;};
            web.NewWindowRequested+=(o,n)=>{
                n.Handled=true;
                if(closing || !n.IsUserInitiated)return;
                const string waypoint=Root+"__exileutilities_waypoint#";
                if(n.Uri.StartsWith(waypoint,StringComparison.Ordinal)){
                    var frame=n.OriginalSourceFrameInfo;
                    if(CanPin && MapPage(web.Source) && frame!=null &&
                       frame.FrameId==web.FrameId && frame.Source==web.Source && n.Uri.Length<=2048){
                        SendDestination(Uri.UnescapeDataString(n.Uri.Substring(waypoint.Length)));
                    }
                    return;
                }
                if(Allowed(n.Uri))web.Navigate(n.Uri);
            };
            web.DownloadStarting+=(o,n)=>n.Cancel=true;

            controller.AcceleratorKeyPressed+=(o,k)=>{
                if(k.VirtualKey==27 && k.KeyEventKind==CoreWebView2KeyEventKind.KeyDown){k.Handled=true;BeginInvoke((Action)Finish);}
            };
            Fit();controller.IsVisible=true;
#if LOCAL_TEST
            web.AddWebResourceRequestedFilter("*",CoreWebView2WebResourceContext.All);
            bool backTest=initial=="wiki/items/test_recipe";
            bool checkingPolicy=false;
            int backStep=0;
            web.WebResourceRequested+=(o,e2)=>{
                if(backTest) {
                    var html="<main><a id='ingredient' href='/wiki/items/test_ingredient'>Ingredient</a></main>";
                    e2.Response=env.CreateWebResourceResponse(new MemoryStream(System.Text.Encoding.UTF8.GetBytes(html)),200,"OK","Content-Type: text/html; charset=utf-8");
                    return;
                }
                if(initial.StartsWith("wiki/items#") && new Uri(e2.Request.Uri).AbsolutePath=="/wiki/items"){
                    var fixture="<nav></nav><main><input placeholder='Search 900 items' oninput=\"if(this.value==='Advanced Thread'){document.querySelector('main a').hidden=false}\"><a href='/wiki/items/thread_advanced' hidden><strong>Advanced Thread</strong><small>Material</small></a></main>";
                    var bytes=System.Text.Encoding.UTF8.GetBytes(fixture);
                    e2.Response=env.CreateWebResourceResponse(new MemoryStream(bytes),200,"OK","Content-Type: text/html; charset=utf-8");
                    return;
                }
                var stream=new MemoryStream(System.Text.Encoding.UTF8.GetBytes("<header><div><button>English (USD)</button><a href='/login'>Login</a></div><nav><a href='/shop'>Shop</a><a href='/worldmap'>World Map</a><a href='/wiki'>Wiki</a><button>play.minebounds.com</button></nav></header><main><input id='search' value='Grotto'><aside class='wm-card'><h2>Sewer Rats</h2><p>X 83 &middot; Y 104 &middot; Z 229</p></aside></main>"));
                e2.Response=env.CreateWebResourceResponse(stream,200,"OK","Content-Type: text/html; charset=utf-8");
            };
            web.NavigationCompleted+=async(o,n)=>{
                try {
                    if(initial=="wiki/items/test_policy") {
                        if(checkingPolicy)return;
                        checkingPolicy=true;
                        if(!n.IsSuccess || web.Settings.AreHostObjectsAllowed || controller.AllowExternalDrop
                            || web.Settings.IsPasswordAutosaveEnabled || web.Settings.IsGeneralAutofillEnabled
                            || Allowed("https://example.org/wiki") || Allowed(Root+"shop")
                            || !Allowed(Root+"wiki/items/test_recipe") || !MapPage(Root+"worldmap"))
                            throw new Exception("Browser policy check failed");
                        bool blocked=false;
                        web.NavigationStarting+=(s,navigation)=>{
                            if(navigation.Uri=="https://example.org/wiki" && navigation.Cancel)blocked=true;
                        };
                        await web.ExecuteScriptAsync("location.assign('https://example.org/wiki')");
                        for(int i=0;i<40 && !blocked;i++)await System.Threading.Tasks.Task.Delay(25);
                        if(!blocked)throw new Exception("Navigation policy check failed");
                        Finish();return;
                    }
                    if(backTest) {
                        if(!n.IsSuccess)throw new Exception("Test page failed to load");
                        bool recipe=new Uri(web.Source).AbsolutePath=="/wiki/items/test_recipe";
                        if(recipe!=(backStep!=1))throw new Exception("Back opened the wrong page");
                        string state="";
                        for(int i=0;i<40 && state!="true";i++) {
                            state=await web.ExecuteScriptAsync("(()=>{const b=document.getElementById('eu-wiki-back');return !!b && !b.hidden && b.disabled==="+(recipe?"true":"false")+"})()");
                            if(state!="true")await System.Threading.Tasks.Task.Delay(25);
                        }
                        if(state!="true")throw new Exception("Incorrect Back button state");
                        backStep++;
                        if(backStep==1)await web.ExecuteScriptAsync("document.getElementById('ingredient').click()");
                        else if(backStep==2)await web.ExecuteScriptAsync("document.getElementById('eu-wiki-back').click()");
                        else Finish();
                        return;
                    }
                    if(initial.StartsWith("wiki/items#") && new Uri(web.Source).AbsolutePath=="/wiki/items")return;
                    if(initial.StartsWith("wiki/items#") && new Uri(web.Source).AbsolutePath!="/wiki/items/thread_advanced")
                        throw new Exception("Finder selected the wrong item");
                    var check=await web.ExecuteScriptAsync(@"document.querySelectorAll('#eu-panel-tabs a').length===2 &&
                        document.querySelector('#eu-panel-tabs [aria-current]').pathname=== (location.pathname.startsWith('/wiki')?'/wiki':'/worldmap') &&
                        !document.querySelector('header').getBoundingClientRect().height &&
                        document.getElementById('search').getBoundingClientRect().height>0 &&
                        document.getElementById('search').value==='Grotto'");
                    Rectangle frame;GetClientRect(parent,out frame);
                    if(!n.IsSuccess || check!="true" || Left!=frame.Width/20 || Top!=frame.Height/20 || controller.Bounds!=ClientRectangle)
                        throw new Exception("Panel tabs, page content or inset failed: "+check);
                    if(initial=="worldmap"){
                        await web.CallDevToolsProtocolMethodAsync("Runtime.evaluate",
                            @"{""expression"":""document.querySelector('[data-eu-pin]').click()"",""userGesture"":true}");
                        await System.Threading.Tasks.Task.Delay(200);
                        if(!CanPin && await web.ExecuteScriptAsync("document.querySelector('[data-eu-map-required]')?.textContent.includes('Install Charted 0.4.2+26.4 or Xaero')")!="true")
                            throw new Exception("Missing map mod requirement");
                    }
                    await web.ExecuteScriptAsync("window.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape'}))");
                } catch(Exception ex){error=ex.Message;Finish();}
            };
            Go(initial);
#else
            Go(initial);
#endif
        } catch(WebView2RuntimeNotFoundException){
            error="Install Microsoft Edge WebView2 Runtime (Evergreen x64), then reopen this page.";Finish();
        } catch(Exception ex){error=ex.GetBaseException().Message;Finish();}
    }
    void SendBackState() {
        if (!closing && web!=null && Allowed(web.Source))
            web.PostWebMessageAsString(web.CanGoBack ? "back:yes" : "back:no");
    }
    internal static int Run(IntPtr parent,string page,string data,string mods){
        if(mods!="none" && mods!="charted" && mods!="xaero" && mods!="both")return 2;
        bool itemPage=System.Text.RegularExpressions.Regex.IsMatch(page,@"\Awiki/items(?:/[a-zA-Z0-9_-]+|#eu-item=[a-zA-Z0-9%+._*~-]*&model=[a-zA-Z0-9%+._*~-]*)\z");
        bool mobPage=System.Text.RegularExpressions.Regex.IsMatch(page,@"\Awiki/(?:mobs/[a-z0-9_-]+|giant-sludge|basilisk|gemstone-scorpion|infested-one|devourer)\z");
        if(!IsWindow(parent) || page.Length>4096 || (!itemPage && !mobPage && page!="worldmap" && page!="wiki" && page!="wiki/events"))return 2;
        SetProcessDpiAwarenessContext(new IntPtr(-4));
        Application.EnableVisualStyles();WindowsFormsSynchronizationContext.AutoInstall=true;
        using(var host=new Host(parent,page,data,mods)){
            var handle=host.Handle; host.Visible=true;host.Fit();host.resize.Interval=100;
            host.resize.Tick+=(o,e)=>{host.Fit();host.SendLocation(false);};host.resize.Start();
            Application.Idle+=host.Start;Application.Run();
            if(host.error!=null){Console.Error.WriteLine(host.error);return 2;}return 0;
        }
    }
}





