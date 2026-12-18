from pathlib import Path
import struct,zlib,hashlib,json,sys
sys.path.insert(0,str(Path(__file__).resolve().parent/'rar-tools'))
import rarfile

source=Path(r'C:\Users\<user>\Downloads\C-豆花')
output=Path(__file__).resolve().parent
archive=output/'C-豆花.rar'
verify=output/'rar4-verification'
verify.mkdir(exist_ok=True)

def vint(n):
    buf=bytearray()
    while n>=128:buf.append((n&127)|128);n>>=7
    buf.append(n);return bytes(buf)
def header(kind,flags,body):
    raw=struct.pack('<BHH',kind,flags,7+len(body))+body
    return struct.pack('<H',zlib.crc32(raw)&0xffff)+raw
def unicode_name(name):
    units=[name[i:i+1].encode('utf-16le') for i in range(len(name))]
    encoded=bytearray(b'\0')
    for i in range(0,len(units),4):
        chunk=units[i:i+4]
        encoded.append(sum(2<<(6-2*j) for j in range(len(chunk))))
        for u in chunk:encoded.extend(u)
    return name.encode('ascii',errors='replace')+b'\0'+encoded

files=sorted(p for p in source.rglob('*') if p.is_file())
assert files
with archive.open('wb') as out:
    out.write(b'Rar!\x1a\x07\x00')
    out.write(header(0x73,0,b'\0'*6))
    for p in files:
        name=unicode_name((Path(source.name)/p.relative_to(source)).as_posix())
        data=p.read_bytes();stat=p.stat()
        import datetime
        dt=datetime.datetime.fromtimestamp(stat.st_mtime)
        dos=((dt.year-1980)<<25)|(dt.month<<21)|(dt.day<<16)|(dt.hour<<11)|(dt.minute<<5)|(dt.second//2)
        body=struct.pack('<IIBIIBBHI',len(data),len(data),2,zlib.crc32(data)&0xffffffff,dos,20,0x30,len(name),32)+name
        out.write(header(0x74,0x8200,body));out.write(data)
    out.write(header(0x7b,0,b''))

with rarfile.RarFile(archive) as rar:
    assert len(rar.infolist())==len(files)
    for p in files:
        name=(Path(source.name)/p.relative_to(source)).as_posix()
        data=rar.read(name)
        assert hashlib.sha256(data).digest()==hashlib.sha256(p.read_bytes()).digest(),p
        q=verify/name;q.parent.mkdir(parents=True,exist_ok=True);q.write_bytes(data)
print(json.dumps({'archive':str(archive),'file_count':len(files),'bytes':archive.stat().st_size,'mode':'RAR4 store','all_extracted_files_sha256_match':True},ensure_ascii=False))
