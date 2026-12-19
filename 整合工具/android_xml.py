
from collections import defaultdict
import re
import struct
from android_table import NONE,Strings,chunks,h,w,pack,put,header

ANDROID="http://schemas.android.com/apk/res/android"
AUTO="http://schemas.android.com/apk/res-auto"
START,END=0x102,0x103

class View:
    def __init__(self,doc,b,event):
        self.doc,self.event=doc,event
        self.head=h(b,2)
        self.ns,self.key,offset,width,count=struct.unpack_from('<IIHHH',b,self.head)
        assert width==20
        offset+=self.head
        self.prefix=b[:offset]
        self.attrs=[list(struct.unpack_from('<IIIHBBI',b,offset+20*i)) for i in range(count)]
        self.special=[]
        for i in range(3):
            position=h(b,self.head+14+2*i)
            self.special.append(tuple(self.attrs[position-1][:2]) if position else None)
        self.children=[]
        self.parent=None
        self.end=None
        self.edited=False
        self.original=b

    def name(self):return self.doc.string(self.key)
    def get(self,key,ns=ANDROID):
        return next((a for a in self.attrs if self.doc.string(a[0])==ns and self.doc.string(a[1])==key),None)
    def subclass(self,name):
        # Keep the original ID and attributes and use a compatible Android view subclass.
        index=self.doc.pool.index(name)
        prefix=bytearray(self.prefix)
        put(prefix,self.head+4,index)
        off,tag,data=self.doc.events[self.end]
        assert tag==END and w(data,h(data,2)+4)==self.key
        end=bytearray(data)
        put(end,h(end,2)+4,index)
        self.doc.events[self.end]=(off,tag,bytes(end))
        self.key=index
        self.prefix=bytes(prefix)
        self.edited=True

    def id_value(self):
        a=self.get('id')
        return a[6] if a else None
    def delete(self,key,ns=ANDROID):
        a=self.get(key,ns)
        if a:
            self.attrs.remove(a)
            self.edited=True
    def set(self,key,value,ns=ANDROID):
        a=self.get(key,ns)
        if a is None:
            rid=self.doc.catalog.get((ns,key),0)
            if not rid:raise KeyError(f"Unknown attribute {ns} {key}")
            a=[self.doc.pool.index(ns),self.doc.attribute_index(key,rid),NONE,8,0,0,0]
            self.attrs.append(a)
        kind,value=self.doc.typed(value)
        a[2]=value if kind==3 else NONE
        a[5],a[6]=kind,value
        self.edited=True
        return self
    def build(self):
        if not self.edited:return self.original
        prefix=bytearray(self.prefix)
        items=sorted(self.attrs,key=lambda a:self.doc.resource_id(a[1]))
        struct.pack_into('<H',prefix,self.head+12,len(items))
        for i,key in enumerate(self.special):
            idx=next((j for j,a in enumerate(items,1) if tuple(a[:2])==key),0)
            struct.pack_into('<H',prefix,self.head+14+2*i,idx)
        put(prefix,4,len(prefix)+20*len(items))
        return bytes(prefix)+b''.join(struct.pack('<IIIHBBI',*a) for a in items)

class Xml:
    def __init__(self,b,catalog=None,names=None):
        self.b=b
        self.events=list(chunks(b,8))
        self.pool=Strings(next(data for _,t,data in self.events if t==1))
        self.map=[]
        for _,t,data in self.events:
            if t==0x180:
                self.map=list(struct.unpack_from(f'<{(len(data)-h(data,2))//4}I',data,h(data,2)))
        self.catalog=catalog or {}
        self.names=names or {}
        self.nodes={}
        stack=[]
        self.notes=defaultdict(list)
        for i,(_,t,data) in enumerate(self.events):
            if t==START:
                item=View(self,data,i)
                self.nodes[i]=item
                if stack:
                    item.parent=stack[-1]
                    stack[-1].children.append(item)
                stack.append(item)
            elif t==END:
                stack.pop().end=i
        self.root=next(iter(self.nodes.values()))
        assert not stack

    def string(self,index):
        return None if index==NONE else self.pool.names[index]
    def resource_id(self,index):
        return self.map[index] if index<len(self.map) else 0
    def attribute_index(self,key,rid):
        found=next((i for i,s in enumerate(self.pool.names) if s==key and self.resource_id(i)==rid),None)
        if found is not None:return found
        idx=self.pool.append(key)
        if len(self.map)<=idx:self.map.extend([0]*(idx+1-len(self.map)))
        self.map[idx]=rid
        return idx

    def typed(self,value):
        if isinstance(value,int):return 0x10,value&NONE
        if value=='@null':return 1,0
        if value.startswith('@'):
            if value.startswith('@0x'):return 1,int(value[1:],16)
            return 1,self.names[tuple(value[1:].split('/',1))].rid
        if value.startswith('#'):return 0x1c,int(value[1:],16)
        if re.fullmatch(r'-?\d+(?:dp|sp)',value):
            return 5,((int(value[:-2])<<8)|{'dp':1,'sp':2}[value[-2:]])&NONE
        return 3,self.pool.index(value)

    def node(self,name):
        rid=self.names['id',name].rid
        return next(n for n in self.nodes.values() if n.id_value()==rid)

    def insert(self,parent,kind,attrs,first=False,before=None):
        key=self.pool.index(kind)
        prefix=header(START,16,36)+struct.pack('<II',1,NONE)
        body=struct.pack('<IIHHHHHH',NONE,key,20,20,0,0,0,0)
        element=View(self,prefix+body,-1)
        for k,val in attrs.items():
            if isinstance(k,tuple):element.set(k[1],val,k[0])
            else:element.set(k,val)
        end=header(END,16,24)+struct.pack('<IIII',1,NONE,NONE,key)
        target=before.event if before else parent.event+1 if first else parent.end
        self.notes[target].append((element,end))
        return element

    def build(self):
        result=bytearray(self.b[:8])
        for i,(_,t,b) in enumerate(self.events):
            for child,end in self.notes[i]:
                result.extend(child.build())
                result.extend(end)
            if t==1:
                b=self.pool.build()
            elif t==0x180:
                raw=b''.join(map(pack,self.map))
                b=header(0x180,8,8+len(raw))+raw
            elif t==START:
                b=self.nodes[i].build()
            result.extend(b)
        put(result,4,len(result))
        return bytes(result)

def build_catalog(apk):
    result={}
    for name in apk.namelist():
        if not name.startswith('res/') or not name.endswith('.xml'):continue
        data=apk.read(name)
        if len(data)<8 or h(data,0)!=3:continue
        doc=Xml(data)
        for v in doc.nodes.values():
            for a in v.attrs:
                rid=doc.resource_id(a[1])
                if rid:result.setdefault((doc.string(a[0]),doc.string(a[1])),rid)
    return result

def set_attrs(element,attrs):
    for name,v in attrs.items():
        if isinstance(name,tuple):element.set(name[1],v,name[0])
        else:element.set(name,v)
    return element

