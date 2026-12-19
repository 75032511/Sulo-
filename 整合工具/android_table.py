
from dataclasses import dataclass
from collections import defaultdict
import struct

NONE=0xffffffff
def h(b,p):return struct.unpack_from('<H',b,p)[0]
def w(b,p):return struct.unpack_from('<I',b,p)[0]
def pack(v):return struct.pack('<I',v)
def put(b,p,v):struct.pack_into('<I',b,p,v)
def header(t,n,s):return struct.pack('<HHI',t,n,s)
def chunks(data,pos=0):
    while pos<len(data):
        t,n,s=struct.unpack_from('<HHI',data,pos)
        assert 8<=n<=s and pos+s<=len(data)
        yield pos,t,data[pos:pos+s]
        pos+=s

class Strings:
    def __init__(self,b):
        self.b=b
        self.head=h(b,2)
        self.count,self.styles_count,self.flags,self.start,self.end=struct.unpack_from('<IIIII',b,8)
        self.utf=bool(self.flags&256)
        self.offsets=[w(b,self.head+4*i) for i in range(self.count)]
        self.extra=b[self.head+4*self.count:self.start]
        self.raw=b[self.start:self.end or len(b)]
        self.styles=b[self.end:] if self.end else b''
        self.names=[self.read(self.start+x) for x in self.offsets]
    def length(self,p):
        width,mask=(1,128) if self.utf else (2,32768)
        value=self.b[p] if self.utf else h(self.b,p)
        p+=width
        if value&mask:
            value=((value&(mask-1))<<(width*8))|(self.b[p] if self.utf else h(self.b,p))
            p+=width
        return value,p
    def read(self,p):
        n,p=self.length(p)
        if self.utf:n,p=self.length(p)
        return self.b[p:p+n*(1 if self.utf else 2)].decode('utf-8' if self.utf else 'utf-16-le','replace')
    def rename(self,old,new):
        # Preserve resource indices, including style spans, by replacing only matching strings.
        for i,text in enumerate(self.names[:self.count]):
            if text!=old: continue
            # The old pool entry has no remaining users once all matching indices are redirected.
            if old=="宿里":
                start=self.start+self.offsets[i]
                _,start=self.length(start)
                if self.utf:_,start=self.length(start)
                start-=self.start
                size=len(old.encode("utf-8" if self.utf else "utf-16-le"))
                self.raw=self.raw[:start]+bytes(size)+self.raw[start+size:]
            self.offsets[i]=len(self.raw)
            data=new.encode("utf-8" if self.utf else "utf-16-le")
            self.raw+=self.size_value(len(new.encode("utf-16-le"))//2)
            if self.utf:self.raw+=self.size_value(len(data))
            self.raw+=data+(bytes(1) if self.utf else bytes(2))
            self.names[i]=new
            self.dirty=True
    def append(self,s):
        self.names.append(s)
        return len(self.names)-1
    def index(self,s):
        try:return self.names.index(s)
        except ValueError:return self.append(s)
    def size_value(self,v):
        if self.utf:return bytes([(v>>8)|128,v&255]) if v>=128 else bytes([v])
        return struct.pack('<HH',(v>>16)|32768,v&65535) if v>=32768 else struct.pack('<H',v)
    def build(self):
        if len(self.names)==self.count and not getattr(self,"dirty",False):return self.b
        offsets=list(self.offsets)
        strings=bytearray(self.raw)
        for name in self.names[self.count:]:
            offsets.append(len(strings))
            strings.extend(self.size_value(len(name.encode('utf-16-le'))//2))
            encoded=name.encode('utf-8' if self.utf else 'utf-16-le')
            if self.utf:strings.extend(self.size_value(len(encoded)))
            strings.extend(encoded)
            strings.extend(b'\0' if self.utf else b'\0\0')
        strings.extend(b'\0'*(-len(strings)%4))
        index=b''.join(map(pack,offsets))+self.extra
        prefix=bytearray(self.b[:self.head])
        start=len(prefix)+len(index)
        end=start+len(strings) if self.end else 0
        struct.pack_into('<IIIIII',prefix,4,start+len(strings)+len(self.styles),len(offsets),self.styles_count,self.flags&~1,start,end)
        return bytes(prefix)+index+bytes(strings)+self.styles

@dataclass
class Resource:
    kind:str
    name:str
    rid:int
    typ:int|None
    value:int|str|None

def offsets(b):
    head,flags,count=h(b,2),b[9],w(b,12)
    if flags&1:return {h(b,head+4*i):h(b,head+4*i+2)*4 for i in range(count)}
    if flags&2:return {i:h(b,head+2*i)*4 for i in range(count) if h(b,head+2*i)!=65535}
    return {i:w(b,head+4*i) for i in range(count) if w(b,head+4*i)!=NONE}

def default(b):
    return not any(b[24:20+w(b,20)])

class Table:
    def __init__(self,data):
        self.data=data
        self.top=list(chunks(data,h(data,2)))
        self.values=Strings(next(b for _,t,b in self.top if t==1))
        self.at,_,self.pkg=next(el for el in self.top if el[1]==0x200)
        self.package_id=w(self.pkg,8)
        self.tpos,self.kpos=w(self.pkg,268),w(self.pkg,276)
        self.parts=list(chunks(self.pkg,h(self.pkg,2)))
        self.types=Strings(next(b for p,_,b in self.parts if p==self.tpos))
        self.keys=Strings(next(b for p,_,b in self.parts if p==self.kpos))
        self.ids={}
        self.variants=defaultdict(set)
        for _,t,b in self.parts:
            if t!=0x201:continue
            tid,start=b[8],w(b,16)
            kind=self.types.names[tid-1]
            for i,o in offsets(b).items():
                entry=start+o
                n,f,k=struct.unpack_from('<HHI',b,entry)
                if f&8 or k>=len(self.keys.names):continue
                typ=value=None
                if not f&1:
                    typ=b[entry+n+3]
                    value=w(b,entry+n+4)
                    if typ==3:value=self.values.names[value]
                rid=(self.package_id<<24)|(tid<<16)|i
                r=Resource(kind,self.keys.names[k],rid,typ,value)
                if rid not in self.ids or default(b):self.ids[rid]=r
                if isinstance(value,str):self.variants[kind,r.name].add(value)
        self.names={(r.kind,r.name):r for r in self.ids.values()}

    def extend(self,items,colors):
        drawable=8
        spec=next(b for _,t,b in self.parts if t==0x202 and b[8]==drawable)
        base=w(spec,12)
        new={name:Resource('drawable',name,(self.package_id<<24)|(drawable<<16)|(base+i),3,path)
             for i,(name,path) in enumerate(items)}
        assert not set(new).intersection(name for kind,name in self.names if kind=='drawable')
        desired={self.names['color',name].rid:value for name,value in colors.items()}
        patched=set()
        default_count=0
        pkg=bytearray(self.pkg[:h(self.pkg,2)])
        for pos,t,b in self.parts:
            if pos==self.tpos:
                put(pkg,268,len(pkg))
            elif pos==self.kpos:
                indexes={name:self.keys.index(name) for name in new}
                b=self.keys.build()
                put(pkg,276,len(pkg))
            elif t==0x202 and b[8]==drawable:
                body=bytearray(b)+b'\0'*4*len(new)
                put(body,4,len(body))
                put(body,12,base+len(new))
                b=bytes(body)
            elif t==0x201 and b[8]==drawable and default(b):
                default_count+=1
                index=offsets(b)
                assert max(index)<base
                layout=bytearray(b[:h(b,2)])
                values=bytearray(b[w(b,16):])
                values.extend(b'\0'*(-len(values)%4))
                for name,r in new.items():
                    index[r.rid&65535]=len(values)
                    values.extend(struct.pack('<HHIHBBI',8,0,indexes[name],8,0,3,self.values.index(r.value)))
                lookup=b''.join(pack(index.get(i,NONE)) for i in range(base+len(new)))
                layout[9]&=~3
                put(layout,12,base+len(new))
                put(layout,16,len(layout)+len(lookup))
                put(layout,4,len(layout)+len(lookup)+len(values))
                b=bytes(layout)+lookup+values
            elif t==0x201 and self.types.names[b[8]-1]=='color':
                body=bytearray(b)
                for idx,offset in offsets(b).items():
                    rid=(self.package_id<<24)|(b[8]<<16)|idx
                    if rid not in desired:continue
                    at=w(b,16)+offset
                    n,f=struct.unpack_from('<HH',b,at)
                    if f&9 or not (b[at+n+3]==1 or 0x1c<=b[at+n+3]<=0x1f):
                        raise ValueError(f'Unsupported color entry {rid:#x}')
                    body[at+n+3]=0x1c
                    put(body,at+n+4,desired[rid])
                    patched.add(rid)
                b=bytes(body)
            pkg.extend(b)
        assert default_count==1 and patched==set(desired)
        put(pkg,4,len(pkg))
        result=bytearray(self.data[:h(self.data,2)])
        for pos,t,b in self.top:
            result.extend(pkg if pos==self.at else self.values.build() if t==1 else b)
        put(result,4,len(result))
        return bytes(result),new

