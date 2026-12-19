"""Replace the embedded, resource-compatible module in the verified Suli 2.1 baseline."""
import hashlib, io, re, sys
from pathlib import Path
from zipfile import ZipFile
from android_xml import Xml, ANDROID

BASE = "fd772059743008fd5f23ce31cd821c83f694ac8afe9f08691074459963047761"
ASSET = "assets/suli-shower.apk"
SIG = re.compile(r"META-INF/(?:MANIFEST\.MF|[^/]+\.(?:SF|RSA|DSA|EC))$", re.I)

import struct
from android_table import Table, NONE, h, w, offsets, put, header
from android_xml import START, END, View
def remap_value(block, position, index_map):
    if block[position + 3] == 3:
        put(block, position + 4, index_map[w(block, position + 4)])



def merge(host, shower, resource_paths):
    base, module=Table(host),Table(shower)
    assert base.package_id == 127 and module.package_id == 128 and not module.values.styles_count
    base.values.rename("宿里","Solu校园")
    wind=next(iter(base.variants["drawable","nebula_ui_dryer_badge"]))
    for icon in ("icon_chuifengji","icon_chuifengji_normal","icon_rchui"):
        for path in base.variants.get(("drawable",icon),()):
            base.values.rename(path,wind)
    index_map = [
        base.values.append(resource_paths.get(value, value)) for value in module.values.names
    ]

    module_package = bytearray(module.pkg)
    for position, kind, part in module.parts:
        if kind != 0x201:
            continue
        entries = w(part, 16)
        for relative in offsets(part).values():
            entry = position + entries + relative
            size, flags = struct.unpack_from("<HH", module_package, entry)
            if flags & 8:
                if flags >> 8 == 3:
                    put(module_package, entry + 4, index_map[w(module_package, entry + 4)])
            elif flags & 1:
                count = w(module_package, entry + 12)
                for i in range(count):
                    remap_value(module_package, entry + size + i * 12 + 4, index_map)
            else:
                remap_value(module_package, entry + size, index_map)


    result=bytearray(host[:h(host,2)])
    count=0
    for position,kind,b in base.top:
        if kind==1:b=base.values.build()
        if kind==0x200 and w(b,8)==128:
            b=module_package
            count+=1
        result.extend(b)
    assert count==1
    put(result,4,len(result))
    assert Table(result).pkg == base.pkg
    return result

def catalog(*docs):
    result = {}
    for doc in docs:
        for element in doc.nodes.values():
            for attr in element.attrs:
                rid = doc.resource_id(attr[1])
                if rid:
                    result[(doc.string(attr[0]), doc.string(attr[1]))] = rid
    return result


def string_attr(element, name):
    attr = element.get(name)
    return element.doc.string(attr[6]) if attr and attr[5] == 3 else None


class Element:
    """A generated binary XML element, optionally with child elements."""

    def __init__(self, doc, name, attrs, children=()):
        key = doc.pool.index(name)
        start = header(START, 16, 36) + struct.pack("<IIIIHHHHHH", 1, NONE, NONE, key, 20, 20, 0, 0, 0, 0)
        self.node = View(doc, start, -1)
        self.end = header(END, 16, 24) + struct.pack("<IIII", 1, NONE, NONE, key)
        self.children = children
        for key, attribute in attrs.items():
            if isinstance(attribute, tuple):
                kind, value = attribute
                if kind == 3:
                    self.node.set(key, value)
                else:
                    self.node.set(key, 0)
                    row = self.node.get(key)
                    row[5], row[6] = kind, value
            else:
                self.node.set(key, attribute)

    def build(self):
        return self.node.build() + b"".join(child.build() for child in self.children) + self.end



def receivers(doc, module):
    doc.catalog=catalog(doc)
    doc.catalog[(ANDROID,"resource")]=0x01010025
    doc.catalog.setdefault((ANDROID,"label"),0x01010001)
    doc.catalog.setdefault((ANDROID,"name"),0x01010003)
    doc.catalog.setdefault((ANDROID,"permission"),0x01010006)
    doc.catalog.setdefault((ANDROID,"exported"),0x01010010)
    app=next(x for x in doc.root.children if x.name()=="application")
    if not any(string_attr(x,"name")=="android.permission.RECEIVE_BOOT_COMPLETED" for x in doc.root.children):
        doc.insert(doc.root,"uses-permission",{"name":"android.permission.RECEIVE_BOOT_COMPLETED"},before=app)
    if not any(string_attr(x,"name")=="android.permission.WAKE_LOCK" for x in doc.root.children):
        doc.insert(doc.root,"uses-permission",{"name":"android.permission.WAKE_LOCK"},before=app)
    if not any(string_attr(x,"name")=="android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS" for x in doc.root.children):
        doc.insert(doc.root,"uses-permission",{"name":"android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS"},before=app)
    if not any(string_attr(x,"name")=="android.permission.SCHEDULE_EXACT_ALARM" for x in doc.root.children):
        doc.insert(doc.root,"uses-permission",{"name":"android.permission.SCHEDULE_EXACT_ALARM"},before=app)
    for name,title in [("Next","下一节 2×2"),("Today","今日课程 4×2"),("Timeline","课程时间轴 4×4"),("Week","本周课表 4×5"),("","")]:
        attrs={"name":"com.nebula.suli.SchoolReceiver"+("$"+name if name else ""),"exported":(0x12,0)}
        actions=["android.appwidget.action.APPWIDGET_UPDATE"] if name else ["android.intent.action."+s for s in ("BOOT_COMPLETED","MY_PACKAGE_REPLACED","TIME_SET","TIMEZONE_CHANGED","DATE_CHANGED","USER_UNLOCKED")]+["android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"]
        kids=[Element(doc,"intent-filter",{},[Element(doc,"action",{"name":s}) for s in actions])]
        if name:
            attrs["label"]="Solu校园 · "+title
            kids.append(Element(doc,"meta-data",{"name":"android.appwidget.provider","resource":(1,module.names["xml","zz_"+name.lower()].rid)}))
        doc.notes[app.end].append((Element(doc,"receiver",attrs,kids),b""))
    laundry_actions=["android.intent.action."+s for s in ("BOOT_COMPLETED","MY_PACKAGE_REPLACED","TIME_SET","TIMEZONE_CHANGED","USER_UNLOCKED")]+["android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"]
    doc.notes[app.end].append((Element(doc,"receiver",{"name":"com.nebula.suli.LaundryReceiver","exported":(0x12,0)},[
        Element(doc,"intent-filter",{},[Element(doc,"action",{"name":s}) for s in laundry_actions])
    ]),b""))
    doc.notes[app.end].append((Element(doc,"service",{
        "name":"com.nebula.suli.LaundryNoticeListener",
        "exported":(0x12,1),
        "label":"Solu校园洗烘自动同步",
        "permission":"android.permission.BIND_NOTIFICATION_LISTENER_SERVICE"
    },[
        Element(doc,"intent-filter",{},[Element(doc,"action",{"name":"android.service.notification.NotificationListenerService"})])
    ]),b""))

def build(base, module, out, number, dex, bridge):
    if hashlib.sha256(base.read_bytes()).hexdigest() != BASE or number < 450:
        raise ValueError("Wrong baseline or release code")
    with ZipFile(base) as old, ZipFile(module) as new, ZipFile(io.BytesIO(old.read(ASSET))) as before:

        manifest = Xml(new.read("AndroidManifest.xml")).root
        package = manifest.get("package", None)
        version_name = string_attr(manifest, "versionName")
        if (not package or manifest.doc.string(package[6]) != "com.hualala.linyu"
                or not version_name
                or manifest.get("versionCode")[6] != number):
            raise ValueError("Expected the Solu module with the same version code as the host")
        prior=Table(before.read("resources.arsc"))
        current=Table(new.read("resources.arsc"))
        mismatch=[k for k,v in prior.names.items() if k not in current.names or current.names[k].rid!=v.rid]
        assert not mismatch, mismatch[:10]
        paths={k:"res/suli-shower/"+k[4:] for k in new.namelist() if k.startswith("res/") and not k.endswith("/")}
        extras={v:new.read(k) for k,v in paths.items() if v not in old.namelist() or old.read(v)!=new.read(k)}
        allowed={"app_logo.png","ic_launcher.xml","ic_launcher_round.xml","ic_launcher.png","ic_launcher_round.png","widget_preview_1x1.png","network_security_config.xml"}
        assert all("/zz_" in k or k.split("/")[-1] in allowed for k in extras),list(extras)[:30]
        from campus_style import host_styles
        extras.update(host_styles(old))
        logo=new.read("res/drawable-nodpi-v4/app_logo.png")
        host_table=Table(old.read("resources.arsc"))
        extras["assets/solu-campus.png"]=new.read("res/drawable-nodpi-v4/zz_wishdrift_campus.png")
        extras["assets/solu-service-extra.webp"]=new.read("assets/solu-service-extra.webp")
        extras["assets/solu-service-express.png"]=new.read("assets/solu-service-express.png")
        for hc_asset in new.namelist():
            if hc_asset.startswith("assets/") and not hc_asset.endswith("/") and hc_asset != ASSET and hc_asset not in old.namelist():
                if hc_asset.startswith("assets/licenses/") or hc_asset.endswith((".js", ".html")):
                    extras[hc_asset] = new.read(hc_asset)
        wind_path=next(iter(host_table.variants["drawable","nebula_ui_dryer_badge"]))
        extras[wind_path]=new.read("res/drawable/zz_solu_wind.xml")
        densities={"res/u3.png":"mdpi","res/SD.png":"hdpi","res/jy.png":"xhdpi","res/D2.png":"xxhdpi","res/CG.png":"xxxhdpi",
                   "res/Kt.png":"hdpi","res/lW.png":"xhdpi","res/ZP.png":"xxhdpi","res/oj.png":"xxhdpi"}
        assert host_table.variants["mipmap","ic_launcher"] | host_table.variants["mipmap","ic_launcher_beta"] | host_table.variants["drawable","logo"] == set(densities)
        for path,density in densities.items():
            extras[path]=new.read("res/mipmap-"+density+"-v4/ic_launcher.png")
        extras["classes4.dex"]=bridge.read_bytes()
        extras["resources.arsc"]=merge(old.read("resources.arsc"),new.read("resources.arsc"),paths)
        extras["classes5.dex"]=dex.read_bytes()
        assert "classes5.dex" not in old.namelist()
        classes = b"".join(new.read(p) for p in new.namelist() if p.endswith(".dex"))
        for expected in (b"course/WeekScreenKt;", b"course/WeekSheetsKt;", b"course/WeekModelKt;", b"course/SchoolLive;", b"course/DashboardKt;", b"course/CampusImportKt;", b"course/Imports;", b"card/CampusScreenKt;", b"card/CardIsland;", b"card/CampusApi;", b"card/CardSession;", b"card/RechargeScreenKt;", b"laundry/LaundryScreenKt;", b"laundry/LaundryIsland;", b"laundry/UjingQrParser;", b"handycode/HandyCodeView;", b"express/ExpressScreenKt;"):
            if expected not in classes:
                raise ValueError("Missing campus implementation")
        doc = Xml(old.read("AndroidManifest.xml"))
        doc.catalog = {(ANDROID, "name"): 0x01010003}
        doc.pool.rename("宿里","Solu校园")
        doc.root.set("versionName",version_name).set("versionCode",number)
        queries = next(n for n in doc.root.children if n.name()=="queries")
        doc.insert(queries,"package",{"name":"com.kust.campuscard"})
        doc.insert(queries,"package",{"name":"com.eg.android.AlipayGphone"})
        doc.insert(queries,"package",{"name":"com.midea.vm.washer"})
        doc.insert(queries,"package",{"name":"com.xunmeng.pinduoduo"})
        doc.insert(queries,"package",{"name":"com.jingdong.app.mall"})
        receivers(doc,current)
        with ZipFile(out,"x") as result:
            for entry in old.infolist():
                path = entry.filename
                if SIG.fullmatch(path):
                    continue
                data = (doc.build() if path=="AndroidManifest.xml" else
                        module.read_bytes() if path==ASSET else extras[path] if path in extras else old.read(path))
                result.writestr(path,data,compress_type=entry.compress_type)
            for path,data in extras.items():
                if path not in old.namelist():result.writestr(path,data)
    with ZipFile(base) as old, ZipFile(out) as built:
        assert not built.testzip()
        assert all(built.read(k)==old.read(k) for k in built.namelist() if k not in extras and k not in (ASSET,"AndroidManifest.xml"))
        assert built.read(ASSET) == module.read_bytes()

if __name__ == "__main__":
    build(*map(Path,sys.argv[1:4]),int(sys.argv[4]),Path(sys.argv[5]),Path(sys.argv[6]))
